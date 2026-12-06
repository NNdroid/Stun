package app.fjj.stun.wear

import app.fjj.stun.core.R as CoreR
import app.fjj.stun.repo.VpnState
import org.junit.Assert.assertEquals
import org.junit.Test

class WearTileStateTest {
    @Test
    fun errorIsNotReportedAsDisconnected() {
        assertEquals(CoreR.string.wear_tile_error, wearTileStatusResource(VpnState.ERROR))
        assertEquals(CoreR.string.car_power_button_connect, wearTileToggleResource(VpnState.ERROR))
    }

    @Test
    fun connectedAndTransitioningLabelsRemainDistinct() {
        assertEquals(CoreR.string.wear_tile_connected, wearTileStatusResource(VpnState.CONNECTED))
        assertEquals(CoreR.string.car_power_button_disconnect, wearTileToggleResource(VpnState.CONNECTED))
        assertEquals(CoreR.string.main_connecting, wearTileStatusResource(VpnState.CONNECTING))
        assertEquals(CoreR.string.main_connecting, wearTileToggleResource(VpnState.RECONNECTING))
    }

    @Test
    fun disconnectedStateUsesConnectAction() {
        assertEquals(CoreR.string.wear_tile_disconnected, wearTileStatusResource(VpnState.DISCONNECTED))
        assertEquals(CoreR.string.car_power_button_connect, wearTileToggleResource(VpnState.DISCONNECTED))
    }
}
