package app.fjj.stun.service

import java.util.concurrent.TimeUnit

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
    fun protect(fd: Int): Boolean {
        val startedAt = System.nanoTime()
        val observedNetwork = runCatching(underlyingNetwork).getOrDefault("unavailable")

        val protected = try {
            protectSocket(fd)
        } catch (error: Exception) {
            log(
                "VpnService.protect threw: fd=$fd api=$apiLevel underlying=$observedNetwork",
                error,
            )
            return false
        }
        if (!protected) {
            log(
                "VpnService.protect: fd=$fd result=false api=$apiLevel underlying=$observedNetwork elapsed_ms=${elapsedMs(startedAt)}",
                null,
            )
            return false
        }

        val boundNetwork = try {
            bindSocket(fd)
        } catch (error: Exception) {
            log(
                "Network.bindSocket threw: fd=$fd api=$apiLevel observed_network=$observedNetwork elapsed_ms=${elapsedMs(startedAt)}",
                error,
            )
            return false
        }
        if (boundNetwork.isNullOrBlank()) {
            log(
                "Network.bindSocket: fd=$fd result=false api=$apiLevel observed_network=$observedNetwork elapsed_ms=${elapsedMs(startedAt)}",
                null,
            )
            return false
        }

        log(
            "Socket protected and bound: fd=$fd protect=true bind=true network=$boundNetwork api=$apiLevel elapsed_ms=${elapsedMs(startedAt)}",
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
