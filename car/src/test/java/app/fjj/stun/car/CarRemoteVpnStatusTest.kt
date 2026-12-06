package app.fjj.stun.car

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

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

    @Test
    fun parsingIsIndependentOfTheDeviceLocale() {
        val original = Locale.getDefault()
        try {
            Locale.setDefault(Locale("tr", "TR"))
            assertEquals(CarRemoteVpnStatus.DISCONNECTED, parseCarRemoteVpnStatus("disconnected"))
        } finally {
            Locale.setDefault(original)
        }
    }
}
