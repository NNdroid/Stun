package app.fjj.stun.xr.horizon

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import app.fjj.stun.service.VpnControls

class HorizonPancakeActivity : ComponentActivity(), HorizonVpnHost {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            HorizonDashboard(this, this)
        }
    }

    override fun startVpn() {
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
