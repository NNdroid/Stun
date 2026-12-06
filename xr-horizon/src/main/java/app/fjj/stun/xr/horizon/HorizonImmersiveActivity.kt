package app.fjj.stun.xr.horizon

import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import com.meta.spatial.compose.ComposeFeature
import com.meta.spatial.compose.composePanel
import com.meta.spatial.core.SpatialFeature
import com.meta.spatial.runtime.LayerConfig
import com.meta.spatial.runtime.ReferenceSpace
import com.meta.spatial.toolkit.AppSystemActivity
import com.meta.spatial.toolkit.PanelRegistration
import com.meta.spatial.vr.VRFeature
import app.fjj.stun.core.R as CoreR
import app.fjj.stun.service.VpnControls
import app.fjj.stun.service.VpnDisclosureManager

class HorizonImmersiveActivity : AppSystemActivity(), HorizonVpnHost {

    override val modeSwitchLabelRes: Int = CoreR.string.xr_horizon_switch_to_2d

    override fun registerFeatures(): List<SpatialFeature> =
        listOf(VRFeature(this), ComposeFeature())

    override fun registerPanels(): List<PanelRegistration> = listOf(
        PanelRegistration(R.id.horizon_control_panel) {
            config {
                layoutWidthInDp = 1120f
                layoutHeightInDp = 720f
                layerConfig = LayerConfig()
                enableTransparent = true
                includeGlass = false
                themeResourceId = R.style.PanelAppThemeTransparent
            }
            composePanel {
                setContent {
                    HorizonDashboard(this@HorizonImmersiveActivity, this@HorizonImmersiveActivity)
                }
            }
        }
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
    }

    override fun onSceneReady() {
        super.onSceneReady()
        scene.setReferenceSpace(ReferenceSpace.LOCAL_FLOOR)
        scene.setViewOrigin(0.0f, 0.0f, 2.0f, 180.0f)
    }

    override fun switchMode() {
        val panelIntent = Intent(applicationContext, HorizonPancakeActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val pendingPanelIntent = PendingIntent.getActivity(
            applicationContext,
            0,
            panelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val homeIntent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra("extra_launch_in_home_pending_intent", pendingPanelIntent)
        startActivity(homeIntent)
        finish()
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
        const val REQUEST_VPN_PERMISSION = 7101
    }
}
