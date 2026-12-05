package app.fjj.stun.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import app.fjj.stun.repo.SettingsManager

/**
 * Resumes the normal application bootstrap after credential-encrypted storage
 * becomes available. The receiver is Direct-Boot-aware; the application startup
 * itself remains deferred until this callback.
 */
class UserUnlockedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_USER_UNLOCKED) return

        val appContext = context.applicationContext
        if (!UserUnlockState.isUserUnlocked(appContext)) {
            Log.w(TAG, "ACTION_USER_UNLOCKED received but user storage is still locked")
            return
        }

        val initializer = appContext as? UserUnlockAwareApplication
        if (initializer != null) {
            initializer.onUserUnlocked()
        } else {
            // Defensive fallback for alternate application variants.
            Log.w(TAG, "Application does not implement UserUnlockAwareApplication; resuming GeoData scheduling only")
            SettingsManager.checkAndUpdateGeoData(appContext)
        }
    }

    private companion object {
        const val TAG = "UserUnlockedReceiver"
    }
}
