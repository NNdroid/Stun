package app.fjj.stun.worker

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.fjj.stun.util.UpdateManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Durable release APK download. WorkManager owns execution, so leaving About or recreating
 * the Activity does not cancel the transfer. The APK remains in app-private no-backup storage
 * until PackageInstaller has copied it into an installation session.
 */
class UpdateDownloadWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val name = inputData.getString(KEY_NAME) ?: return Result.failure()
        val url = inputData.getString(KEY_URL) ?: return Result.failure()
        val size = inputData.getLong(KEY_SIZE, -1L)
        val sha256 = inputData.getString(KEY_SHA256)
        if (size !in 1..MAX_APK_SIZE_BYTES) return Result.failure()

        return try {
            val apk = withContext(Dispatchers.IO) {
                UpdateManager.downloadApk(
                    applicationContext,
                    UpdateManager.Asset(
                        name = name,
                        downloadUrl = url,
                        sizeBytes = size,
                        contentType = "application/vnd.android.package-archive",
                        sha256 = sha256,
                    ),
                ) { downloaded, total ->
                    val percent = if (total > 0L) {
                        ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                    } else 0
                    setProgressAsync(
                        Data.Builder()
                            .putLong(KEY_DOWNLOADED, downloaded)
                            .putLong(KEY_TOTAL, total)
                            .putInt(KEY_PROGRESS, percent)
                            .build(),
                    )
                }
            }
            // Keep the entire download-to-install handoff inside durable WorkManager work.
            // Success means PackageInstaller accepted the committed session, not that the
            // user has confirmed installation or that the package has been installed.
            val sessionId = withContext(Dispatchers.IO) {
                app.fjj.stun.util.UpdateInstaller.install(applicationContext, apk)
            }
            Result.success(
                Data.Builder()
                    .putInt(KEY_SESSION_ID, sessionId)
                    .build(),
            )
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            // Session.commit() crosses Binder. If it throws after the commit boundary,
            // the caller cannot safely infer whether PackageInstaller accepted the request.
            // Check the durable session before treating a stopped worker as a failure: stop
            // can race with the commit handoff, and PackageInstaller must settle that session.
            val pendingSessionId =
                app.fjj.stun.util.UpdateInstallStatusReceiver.pendingSessionId(applicationContext)
            if (pendingSessionId != null) {
                return Result.success(
                    Data.Builder()
                        .putInt(KEY_SESSION_ID, pendingSessionId)
                        .putBoolean(KEY_HANDOFF_UNCERTAIN, true)
                        .build(),
                )
            }
            if (isStopped) return Result.failure()
            val output = Data.Builder()
                .putString(KEY_ERROR, error.message ?: error.javaClass.simpleName)
                .build()
            if (error is IOException) Result.retry() else Result.failure(output)
        }
    }

    companion object {
        const val KEY_PROGRESS = "progress"
        const val KEY_DOWNLOADED = "downloaded"
        const val KEY_TOTAL = "total"
        const val KEY_SESSION_ID = "session_id"
        const val KEY_ERROR = "error"
        const val KEY_HANDOFF_UNCERTAIN = "handoff_uncertain"

        private const val KEY_NAME = "asset_name"
        private const val KEY_URL = "asset_url"
        private const val KEY_SIZE = "asset_size"
        private const val KEY_SHA256 = "asset_sha256"
        private const val MAX_APK_SIZE_BYTES = 250L * 1024L * 1024L

        fun enqueue(context: Context, asset: UpdateManager.Asset): UUID {
            val request = OneTimeWorkRequestBuilder<UpdateDownloadWorker>()
                .setInputData(
                    Data.Builder()
                        .putString(KEY_NAME, asset.name)
                        .putString(KEY_URL, asset.downloadUrl)
                        .putLong(KEY_SIZE, asset.sizeBytes)
                        .putString(KEY_SHA256, asset.sha256)
                        .build(),
                )
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                uniqueWorkName(asset.name),
                ExistingWorkPolicy.REPLACE,
                request,
            )
            context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_PENDING_WORK_ID, request.id.toString())
                .apply()
            return request.id
        }

        fun pendingWorkId(context: Context): UUID? =
            context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                .getString(KEY_PENDING_WORK_ID, null)
                ?.let { runCatching { UUID.fromString(it) }.getOrNull() }

        fun clearPendingWorkId(context: Context, id: UUID) {
            val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            if (preferences.getString(KEY_PENDING_WORK_ID, null) == id.toString()) {
                preferences.edit().remove(KEY_PENDING_WORK_ID).apply()
            }
        }

        private fun uniqueWorkName(assetName: String) = "stun-update-download-$assetName"
        private const val PREFERENCES = "stun_update_download"
        private const val KEY_PENDING_WORK_ID = "pending_work_id"
    }
}
