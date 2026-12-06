package app.fjj.stun.car

import java.util.Locale

/**
 * Normalized status reported by a paired Stun endpoint.
 *
 * Unknown values remain UNKNOWN rather than DISCONNECTED: protocol drift must never
 * make Android Auto offer a start action against a tunnel whose state is not understood.
 */
internal enum class CarRemoteVpnStatus {
    CONNECTED,
    CONNECTING,
    DISCONNECTED,
    ERROR,
    UNKNOWN
}

internal fun parseCarRemoteVpnStatus(value: String?): CarRemoteVpnStatus =
    when (value?.trim()?.uppercase(Locale.ROOT)) {
        "CONNECTED" -> CarRemoteVpnStatus.CONNECTED
        "CONNECTING", "RECONNECTING" -> CarRemoteVpnStatus.CONNECTING
        "DISCONNECTED", "STOPPED", "IDLE" -> CarRemoteVpnStatus.DISCONNECTED
        "ERROR", "FAILED" -> CarRemoteVpnStatus.ERROR
        else -> CarRemoteVpnStatus.UNKNOWN
    }
