package app.fjj.stun.service

import java.util.concurrent.TimeUnit

internal class NoPhysicalNetworkException(
    message: String,
    cause: Throwable? = null,
) : IllegalStateException(message, cause)

/**
 * Runs the Android VPN exemption and physical-network bind on the raw socket
 * before Go's Dialer proceeds to connect(). The bind callback returns the exact
 * network it used so diagnostics cannot race a later network handover.
 */
internal class VpnSocketProtection(
    private val apiLevel: Int,
    private val underlyingNetwork: () -> String,
    private val protectSocket: (Int) -> Boolean,
    private val bindSocket: (Int) -> String?,
    private val log: (String, Throwable?) -> Unit,
) {
    internal enum class FailureReason {
        PROTECT_THREW,
        PROTECT_REJECTED,
        BIND_NO_NETWORK,
        BIND_FAILED,
    }

    @Volatile
    var lastFailureReason: FailureReason? = null
        private set

    fun protect(fd: Int): Boolean {
        val startedAt = System.nanoTime()
        val observedNetwork = runCatching(underlyingNetwork).getOrDefault("unavailable")

        val protected = try {
            protectSocket(fd)
        } catch (error: Exception) {
            lastFailureReason = FailureReason.PROTECT_THREW
            log(
                "VpnService.protect threw: fd=$fd api=$apiLevel underlying=$observedNetwork",
                error,
            )
            return false
        }
        if (!protected) {
            lastFailureReason = FailureReason.PROTECT_REJECTED
            log(
                "VpnService.protect: fd=$fd result=false api=$apiLevel underlying=$observedNetwork elapsed_ms=${elapsedMs(startedAt)}",
                null,
            )
            return false
        }

        val boundNetwork = try {
            bindSocket(fd)
        } catch (error: NoPhysicalNetworkException) {
            lastFailureReason = FailureReason.BIND_NO_NETWORK
            log(
                "Network.bindSocket: fd=$fd result=false reason=no_physical_network api=$apiLevel observed_network=$observedNetwork elapsed_ms=${elapsedMs(startedAt)}",
                error,
            )
            return false
        } catch (error: Exception) {
            lastFailureReason = FailureReason.BIND_FAILED
            log(
                "Network.bindSocket threw: fd=$fd api=$apiLevel observed_network=$observedNetwork elapsed_ms=${elapsedMs(startedAt)}",
                error,
            )
            return false
        }
        if (boundNetwork.isNullOrBlank()) {
            lastFailureReason = FailureReason.BIND_NO_NETWORK
            log(
                "Network.bindSocket: fd=$fd result=false api=$apiLevel observed_network=$observedNetwork elapsed_ms=${elapsedMs(startedAt)}",
                null,
            )
            return false
        }

        lastFailureReason = null
        log(
            "Socket protected and bound: socket_id=$fd fd=$fd protect=true bind=true protect_result=true bind_result=true network=$boundNetwork api=$apiLevel bind_timestamp_ns=${System.nanoTime()} elapsed_ms=${elapsedMs(startedAt)}",
            null,
        )
        return true
    }

    private fun elapsedMs(startedAt: Long): Long =
        TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt)
}

/**
 * Enforces the startup invariant: TUN -> Go engine -> HEV forwarder.
 */
internal object VpnStartupSequence {
    fun <T> run(
        establishTun: () -> T,
        startEngine: () -> Unit,
        startForwarder: (T) -> Unit,
    ): T {
        val tun = establishTun()
        startEngine()
        startForwarder(tun)
        return tun
    }
}

/**
 * Decides whether a physical-network callback requires interrupting Go's active socket/dial.
 * Suppresses redundant startup callbacks targeting the already-bound network so newly
 * started VPN sockets stay connected, while still waking immediately after outages or real
 * default-network switches.
 */
internal object VpnNetworkSwitchPolicy {
    fun shouldNotifyEngine(
        vpnActive: Boolean,
        previousNetwork: Any?,
        selectedNetwork: Any?,
        lastBoundNetwork: Any?,
        pendingReconnectAfterOutage: Boolean,
    ): Boolean {
        if (!vpnActive || selectedNetwork == null) return false
        if (pendingReconnectAfterOutage) return true
        if (lastBoundNetwork != null) return lastBoundNetwork != selectedNetwork
        return previousNetwork != null && previousNetwork != selectedNetwork
    }
}
