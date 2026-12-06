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
    fun errorAndUnknownProtocolValuesNeverMasqueradeAsDisconnected() {
        assertEquals(CarRemoteVpnStatus.ERROR, parseCarRemoteVpnStatus("ERROR"))
        assertEquals(CarRemoteVpnStatus.ERROR, parseCarRemoteVpnStatus("UNKNOWN"))
        assertEquals(CarRemoteVpnStatus.ERROR, parseCarRemoteVpnStatus(null))
    }

    @Test
    fun parsingIsCaseAndWhitespaceInsensitive() {
        assertEquals(CarRemoteVpnStatus.CONNECTED, parseCarRemoteVpnStatus(" connected "))
    }
}
