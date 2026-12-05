package app.fjj.stun.service

import java.util.concurrent.TimeUnit

/**
 * Logs every VpnService.protect(fd) decision at the Android boundary.
 *
 * Kept free of Android framework types so the fail-closed behavior and diagnostics
 * can be verified by local JVM tests, including the app's minimum API (28).
 */
internal class VpnSocketProtection(
    private val apiLevel: Int,
    private val underlyingNetwork: () -> String,
    private val protectSocket: (Int) -> Boolean,
    private val log: (String, Throwable?) -> Unit,
) {
    fun protect(fd: Int): Boolean {
        val startedAt = System.nanoTime()
        val network = runCatching(underlyingNetwork).getOrDefault("unavailable")
        return try {
            val protected = protectSocket(fd)
            val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt)
            log(
                "VpnService.protect: fd=$fd result=$protected api=$apiLevel underlying=$network elapsed_ms=$elapsedMs",
                null,
            )
            protected
        } catch (error: Exception) {
            val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt)
            log(
                "VpnService.protect threw: fd=$fd api=$apiLevel underlying=$network elapsed_ms=$elapsedMs",
                error,
            )
            false
        }
    }
}

/**
 * Enforces the startup invariant: TUN -> Go engine -> HEV forwarder.
 *
 * Go may dial the outer tunnel immediately during startEngine, so the TUN must
 * already exist and the SocketProtector must already be registered by the caller.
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
