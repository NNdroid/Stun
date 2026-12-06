package app.fjj.stun.xr

import app.fjj.stun.platform.DeviceCapability
import app.fjj.stun.platform.DeviceCapabilityPolicy
import app.fjj.stun.platform.DeviceOperation
import app.fjj.stun.platform.DevicePlatform
import app.fjj.stun.platform.DeviceRuntime

/** Runtime adapter: spatial UI is exposed only when the OS reports it as enabled. */
internal object XRDeviceRuntime {
    fun create(spatialUiEnabled: Boolean, isRooted: Boolean = false): DeviceRuntime {
        val capabilities = buildSet {
            add(DeviceCapability.VPN_SERVICE)
            add(DeviceCapability.PROFILE_SELECTION)
            if (isRooted) add(DeviceCapability.TPROXY_SERVICE)
            if (spatialUiEnabled) add(DeviceCapability.SPATIAL_UI)
        }
        return DeviceRuntime(DevicePlatform.ANDROID_XR, capabilities)
    }

    fun supports(runtime: DeviceRuntime, operation: DeviceOperation): Boolean =
        DeviceCapabilityPolicy.supports(runtime, operation)
}
