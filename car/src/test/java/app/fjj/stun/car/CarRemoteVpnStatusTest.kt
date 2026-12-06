package app.fjj.stun.car

import org.junit.Assert.assertEquals
import org.junit.Test

class CarRemoteVpnStatusTest {

    @Test
    fun connectedAndDisconnectedArePreserved() {
        assertEquals(CarRemoteVpnStatus.CONNECTED, parseCarRemoteVpnStatus("CONNECTED"))
        assertEquals(CarRemoteVpnStatus.DISCONNECTED, parseCarRemoteVpnStatus("DISCONNECTED"))
    }

    @Test
    fun reconnectingIsPresentedAsConnecting() {
        assertEquals(CarRemoteVpnStatus.CONNECTING, parseCarRemoteVpnStatus("CONNECTING"))
        assertEquals(CarRemoteVpnStatus.CONNECTING, parseCarRemoteVpnStatus("RECONNECTING"))
    }

    @Test
    fun errorAndUnknownProtocolValuesRemainDistinctAndNonDisconnected() {
        assertEquals(CarRemoteVpnStatus.ERROR, parseCarRemoteVpnStatus("ERROR"))
        assertEquals(CarRemoteVpnStatus.ERROR, parseCarRemoteVpnStatus("FAILED"))
        assertEquals(CarRemoteVpnStatus.UNKNOWN, parseCarRemoteVpnStatus("UNKNOWN"))
        assertEquals(CarRemoteVpnStatus.UNKNOWN, parseCarRemoteVpnStatus(null))
        assertEquals(CarRemoteVpnStatus.UNKNOWN, parseCarRemoteVpnStatus("FUTURE_STATE"))
    }

    @Test
    fun parsingIsCaseAndWhitespaceInsensitive() {
        assertEquals(CarRemoteVpnStatus.CONNECTED, parseCarRemoteVpnStatus(" connected "))
    }
}
