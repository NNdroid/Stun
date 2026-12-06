package app.fjj.stun.wear

import app.fjj.stun.repo.VpnState
import org.junit.Assert.assertEquals
import org.junit.Test

class StunWearComplicationStatusTest {

    @Test
    fun connectedStateUsesCompactOnLabel() {
        assertEquals("ON", StunWearComplicationStatus.shortText(VpnState.CONNECTED))
    }

    @Test
    fun transitionalStatesUseWaitLabel() {
        assertEquals("WAIT", StunWearComplicationStatus.shortText(VpnState.CONNECTING))
        assertEquals("WAIT", StunWearComplicationStatus.shortText(VpnState.RECONNECTING))
    }

    @Test
    fun disconnectedAndErrorStatesRemainDistinct() {
        assertEquals("OFF", StunWearComplicationStatus.shortText(VpnState.DISCONNECTED))
        assertEquals("ERR", StunWearComplicationStatus.shortText(VpnState.ERROR))
    }
}
