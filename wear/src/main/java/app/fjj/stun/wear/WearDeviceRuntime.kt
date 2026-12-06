package app.fjj.stun.wear

import app.fjj.stun.platform.DeviceCapability
import app.fjj.stun.platform.DeviceCapabilityPolicy
import app.fjj.stun.platform.DeviceOperation
import app.fjj.stun.platform.DevicePlatform
import app.fjj.stun.platform.DeviceRuntime

/** Capabilities actually shipped by the standalone Wear OS application module. */
internal object WearDeviceRuntime {
    val runtime = DeviceRuntime(
        platform = DevicePlatform.WEAR_OS,
        capabilities = setOf(
            DeviceCapability.VPN_SERVICE,
            DeviceCapability.TPROXY_SERVICE,
            DeviceCapability.PROFILE_SELECTION,
            DeviceCapability.PROFILE_IMPORT,
            DeviceCapability.TILE,
            DeviceCapability.COMPLICATION
        )
    )

    fun supports(operation: DeviceOperation): Boolean =
        DeviceCapabilityPolicy.supports(runtime, operation)
}
