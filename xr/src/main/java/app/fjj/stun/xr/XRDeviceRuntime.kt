package app.fjj.stun.xr

import app.fjj.stun.platform.DeviceCapability
import app.fjj.stun.platform.DeviceCapabilityPolicy
import app.fjj.stun.platform.DeviceOperation
import app.fjj.stun.platform.DevicePlatform
import app.fjj.stun.platform.DeviceRuntime

/** Runtime adapter: spatial UI is exposed only when the OS reports it as enabled. */
internal object XRDeviceRuntime {
    fun create(
        spatialUiEnabled: Boolean,
        isHorizonOs: Boolean = false
    ): DeviceRuntime {
        val capabilities = buildSet {
            add(DeviceCapability.VPN_SERVICE)
            add(DeviceCapability.TPROXY_SERVICE)
            add(DeviceCapability.PROFILE_SELECTION)
            // Jetpack XR SpatialPanel is an Android XR capability. Horizon OS runs this
            // installation as a resizable 2D panel and must not be mislabeled as Android XR.
            if (spatialUiEnabled && !isHorizonOs) add(DeviceCapability.SPATIAL_UI)
        }
        val platform = if (isHorizonOs) DevicePlatform.HORIZON_OS else DevicePlatform.ANDROID_XR
        return DeviceRuntime(platform, capabilities)
    }

    fun supports(runtime: DeviceRuntime, operation: DeviceOperation): Boolean =
        DeviceCapabilityPolicy.supports(runtime, operation)
}
