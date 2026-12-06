package app.fjj.stun.wear

import app.fjj.stun.core.R as CoreR
import app.fjj.stun.repo.VpnState
import org.junit.Assert.assertEquals
import org.junit.Test

class StunComplicationStatusTest {

    @Test
    fun connectedStateUsesConnectedLabel() {
        assertEquals(
            CoreR.string.wear_complication_on to CoreR.string.main_connected,
            complicationTextResources(VpnState.CONNECTED)
        )
    }

    @Test
    fun connectingAndReconnectingSharePendingLabel() {
        val expected = CoreR.string.wear_complication_wait to CoreR.string.main_connecting
        assertEquals(expected, complicationTextResources(VpnState.CONNECTING))
        assertEquals(expected, complicationTextResources(VpnState.RECONNECTING))
    }

    @Test
    fun errorStateIsNotMisreportedAsDisconnected() {
        assertEquals(
            CoreR.string.wear_complication_error to CoreR.string.error_unknown,
            complicationTextResources(VpnState.ERROR)
        )
    }

    @Test
    fun disconnectedStateUsesOffLabel() {
        assertEquals(
            CoreR.string.wear_complication_off to CoreR.string.main_disconnected,
            complicationTextResources(VpnState.DISCONNECTED)
        )
    }
}
