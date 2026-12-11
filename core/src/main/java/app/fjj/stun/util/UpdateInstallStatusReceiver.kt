package app.fjj.stun.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller

/**
 * Receives PackageInstaller session status. Android's own confirmation activity is launched
 * only for STATUS_PENDING_USER_ACTION. Terminal status is persisted so the UI can report it
 * even if the system installer temporarily backgrounds or kills the app process.
 */
class UpdateInstallStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != UpdateInstaller.ACTION_INSTALL_STATUS) return

        val status = intent.getIntExtra(
            PackageInstaller.EXTRA_STATUS,
            PackageInstaller.STATUS_FAILURE,
        )
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val confirmation = if (android.os.Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_INTENT)
            } ?: return
            confirmation.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(confirmation)
            return
        }

        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_STATUS, status)
            .putString(
                KEY_MESSAGE,
                intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty(),
            )
            .putLong(KEY_RECORDED_AT, System.currentTimeMillis())
            .apply()
    }

    companion object {
        private const val PREFERENCES = "stun_update_install_result"
        private const val KEY_STATUS = "status"
        private const val KEY_MESSAGE = "message"
        private const val KEY_RECORDED_AT = "recorded_at"
        private const val MAX_RESULT_AGE_MS = 24L * 60L * 60L * 1000L

        data class InstallResult(val status: Int, val message: String)

        /** Returns and clears the last terminal result, if any. */
        fun consumePendingResult(context: Context): InstallResult? {
            val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            if (!preferences.contains(KEY_STATUS)) return null
            val recordedAt = preferences.getLong(KEY_RECORDED_AT, 0L)
            val ageMs = System.currentTimeMillis() - recordedAt
            if (recordedAt <= 0L || ageMs !in 0L..MAX_RESULT_AGE_MS) {
                // Do not surface an old install result long after the user next opens the app.
                preferences.edit()
                    .remove(KEY_STATUS)
                    .remove(KEY_MESSAGE)
                    .remove(KEY_RECORDED_AT)
                    .apply()
                return null
            }
            val result = InstallResult(
                status = preferences.getInt(KEY_STATUS, PackageInstaller.STATUS_FAILURE),
                message = preferences.getString(KEY_MESSAGE, "").orEmpty(),
            )
            preferences.edit()
                .remove(KEY_STATUS)
                .remove(KEY_MESSAGE)
                .remove(KEY_RECORDED_AT)
                .apply()
            return result
        }
    }
}
