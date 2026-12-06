package app.fjj.stun.platform

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceCapabilityPolicyTest {

    @Test
    fun standaloneWearCanStartVpnWithoutPhoneCompanion() {
        val watch = DeviceRuntime(
            platform = DevicePlatform.WEAR_OS,
            capabilities = setOf(
                DeviceCapability.VPN_SERVICE,
                DeviceCapability.PROFILE_SELECTION,
                DeviceCapability.PROFILE_IMPORT,
                DeviceCapability.TILE,
                DeviceCapability.COMPLICATION
            )
        )

        assertTrue(DeviceCapabilityPolicy.supports(watch, DeviceOperation.START_VPN))
        assertTrue(DeviceCapabilityPolicy.supports(watch, DeviceOperation.IMPORT_PROFILE))
        assertTrue(DeviceCapabilityPolicy.supports(watch, DeviceOperation.USE_TILE))
        assertFalse(DeviceCapabilityPolicy.supports(watch, DeviceOperation.CONTROL_PAIRED_DEVICE))
    }

    @Test
    fun missingCapabilityIsReportedPrecisely() {
        val car = DeviceRuntime(
            platform = DevicePlatform.ANDROID_AUTOMOTIVE,
            capabilities = setOf(DeviceCapability.VPN_SERVICE)
        )

        val result = DeviceCapabilityPolicy.evaluate(car, DeviceOperation.START_TPROXY)

        assertFalse(result.available)
        assertEquals(setOf(DeviceCapability.TPROXY_SERVICE), result.missingCapabilities)
    }

    @Test
    fun statusAndStopRemainAvailableWithoutOptionalUiCapabilities() {
        val xr = DeviceRuntime(
            platform = DevicePlatform.ANDROID_XR,
            capabilities = emptySet()
        )

        assertTrue(DeviceCapabilityPolicy.supports(xr, DeviceOperation.OBSERVE_CONNECTION_STATUS))
        assertTrue(DeviceCapabilityPolicy.supports(xr, DeviceOperation.STOP_ACTIVE_SERVICE))
        assertFalse(DeviceCapabilityPolicy.supports(xr, DeviceOperation.SHOW_SPATIAL_CONTROLS))
    }

    @Test
    fun androidAutoAndAutomotiveRemainDistinctTargets() {
        val projection = DeviceRuntime(DevicePlatform.ANDROID_AUTO, emptySet())
        val automotive = DeviceRuntime(DevicePlatform.ANDROID_AUTOMOTIVE, emptySet())

        assertEquals(DevicePlatform.ANDROID_AUTO, projection.platform)
        assertEquals(DevicePlatform.ANDROID_AUTOMOTIVE, automotive.platform)
        assertFalse(projection.platform == automotive.platform)
    }

    @Test
    fun horizonAndAndroidXrRemainDistinctTargets() {
        val androidXr = DeviceRuntime(DevicePlatform.ANDROID_XR, setOf(DeviceCapability.SPATIAL_UI))
        val horizon = DeviceRuntime(DevicePlatform.HORIZON_OS, emptySet())

        assertTrue(DeviceCapabilityPolicy.supports(androidXr, DeviceOperation.SHOW_SPATIAL_CONTROLS))
        assertFalse(DeviceCapabilityPolicy.supports(horizon, DeviceOperation.SHOW_SPATIAL_CONTROLS))
    }

    @Test
    fun everyOperationHasAnExplicitRequirement() {
        val runtime = DeviceRuntime(DevicePlatform.PHONE, emptySet())

        DeviceOperation.values().forEach { operation ->
            val result = DeviceCapabilityPolicy.evaluate(runtime, operation)
            assertEquals(result.available, result.missingCapabilities.isEmpty())
        }
    }
}
