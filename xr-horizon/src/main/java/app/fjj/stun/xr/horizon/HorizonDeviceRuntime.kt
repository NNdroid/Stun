package app.fjj.stun.xr.horizon

import app.fjj.stun.platform.DeviceCapability
import app.fjj.stun.platform.DeviceCapabilityPolicy
import app.fjj.stun.platform.DeviceOperation
import app.fjj.stun.platform.DevicePlatform
import app.fjj.stun.platform.DeviceRuntime

/** Horizon OS uses the Meta Spatial runtime; it is not inferred from Android XR APIs. */
internal object HorizonDeviceRuntime {
    val runtime = DeviceRuntime(
        platform = DevicePlatform.HORIZON_OS,
        capabilities = setOf(
            DeviceCapability.VPN_SERVICE,
            DeviceCapability.TPROXY_SERVICE,
            DeviceCapability.PROFILE_SELECTION,
            DeviceCapability.SPATIAL_UI
        )
    )

    fun supports(operation: DeviceOperation): Boolean =
        DeviceCapabilityPolicy.supports(runtime, operation)
}
