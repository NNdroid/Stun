package app.fjj.stun.xr.horizon

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import app.fjj.stun.core.R as CoreR
import app.fjj.stun.service.VpnControls
import app.fjj.stun.service.VpnDisclosureManager

class HorizonPancakeActivity : ComponentActivity(), HorizonVpnHost {

    override val modeSwitchLabelRes: Int = CoreR.string.xr_horizon_switch_to_immersive

    private val vpnLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            checkNotificationAndStart()
        } else {
            Toast.makeText(this, getString(CoreR.string.vpn_permission_denied), Toast.LENGTH_SHORT).show()
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startControlsWithConsent()
        } else {
            Toast.makeText(this, getString(CoreR.string.notification_permission_required), Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            HorizonDashboard(this, this)
        }
    }

    override fun switchMode() {
        startActivity(
            Intent(this, HorizonImmersiveActivity::class.java).apply {
                action = Intent.ACTION_MAIN
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    }

    override fun startVpn() {
        if (VpnDisclosureManager.requiresAcceptance(this)) {
            VpnDisclosureManager.showIfRequired(
                activity = this,
                onAccepted = { startVpn() }
            )
            return
        }
        checkNotificationAndStart()
    }

    private fun checkNotificationAndStart() {
        if (VpnControls.needsNotificationPermission(this)) {
            notificationPermissionLauncher.launch(VpnControls.notificationPermission)
            return
        }
        startControlsWithConsent()
    }

    private fun startControlsWithConsent() {
        VpnControls.start(this) { consentIntent ->
            vpnLauncher.launch(consentIntent)
        }
    }

    override fun stopVpn() {
        VpnControls.stop(this)
    }
}
