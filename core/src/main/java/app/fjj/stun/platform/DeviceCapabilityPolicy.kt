package app.fjj.stun.platform

/**
 * Concrete runtime target supplied by the owning app module.
 *
 * These values intentionally distinguish Android Auto projection from AAOS and
 * Android XR from Horizon OS. Callers must not infer one target from UI mode,
 * screen size, or a device model name.
 */
enum class DevicePlatform {
    PHONE,
    ANDROID_TV,
    ANDROID_AUTO,
    ANDROID_AUTOMOTIVE,
    ANDROID_XR,
    HORIZON_OS,
    WEAR_OS
}

/**
 * Runtime capabilities discovered by the platform adapter.
 *
 * This is deliberately not a list of features a platform is assumed to support:
 * each adapter must populate it from actual OS/runtime/service availability.
 */
enum class DeviceCapability {
    VPN_SERVICE,
    TPROXY_SERVICE,
    PROFILE_SELECTION,
    PROFILE_IMPORT,
    ACTIVE_CONNECTIONS,
    LIVE_LOGS,
    SPATIAL_UI,
    TILE,
    COMPLICATION,
    VOICE_CONTROL,
    REMOTE_DEVICE_CONTROL
}

/** User-facing operations whose availability can be evaluated consistently. */
enum class DeviceOperation {
    OBSERVE_CONNECTION_STATUS,
    START_VPN,
    START_TPROXY,
    STOP_ACTIVE_SERVICE,
    SELECT_PROFILE,
    IMPORT_PROFILE,
    VIEW_ACTIVE_CONNECTIONS,
    VIEW_LIVE_LOGS,
    SHOW_SPATIAL_CONTROLS,
    USE_TILE,
    UPDATE_COMPLICATION,
    USE_VOICE_CONTROL,
    CONTROL_PAIRED_DEVICE
}

/**
 * Immutable description of the current app runtime.
 *
 * [capabilities] must describe this installation and current runtime, not what
 * the hardware family might theoretically support. A Wear OS build can therefore
 * run fully standalone with no paired-device capability at all.
 */
data class DeviceRuntime(
    val platform: DevicePlatform,
    val capabilities: Set<DeviceCapability>
)

data class OperationAvailability(
    val available: Boolean,
    val missingCapabilities: Set<DeviceCapability> = emptySet()
) {
    init {
        require(available == missingCapabilities.isEmpty()) {
            "Available operations must have no missing capabilities"
        }
    }
}

/**
 * Single source of truth for capability gating across form factors.
 *
 * This policy does not start or stop services and does not replace Android
 * permission/consent flows. It only answers whether the runtime adapter has
 * declared the capability required by an operation.
 */
object DeviceCapabilityPolicy {

    private val requirements: Map<DeviceOperation, Set<DeviceCapability>> = mapOf(
        DeviceOperation.OBSERVE_CONNECTION_STATUS to emptySet(),
        DeviceOperation.START_VPN to setOf(DeviceCapability.VPN_SERVICE),
        DeviceOperation.START_TPROXY to setOf(DeviceCapability.TPROXY_SERVICE),
        DeviceOperation.STOP_ACTIVE_SERVICE to emptySet(),
        DeviceOperation.SELECT_PROFILE to setOf(DeviceCapability.PROFILE_SELECTION),
        DeviceOperation.IMPORT_PROFILE to setOf(DeviceCapability.PROFILE_IMPORT),
        DeviceOperation.VIEW_ACTIVE_CONNECTIONS to setOf(DeviceCapability.ACTIVE_CONNECTIONS),
        DeviceOperation.VIEW_LIVE_LOGS to setOf(DeviceCapability.LIVE_LOGS),
        DeviceOperation.SHOW_SPATIAL_CONTROLS to setOf(DeviceCapability.SPATIAL_UI),
        DeviceOperation.USE_TILE to setOf(DeviceCapability.TILE),
        DeviceOperation.UPDATE_COMPLICATION to setOf(DeviceCapability.COMPLICATION),
        DeviceOperation.USE_VOICE_CONTROL to setOf(DeviceCapability.VOICE_CONTROL),
        DeviceOperation.CONTROL_PAIRED_DEVICE to setOf(DeviceCapability.REMOTE_DEVICE_CONTROL)
    )

    fun evaluate(runtime: DeviceRuntime, operation: DeviceOperation): OperationAvailability {
        // Keep the runtime parameter explicit: the same operation may be available
        // on one installation and unavailable on another installation of the same app.
        require(requirements.containsKey(operation)) { "Unknown device operation: $operation" }
        val required = requirements.getValue(operation)
        val missing = required - runtime.capabilities
        return OperationAvailability(
            available = missing.isEmpty(),
            missingCapabilities = missing
        )
    }

    fun supports(runtime: DeviceRuntime, operation: DeviceOperation): Boolean =
        evaluate(runtime, operation).available
}
