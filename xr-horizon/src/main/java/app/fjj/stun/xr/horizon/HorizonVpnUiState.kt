package app.fjj.stun.xr.horizon

import java.util.Locale

/**
 * UI-safe interpretation of the VPN service state.
 *
 * Unknown protocol values must never be rendered as DISCONNECTED: doing so could
 * invite a second tunnel start while the service is actually in an unrecognized state.
 */
internal enum class HorizonVpnUiState {
    CONNECTED,
    CONNECTING,
    DISCONNECTED,
    ERROR,
    UNKNOWN;

    companion object {
        fun parse(raw: String?): HorizonVpnUiState = when (raw?.trim()?.uppercase(Locale.ROOT)) {
            "CONNECTED" -> CONNECTED
            "CONNECTING", "RECONNECTING" -> CONNECTING
            "DISCONNECTED", "STOPPED", "IDLE" -> DISCONNECTED
            "ERROR", "FAILED" -> ERROR
            else -> UNKNOWN
        }
    }
}
