package app.fjj.stun.tv

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import androidx.core.content.ContextCompat
import app.fjj.stun.repo.SettingsManager
import app.fjj.stun.repo.StunLogger
import app.fjj.stun.service.MyVpnService

/**
 * Reconnects the last selected VPN after boot only when explicitly enabled.
 *
 * This is deliberately separate from WebUI/app auto-start. It never launches an Activity
 * and never attempts to display the VPN consent screen from the background.
 */
class VpnBootAutoConnectReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val app = context.applicationContext

        try {
            if (!SettingsManager.isVpnBootAutoConnectEnabled(app)) {
                StunLogger.i(TAG, "Boot completed; VPN auto-connect is disabled")
                return
            }
            if (SettingsManager.getServiceMode(app) != SettingsManager.SERVICE_MODE_VPN) {
                StunLogger.i(TAG, "Boot completed; VPN auto-connect skipped because TProxy mode is selected")
                return
            }
            if (SettingsManager.getSelectedProfileId(app).isNullOrBlank()) {
                StunLogger.w(TAG, "Boot completed; VPN auto-connect skipped because no node is selected")
                return
            }
            if (VpnService.prepare(app) != null) {
                StunLogger.w(TAG, "Boot completed; VPN auto-connect skipped because VPN consent has not been granted")
                return
            }

            ContextCompat.startForegroundService(
                app,
                Intent(app, MyVpnService::class.java).apply {
                    action = MyVpnService.ACTION_START
                }
            )
            StunLogger.i(TAG, "Boot auto-connect requested for the previously selected VPN node")
        } catch (t: Throwable) {
            StunLogger.e(TAG, "VPN boot auto-connect attempt failed", t)
        }
    }

    private companion object {
        const val TAG = "VpnBootAutoConnectReceiver"
    }
}
