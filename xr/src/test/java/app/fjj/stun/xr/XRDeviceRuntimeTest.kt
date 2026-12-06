package app.fjj.stun.xr

import app.fjj.stun.platform.DeviceOperation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class XRDeviceRuntimeTest {

    @Test
    fun spatialControlsRequireRuntimeCapability() {
        val spatial = XRDeviceRuntime.create(spatialUiEnabled = true)
        val fallback = XRDeviceRuntime.create(spatialUiEnabled = false)

        assertTrue(XRDeviceRuntime.supports(spatial, DeviceOperation.SHOW_SPATIAL_CONTROLS))
        assertFalse(XRDeviceRuntime.supports(fallback, DeviceOperation.SHOW_SPATIAL_CONTROLS))
    }

    @Test
    fun horizonOsUsesResizable2dRuntimeWithoutAndroidXrSpatialCapability() {
        val runtime = XRDeviceRuntime.create(
            spatialUiEnabled = true,
            isHorizonOs = true
        )

        assertEquals(app.fjj.stun.platform.DevicePlatform.HORIZON_OS, runtime.platform)
        assertFalse(XRDeviceRuntime.supports(runtime, DeviceOperation.SHOW_SPATIAL_CONTROLS))
        assertTrue(XRDeviceRuntime.supports(runtime, DeviceOperation.START_VPN))
        assertTrue(XRDeviceRuntime.supports(runtime, DeviceOperation.SELECT_PROFILE))
    }

    @Test
    fun localVpnAndProfileSelectionRemainAvailableInBothModes() {
        listOf(
            XRDeviceRuntime.create(spatialUiEnabled = true),
            XRDeviceRuntime.create(spatialUiEnabled = false)
        ).forEach { runtime ->
            assertTrue(XRDeviceRuntime.supports(runtime, DeviceOperation.START_VPN))
            assertTrue(XRDeviceRuntime.supports(runtime, DeviceOperation.SELECT_PROFILE))
        }
    }
}
