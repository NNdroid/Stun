package app.fjj.stun.tv

import app.fjj.stun.service.VpnDisclosureManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import androidx.core.content.ContextCompat
import app.fjj.stun.repo.SettingsManager
import app.fjj.stun.repo.StunLogger
import app.fjj.stun.service.MyTransparentProxyService
import app.fjj.stun.service.MyVpnService
import app.fjj.stun.util.UserUnlockState

/**
 * Starts the previously selected proxy mode after boot, only after explicit user opt-in.
 *
 * VPN mode is started only when Android VPN consent was granted previously.
 * TProxy mode is started through its root-backed service, which performs its own root check.
 * This receiver never launches an Activity or displays a permission prompt.
 */
class ProxyBootAutoStartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val app = context.applicationContext

        try {
            if (!UserUnlockState.isUserUnlocked(app)) {
                SettingsManager.saveProxyBootAutoStartResult(app, "waiting_for_unlock")
                StunLogger.w(TAG, "Boot auto-start deferred; credential-encrypted storage is locked")
                return
            }
            if (!SettingsManager.isProxyBootAutoStartEnabled(app)) {
                StunLogger.i(TAG, "Boot completed; proxy service auto-start is disabled")
                return
            }
            if (SettingsManager.getSelectedProfileId(app).isNullOrBlank()) {
                SettingsManager.saveProxyBootAutoStartResult(app, "no_node_selected")
                StunLogger.w(TAG, "Boot completed; proxy service auto-start skipped because no node is selected")
                return
            }

            val serviceIntent = when (SettingsManager.getServiceMode(app)) {
                SettingsManager.SERVICE_MODE_VPN -> {
                    if (!VpnDisclosureManager.hasAccepted(app)) {
                        SettingsManager.saveProxyBootAutoStartResult(app, "vpn_disclosure_required")
                        StunLogger.w(TAG, "Boot auto-start skipped; the in-app VPN data disclosure has not been accepted")
                        return
                    }
                    if (VpnService.prepare(app) != null) {
                        SettingsManager.saveProxyBootAutoStartResult(app, "vpn_consent_required")
                        StunLogger.w(TAG, "Boot auto-start skipped; VPN consent has not been granted")
                        return
                    }
                    Intent(app, MyVpnService::class.java).apply {
                        action = MyVpnService.ACTION_START
                    }
                }
                SettingsManager.SERVICE_MODE_TPROXY -> Intent(
                    app, MyTransparentProxyService::class.java
                ).apply {
                    action = MyTransparentProxyService.ACTION_START
                }
                else -> {
                    SettingsManager.saveProxyBootAutoStartResult(app, "unsupported_mode")
                    StunLogger.w(TAG, "Boot auto-start skipped; unsupported proxy service mode")
                    return
                }
            }

            serviceIntent.putExtra(MyVpnService.EXTRA_BOOT_AUTO_START, true)
            ContextCompat.startForegroundService(app, serviceIntent)
            SettingsManager.saveProxyBootAutoStartResult(app, "requested")
            StunLogger.i(TAG, "Boot auto-start requested for the selected proxy service mode")
        } catch (t: Throwable) {
            SettingsManager.saveProxyBootAutoStartResult(app, "start_rejected")
            StunLogger.e(TAG, "Proxy service boot auto-start attempt failed", t)
        }
    }

    private companion object {
        const val TAG = "ProxyBootAutoStartReceiver"
    }
}
