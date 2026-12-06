package app.fjj.stun.wear

import app.fjj.stun.platform.DeviceCapability
import app.fjj.stun.platform.DeviceCapabilityPolicy
import app.fjj.stun.platform.DeviceOperation
import app.fjj.stun.platform.DevicePlatform
import app.fjj.stun.platform.DeviceRuntime

/** Capabilities actually available to this standalone Wear OS installation. */
internal object WearDeviceRuntime {
    fun create(isRooted: Boolean): DeviceRuntime {
        val capabilities = buildSet {
            add(DeviceCapability.VPN_SERVICE)
            add(DeviceCapability.PROFILE_SELECTION)
            add(DeviceCapability.PROFILE_IMPORT)
            add(DeviceCapability.TILE)
            add(DeviceCapability.COMPLICATION)
            if (isRooted) add(DeviceCapability.TPROXY_SERVICE)
        }
        return DeviceRuntime(DevicePlatform.WEAR_OS, capabilities)
    }

    fun supports(operation: DeviceOperation, isRooted: Boolean = false): Boolean =
        DeviceCapabilityPolicy.supports(create(isRooted), operation)
}
