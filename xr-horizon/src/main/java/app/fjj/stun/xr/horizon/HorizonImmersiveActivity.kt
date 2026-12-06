package app.fjj.stun.xr.horizon

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.compose.ui.platform.ComposeView
import com.meta.spatial.compose.ComposeFeature
import com.meta.spatial.compose.ComposeViewPanelRegistration
import com.meta.spatial.core.SpatialFeature
import com.meta.spatial.runtime.ReferenceSpace
import com.meta.spatial.toolkit.AppSystemActivity
import com.meta.spatial.toolkit.DpPerMeterDisplayOptions
import com.meta.spatial.toolkit.PanelStyleOptions
import com.meta.spatial.toolkit.QuadShapeOptions
import com.meta.spatial.toolkit.UIPanelSettings
import com.meta.spatial.vr.VRFeature
import app.fjj.stun.service.VpnControls

class HorizonImmersiveActivity : AppSystemActivity(), HorizonVpnHost {

    override fun registerFeatures(): List<SpatialFeature> =
        listOf(VRFeature(this), ComposeFeature())

    override fun registerPanels() = listOf(
        ComposeViewPanelRegistration(
            R.id.horizon_control_panel,
            composeViewCreator = { _, context ->
                ComposeView(context).apply {
                    setContent {
                        HorizonDashboard(this@HorizonImmersiveActivity, this@HorizonImmersiveActivity)
                    }
                }
            },
            settingsCreator = {
                UIPanelSettings(
                    shape = QuadShapeOptions(width = 2.2f, height = 1.45f),
                    style = PanelStyleOptions(themeResourceId = R.style.PanelAppThemeTransparent),
                    display = DpPerMeterDisplayOptions()
                )
            }
        )
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
    }

    override fun onSceneReady() {
        super.onSceneReady()
        scene.setReferenceSpace(ReferenceSpace.LOCAL_FLOOR)
        scene.setViewOrigin(0.0f, 0.0f, 2.0f, 180.0f)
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
        const val REQUEST_VPN_PERMISSION = 7101
    }
}
