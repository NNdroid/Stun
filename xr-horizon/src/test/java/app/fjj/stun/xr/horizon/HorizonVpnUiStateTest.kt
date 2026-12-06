package app.fjj.stun.xr.horizon

import org.junit.Assert.assertEquals
import org.junit.Test

class HorizonVpnUiStateTest {
    @Test
    fun knownStatesAreMappedWithoutCollapsingErrorsIntoDisconnected() {
        assertEquals(HorizonVpnUiState.CONNECTED, HorizonVpnUiState.parse("CONNECTED"))
        assertEquals(HorizonVpnUiState.CONNECTING, HorizonVpnUiState.parse("CONNECTING"))
        assertEquals(HorizonVpnUiState.CONNECTING, HorizonVpnUiState.parse("RECONNECTING"))
        assertEquals(HorizonVpnUiState.DISCONNECTED, HorizonVpnUiState.parse("DISCONNECTED"))
        assertEquals(HorizonVpnUiState.ERROR, HorizonVpnUiState.parse("ERROR"))
        assertEquals(HorizonVpnUiState.ERROR, HorizonVpnUiState.parse("FAILED"))
    }

    @Test
    fun unknownAndMissingStatesRemainUnknown() {
        assertEquals(HorizonVpnUiState.UNKNOWN, HorizonVpnUiState.parse(null))
        assertEquals(HorizonVpnUiState.UNKNOWN, HorizonVpnUiState.parse(""))
        assertEquals(HorizonVpnUiState.UNKNOWN, HorizonVpnUiState.parse("FUTURE_STATE"))
    }

    @Test
    fun parsingIsCaseAndWhitespaceInsensitive() {
        assertEquals(HorizonVpnUiState.CONNECTED, HorizonVpnUiState.parse(" connected "))
        assertEquals(HorizonVpnUiState.DISCONNECTED, HorizonVpnUiState.parse("idle"))
    }
}
