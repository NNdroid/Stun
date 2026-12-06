package app.fjj.stun.xr.horizon

import app.fjj.stun.platform.DeviceCapability
import app.fjj.stun.platform.DeviceCapabilityPolicy
import app.fjj.stun.platform.DeviceOperation
import app.fjj.stun.platform.DevicePlatform
import app.fjj.stun.platform.DeviceRuntime

/** Horizon OS uses Meta Spatial UI; TProxy is advertised only after a real root check. */
internal object HorizonDeviceRuntime {
    fun create(isRooted: Boolean): DeviceRuntime {
        val capabilities = buildSet {
            add(DeviceCapability.VPN_SERVICE)
            add(DeviceCapability.PROFILE_SELECTION)
            add(DeviceCapability.SPATIAL_UI)
            if (isRooted) add(DeviceCapability.TPROXY_SERVICE)
        }
        return DeviceRuntime(DevicePlatform.HORIZON_OS, capabilities)
    }

    fun supports(operation: DeviceOperation, isRooted: Boolean = false): Boolean =
        DeviceCapabilityPolicy.supports(create(isRooted), operation)
}
