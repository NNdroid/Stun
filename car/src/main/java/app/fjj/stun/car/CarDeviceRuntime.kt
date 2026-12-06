package app.fjj.stun.car

import app.fjj.stun.platform.DeviceCapability
import app.fjj.stun.platform.DeviceCapabilityPolicy
import app.fjj.stun.platform.DeviceOperation
import app.fjj.stun.platform.DevicePlatform
import app.fjj.stun.platform.DeviceRuntime
import androidx.car.app.connection.CarConnection

/** Distinguishes the phone projection controller from the native AAOS VPN host. */
internal object CarDeviceRuntime {

    fun create(
        connectionType: Int,
        hasBluetoothConnectPermission: Boolean
    ): DeviceRuntime = when (connectionType) {
        CarConnection.CONNECTION_TYPE_NATIVE -> automotive()
        CarConnection.CONNECTION_TYPE_PROJECTION -> DeviceRuntime(
            platform = DevicePlatform.ANDROID_AUTO,
            capabilities = buildSet {
                if (hasBluetoothConnectPermission) {
                    add(DeviceCapability.REMOTE_DEVICE_CONTROL)
                    add(DeviceCapability.PROFILE_SELECTION)
                }
            }
        )
        else -> DeviceRuntime(DevicePlatform.PHONE, emptySet())
    }

    fun localHost(isAutomotive: Boolean, isRooted: Boolean = false): DeviceRuntime {
        val capabilities = buildSet {
            add(DeviceCapability.VPN_SERVICE)
            add(DeviceCapability.PROFILE_SELECTION)
            if (isRooted) add(DeviceCapability.TPROXY_SERVICE)
        }
        return DeviceRuntime(
            platform = if (isAutomotive) DevicePlatform.ANDROID_AUTOMOTIVE else DevicePlatform.PHONE,
            capabilities = capabilities
        )
    }

    fun automotive(isRooted: Boolean = false): DeviceRuntime =
        localHost(isAutomotive = true, isRooted = isRooted)

    fun supports(runtime: DeviceRuntime, operation: DeviceOperation): Boolean =
        DeviceCapabilityPolicy.supports(runtime, operation)
}
