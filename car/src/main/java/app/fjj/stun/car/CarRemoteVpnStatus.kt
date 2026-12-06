package app.fjj.stun.car

/**
 * Normalized status reported by a paired Stun endpoint.
 *
 * Unknown values are treated as ERROR rather than DISCONNECTED so protocol drift or
 * an older endpoint cannot silently present a failed status read as a healthy idle VPN.
 */
internal enum class CarRemoteVpnStatus {
    CONNECTED,
    CONNECTING,
    DISCONNECTED,
    ERROR
}

internal fun parseCarRemoteVpnStatus(value: String?): CarRemoteVpnStatus =
    when (value?.trim()?.uppercase()) {
        "CONNECTED" -> CarRemoteVpnStatus.CONNECTED
        "CONNECTING", "RECONNECTING" -> CarRemoteVpnStatus.CONNECTING
        "DISCONNECTED" -> CarRemoteVpnStatus.DISCONNECTED
        "ERROR" -> CarRemoteVpnStatus.ERROR
        else -> CarRemoteVpnStatus.ERROR
    }
