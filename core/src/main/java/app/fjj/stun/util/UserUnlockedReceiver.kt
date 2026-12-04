package app.fjj.stun.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.fjj.stun.repo.SettingsManager
import app.fjj.stun.repo.StunLogger

/**
 * Re-runs the deferred GeoData scheduling check after credential-encrypted
 * storage becomes available. This is needed when the process first starts
 * during Direct Boot and remains alive across the user's unlock.
 */
class UserUnlockedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_USER_UNLOCKED) return

        val appContext = context.applicationContext
        if (!UserUnlockState.isUserUnlocked(appContext)) return

        try {
            StunLogger.i("UserUnlockedReceiver", "User unlocked; resuming deferred GeoData WorkManager scheduling")
            SettingsManager.checkAndUpdateGeoData(appContext)
        } catch (t: Throwable) {
            StunLogger.e("UserUnlockedReceiver", "Failed to resume GeoData scheduling after user unlock", t)
        }
    }
}
