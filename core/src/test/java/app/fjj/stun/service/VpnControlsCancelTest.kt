package app.fjj.stun.service

import android.app.Application
import android.content.Context
import android.content.Intent
import app.fjj.stun.repo.SettingsManager
import app.fjj.stun.repo.VpnState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class VpnControlsCancelTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Test
    fun handleStartStopForStateStopsServiceWhenConnectingOrReconnecting() {
        val app = context as Application
        val shadowApp = Shadows.shadowOf(app)
        SettingsManager.saveServiceMode(context, SettingsManager.SERVICE_MODE_VPN)

        for (state in listOf(VpnState.CONNECTED, VpnState.CONNECTING, VpnState.RECONNECTING)) {
            var consentRequested = false
            VpnControls.handleStartStopForState(context, state) { consentRequested = true }

            assertFalse("Active/transitioning state $state must not trigger start consent", consentRequested)
            val startedIntent: Intent? = shadowApp.nextStartedService
            assertEquals(MyVpnService::class.java.name, startedIntent?.component?.className)
            assertEquals(MyVpnService.ACTION_STOP, startedIntent?.action)
        }
    }

    @Test
    fun handleStartStopForStateRequestsConsentWhenIdleOrErrored() {
        val app = context as Application
        val shadowApp = Shadows.shadowOf(app)
        SettingsManager.saveServiceMode(context, SettingsManager.SERVICE_MODE_VPN)

        for (state in listOf(VpnState.DISCONNECTED, VpnState.ERROR, null)) {
            var consentRequested = false
            VpnControls.handleStartStopForState(context, state) { consentRequested = true }

            assertTrue("Idle/errored state $state must invoke start callback", consentRequested)
            assertEquals(null, shadowApp.nextStartedService)
        }
    }

    @Test
    fun handleStartStopDelegatesRepositoryStateToCancelAwareHandler() {
        val sourceFile = listOf(
            File("src/main/java/app/fjj/stun/service/VpnControls.kt"),
            File("core/src/main/java/app/fjj/stun/service/VpnControls.kt")
        ).firstOrNull { it.exists() }
            ?: error("Unable to locate VpnControls.kt from ${File(".").absolutePath}")

        val src = sourceFile.readText()
        assertTrue(src.contains("handleStartStopForState(context, StunRepository.vpnState.value, onNeedPermission)"))
        assertTrue(src.contains("VpnState.CONNECTED, VpnState.CONNECTING, VpnState.RECONNECTING -> stop(context)"))
    }
}
