package app.fjj.stun.wear

import app.fjj.stun.platform.DeviceOperation
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WearDeviceRuntimeTest {

    @Test
    fun standaloneWearSupportsLocalVpnAndProvisioning() {
        assertTrue(WearDeviceRuntime.supports(DeviceOperation.START_VPN))
        assertFalse(WearDeviceRuntime.supports(DeviceOperation.START_TPROXY))
        assertTrue(WearDeviceRuntime.supports(DeviceOperation.START_TPROXY, isRooted = true))
        assertTrue(WearDeviceRuntime.supports(DeviceOperation.SELECT_PROFILE))
        assertTrue(WearDeviceRuntime.supports(DeviceOperation.IMPORT_PROFILE))
        assertTrue(WearDeviceRuntime.supports(DeviceOperation.USE_TILE))
        assertTrue(WearDeviceRuntime.supports(DeviceOperation.UPDATE_COMPLICATION))
    }

    @Test
    fun standaloneWearDoesNotClaimPairedDeviceControl() {
        assertFalse(WearDeviceRuntime.supports(DeviceOperation.CONTROL_PAIRED_DEVICE))
    }
}
