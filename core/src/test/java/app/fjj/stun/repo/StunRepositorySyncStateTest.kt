package app.fjj.stun.repo

import android.app.Application
import android.content.Context
import app.fjj.stun.util.PingResults
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class StunRepositorySyncStateTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Before
    @After
    fun resetState() {
        StunRepository.vpnState.value = VpnState.DISCONNECTED
        StunRepository.resetSessionMetrics()
        Shadows.shadowOf(context.mainLooper).idle()
        SettingsManager.clearSelectedProfileId(context)
        Shadows.shadowOf(context.mainLooper).idle()
    }

    @Test
    fun disconnectingResetsRatesTotalsLatencyAndQuality() {
        StunRepository.vpnState.value = VpnState.CONNECTED
        StunRepository.txRate.value = 1_250L
        StunRepository.rxRate.value = 4_800L
        StunRepository.txTotal.value = 90_000L
        StunRepository.rxTotal.value = 240_000L
        StunRepository.latencyMs.value = 42L
        StunRepository.recordRateSample(1_250L, 4_800L)
        StunRepository.recordLatencyAttempt(PingResults.Breakdown(totalMs = 42L, handshakeMs = 15L, httpMs = 27L))
        Shadows.shadowOf(context.mainLooper).idle()

        // Transitioning through RECONNECTING preserves the active session start and metrics.
        StunRepository.vpnState.value = VpnState.RECONNECTING
        Shadows.shadowOf(context.mainLooper).idle()
        assertTrue(StunRepository.sessionStartedAt() > 0L)
        assertEquals(42L, StunRepository.latencyMs.value)

        // Ending the session must reset all live counters so secondary screens never keep stale values.
        StunRepository.vpnState.value = VpnState.DISCONNECTED
        Shadows.shadowOf(context.mainLooper).idle()

        assertEquals(0L, StunRepository.sessionStartedAt())
        assertEquals(0L, StunRepository.txRate.value)
        assertEquals(0L, StunRepository.rxRate.value)
        assertEquals(0L, StunRepository.txTotal.value)
        assertEquals(0L, StunRepository.rxTotal.value)
        assertEquals(-1L, StunRepository.latencyMs.value)
        assertTrue(StunRepository.rateHistorySnapshot().isEmpty())
        assertTrue(StunRepository.latencyTrend.value.orEmpty().isEmpty())
    }

    @Test
    fun settingsSelectedProfilePublishesReactiveUpdates() {
        SettingsManager.setSelectedProfileId(context, "node-1")
        Shadows.shadowOf(context.mainLooper).idle()
        assertEquals("node-1", StunRepository.selectedProfileId.value)

        SettingsManager.clearSelectedProfileId(context)
        Shadows.shadowOf(context.mainLooper).idle()
        assertNull(StunRepository.selectedProfileId.value)
    }

    @Test
    fun nodeDelayCacheTracksBatchAndSingleUpdates() {
        StunRepository.updateNodeDelays(mapOf("a" to "35 ms", "b" to "120 ms"))
        Shadows.shadowOf(context.mainLooper).idle()
        assertEquals("35 ms", StunRepository.nodeDelaysSnapshot()["a"])
        assertEquals("120 ms", StunRepository.nodeDelaysSnapshot()["b"])

        StunRepository.updateNodeDelay("a", null)
        Shadows.shadowOf(context.mainLooper).idle()
        assertNull(StunRepository.nodeDelaysSnapshot()["a"])
        assertEquals("120 ms", StunRepository.nodeDelaysSnapshot()["b"])

        StunRepository.updateNodeDelay("b", "")
        Shadows.shadowOf(context.mainLooper).idle()
        assertNull(StunRepository.nodeDelaysSnapshot()["b"])
    }
}
