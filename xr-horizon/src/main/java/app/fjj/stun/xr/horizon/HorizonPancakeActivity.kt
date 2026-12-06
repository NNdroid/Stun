package app.fjj.stun.xr.horizon

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import app.fjj.stun.core.R as CoreR
import app.fjj.stun.service.VpnControls
import app.fjj.stun.service.VpnDisclosureManager

class HorizonPancakeActivity : ComponentActivity(), HorizonVpnHost {

    override val modeSwitchLabelRes: Int = CoreR.string.xr_horizon_switch_to_immersive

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
        VpnControls.start(this) { consentIntent ->
            startActivityForResult(consentIntent, REQUEST_VPN_PERMISSION)
        }
    }

    override fun stopVpn() {
        VpnControls.stop(this)
    }

    @Deprecated("Deprecated in Android, retained for the VPN consent activity result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_VPN_PERMISSION && resultCode == Activity.RESULT_OK) {
            VpnControls.start(this) {}
        }
    }

    private companion object {
        const val REQUEST_VPN_PERMISSION = 7102
    }
}
