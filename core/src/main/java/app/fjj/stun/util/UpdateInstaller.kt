package app.fjj.stun.util

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.provider.Settings
import java.io.File
import java.io.FileInputStream

/**
 * Starts an Android system package-install session for a verified update APK.
 *
 * The system installer always owns the final confirmation. This helper never attempts
 * privileged or silent installation and never launches a third-party installer.
 */
object UpdateInstaller {
    const val ACTION_INSTALL_STATUS = "app.fjj.stun.action.UPDATE_INSTALL_STATUS"
    const val EXTRA_STATUS = "app.fjj.stun.extra.UPDATE_STATUS"
    const val EXTRA_STATUS_MESSAGE = "app.fjj.stun.extra.UPDATE_STATUS_MESSAGE"
    const val EXTRA_SESSION_ID = "app.fjj.stun.extra.UPDATE_SESSION_ID"

    fun canInstallPackages(context: Context): Boolean =
        android.os.Build.VERSION.SDK_INT < 26 ||
            context.packageManager.canRequestPackageInstalls()

    fun createPermissionSettingsIntent(context: Context): Intent =
        Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /**
     * Copies the APK into PackageInstaller and commits a user-confirmed installation.
     * The session ID is persisted before commit(), so recovery can distinguish a committed
     * installer session from a download that was merely cancelled by WorkManager.
     */
    @Throws(Exception::class)
    fun install(context: Context, apkFile: File): Int {
        try {
            require(apkFile.isFile && apkFile.length() > 0L) { "APK file is missing or empty" }
            check(canInstallPackages(context)) { "Allow installs from this app in Android settings first" }

            val installer = context.packageManager.packageInstaller
            val archiveInfo = context.packageManager.getPackageArchiveInfo(apkFile.absolutePath, 0)
                ?: throw IllegalArgumentException("Downloaded file is not a valid APK")
            require(archiveInfo.packageName == context.packageName) {
                "APK package does not match the installed Stun application"
            }

            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                params.setAppPackageName(context.packageName)
            }
            val sessionId = installer.createSession(params)
            val targetVersionCode = if (android.os.Build.VERSION.SDK_INT >= 28) {
                archiveInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                archiveInfo.versionCode.toLong()
            }
            UpdateInstallStatusReceiver.recordSession(context, sessionId, targetVersionCode)
            var commitRequested = false
            try {
                installer.openSession(sessionId).use { session ->
                    FileInputStream(apkFile).use { input ->
                        session.openWrite("stun-update.apk", 0, apkFile.length()).use { output ->
                            input.copyTo(output)
                            session.fsync(output)
                        }
                    }
                    val callback = Intent(context, UpdateInstallStatusReceiver::class.java).apply {
                        action = ACTION_INSTALL_STATUS
                        setPackage(context.packageName)
                        putExtra(EXTRA_SESSION_ID, sessionId)
                    }
                    val pendingIntent = PendingIntent.getBroadcast(
                        context,
                        sessionId,
                        callback,
                        PendingIntent.FLAG_UPDATE_CURRENT or
                            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                                PendingIntent.FLAG_MUTABLE
                            } else {
                                0
                            },
                    )
                    // Persist the transition before crossing the commit boundary. If the process
                    // is stopped immediately after commit(), recovery still sees an in-flight session.
                    UpdateInstallStatusReceiver.markCommitRequested(context, sessionId)
                    commitRequested = true
                    session.commit(pendingIntent.intentSender)
                }
                UpdateInstallStatusReceiver.markCommitReturned(context, sessionId)
                return sessionId
            } catch (error: Exception) {
                if (!commitRequested) {
                    // Before commit() is invoked, abandoning is unambiguous. Once commit() has
                    // been entered, its outcome may be ambiguous (binder/process interruption):
                    // do not abandon or mark failure; retain the recovery record for the receiver.
                    runCatching { installer.abandonSession(sessionId) }
                    UpdateInstallStatusReceiver.markSessionFailed(context, sessionId)
                }
                throw error
            }
        } finally {
            // PackageInstaller has copied the APK into its session before commit() returns.
            // The private download can now be removed on both success and failure.
            apkFile.delete()
        }
    }
}
