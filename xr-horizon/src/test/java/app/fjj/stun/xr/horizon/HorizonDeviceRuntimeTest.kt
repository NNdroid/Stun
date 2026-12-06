package app.fjj.stun.xr.horizon

import app.fjj.stun.platform.DeviceOperation
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HorizonDeviceRuntimeTest {

    @Test
    fun horizonExposesMetaSpatialAndLocalVpnCapabilities() {
        assertTrue(HorizonDeviceRuntime.supports(DeviceOperation.SHOW_SPATIAL_CONTROLS))
        assertTrue(HorizonDeviceRuntime.supports(DeviceOperation.START_VPN))
        assertFalse(HorizonDeviceRuntime.supports(DeviceOperation.START_TPROXY))
        assertTrue(HorizonDeviceRuntime.supports(DeviceOperation.START_TPROXY, isRooted = true))
        assertTrue(HorizonDeviceRuntime.supports(DeviceOperation.SELECT_PROFILE))
    }

    @Test
    fun horizonDoesNotClaimWearOrPairedDeviceCapabilities() {
        assertFalse(HorizonDeviceRuntime.supports(DeviceOperation.USE_TILE))
        assertFalse(HorizonDeviceRuntime.supports(DeviceOperation.UPDATE_COMPLICATION))
        assertFalse(HorizonDeviceRuntime.supports(DeviceOperation.CONTROL_PAIRED_DEVICE))
    }
}
