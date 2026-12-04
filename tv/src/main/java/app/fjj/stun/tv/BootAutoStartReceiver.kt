package app.fjj.stun.tv

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.fjj.stun.remote.RemoteControlHost
import app.fjj.stun.repo.SettingsManager
import app.fjj.stun.repo.StunLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Attempts to restore the TV Web console after the system boot sequence.
 * This receiver intentionally never starts MainActivity or any launcher intent.
 * It is not direct-boot-aware: the preference is read after user unlock.
 */
class BootAutoStartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return

        val app = context.applicationContext
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (!SettingsManager.isWebConsoleBootAutoStartEnabled(app)) {
                    StunLogger.i(TAG, "Boot completed; Web console auto-start is disabled")
                    return@launch
                }
                if (!SettingsManager.isWebConsoleEverStarted(app)) {
                    StunLogger.i(TAG, "Boot completed; Web console has not been initialized yet")
                    return@launch
                }
                val started = RemoteControlHost.startAll(app)
                val restored = RemoteControlHost.restoreAll(app)
                StunLogger.i(TAG, "Boot auto-start attempt completed: start=$started, restore=$restored")
            } catch (t: Throwable) {
                StunLogger.e(TAG, "Boot auto-start attempt failed", t)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private companion object {
        const val TAG = "BootAutoStartReceiver"
    }
}
