package app.fjj.stun.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VpnSocketProtectionTest {

    @Test
    fun `protect and bind success logs the exact bound network`() {
        val messages = mutableListOf<String>()
        val events = mutableListOf<String>()
        val protector = VpnSocketProtection(
            apiLevel = 28,
            underlyingNetwork = { "Network(100)" },
            protectSocket = { events += "protect:$it"; true },
            bindSocket = { events += "bind:$it"; "Network(100)" },
            log = { message, error -> assertEquals(null, error); messages += message },
        )

        assertTrue(protector.protect(43))
        assertEquals(listOf("protect:43", "bind:43"), events)
        assertTrue(messages.single().contains("protect=true bind=true"))
        assertTrue(messages.single().contains("network=Network(100)"))
    }

    @Test
    fun `protect failure never attempts network binding`() {
        var bindCalled = false
        val protector = VpnSocketProtection(
            apiLevel = 28,
            underlyingNetwork = { "Network(100)" },
            protectSocket = { false },
            bindSocket = { bindCalled = true; "Network(100)" },
            log = { _, _ -> },
        )

        assertFalse(protector.protect(85))
        assertFalse(bindCalled)
    }

    @Test
    fun `missing physical network fails closed after protect`() {
        val messages = mutableListOf<String>()
        val protector = VpnSocketProtection(
            apiLevel = 28,
            underlyingNetwork = { "unavailable" },
            protectSocket = { true },
            bindSocket = { null },
            log = { message, _ -> messages += message },
        )

        assertFalse(protector.protect(9))
        assertTrue(messages.single().contains("Network.bindSocket: fd=9 result=false"))
        assertEquals(VpnSocketProtection.FailureReason.BIND_NO_NETWORK, protector.lastFailureReason)
    }

    @Test
    fun `no physical network exception classifies as BIND_NO_NETWORK and clears on recovery`() {
        var offline = true
        val protector = VpnSocketProtection(
            apiLevel = 28,
            underlyingNetwork = { if (offline) "unavailable" else "Network(101)" },
            protectSocket = { true },
            bindSocket = {
                if (offline) throw NoPhysicalNetworkException("no physical route")
                "Network(101)"
            },
            log = { _, _ -> },
        )

        assertFalse(protector.protect(12))
        assertEquals(VpnSocketProtection.FailureReason.BIND_NO_NETWORK, protector.lastFailureReason)

        offline = false
        assertTrue(protector.protect(13))
        assertEquals(null, protector.lastFailureReason)
    }

    @Test
    fun `protect rejection clears distinguish from missing network`() {
        val protector = VpnSocketProtection(
            apiLevel = 28,
            underlyingNetwork = { "Network(100)" },
            protectSocket = { false },
            bindSocket = { "Network(100)" },
            log = { _, _ -> },
        )

        assertFalse(protector.protect(14))
        assertEquals(VpnSocketProtection.FailureReason.PROTECT_REJECTED, protector.lastFailureReason)
    }

    @Test
    fun `bind exception fails closed and is logged`() {
        val errors = mutableListOf<Throwable?>()
        val protector = VpnSocketProtection(
            apiLevel = 28,
            underlyingNetwork = { "Network(100)" },
            protectSocket = { true },
            bindSocket = { throw IllegalStateException("network lost during bind") },
            log = { _, error -> errors += error },
        )

        assertFalse(protector.protect(10))
        assertTrue(errors.single() is IllegalStateException)
    }

    @Test
    fun `protect exception fails closed and preserves diagnostic cause`() {
        val errors = mutableListOf<Throwable?>()
        val protector = VpnSocketProtection(
            apiLevel = 28,
            underlyingNetwork = { "Network(100)" },
            protectSocket = { throw SecurityException("permission denied") },
            bindSocket = { "Network(100)" },
            log = { _, error -> errors += error },
        )

        assertFalse(protector.protect(11))
        assertTrue(errors.single() is SecurityException)
    }

    @Test
    fun `startup order establishes TUN before Go and HEV`() {
        val events = mutableListOf<String>()
        val tun = VpnStartupSequence.run(
            establishTun = { events += "tun"; "tun-fd" },
            startEngine = { events += "go" },
            startForwarder = { fd -> assertEquals("tun-fd", fd); events += "hev" },
        )
        assertEquals("tun-fd", tun)
        assertEquals(listOf("tun", "go", "hev"), events)
    }

    @Test
    fun `Go startup failure never starts HEV and caller retains TUN for cleanup`() {
        val events = mutableListOf<String>()
        var ownedTun: String? = null
        val failure = runCatching {
            VpnStartupSequence.run(
                establishTun = { events += "tun"; "tun-fd".also { ownedTun = it } },
                startEngine = { events += "go"; throw IllegalStateException("Go startup failed") },
                startForwarder = { events += "hev" },
            )
        }.exceptionOrNull()
        assertTrue(failure is IllegalStateException)
        assertEquals("tun-fd", ownedTun)
        assertEquals(listOf("tun", "go"), events)
    }

    @Test
    fun `HEV startup failure is propagated`() {
        val events = mutableListOf<String>()
        val failure = runCatching {
            VpnStartupSequence.run(
                establishTun = { events += "tun"; "tun-fd" },
                startEngine = { events += "go" },
                startForwarder = { events += "hev"; throw IllegalStateException("HEV failed") },
            )
        }.exceptionOrNull()
        assertTrue(failure is IllegalStateException)
        assertEquals(listOf("tun", "go", "hev"), events)
    }

    @Test
    fun `TUN establishment failure prevents Go and HEV startup`() {
        val events = mutableListOf<String>()
        val failure = runCatching {
            VpnStartupSequence.run(
                establishTun = { events += "tun"; throw IllegalStateException("TUN failed") },
                startEngine = { events += "go" },
                startForwarder = { events += "hev" },
            )
        }.exceptionOrNull()
        assertTrue(failure is IllegalStateException)
        assertEquals(listOf("tun"), events)
    }

    @Test
    fun `switch policy does not interrupt newly bound socket on redundant startup callbacks`() {
        assertFalse(
            VpnNetworkSwitchPolicy.shouldNotifyEngine(
                vpnActive = true,
                previousNetwork = null,
                selectedNetwork = "wifi-1",
                lastBoundNetwork = "wifi-1",
                pendingReconnectAfterOutage = false,
            ),
        )
        assertFalse(
            VpnNetworkSwitchPolicy.shouldNotifyEngine(
                vpnActive = true,
                previousNetwork = null,
                selectedNetwork = "wifi-1",
                lastBoundNetwork = null,
                pendingReconnectAfterOutage = false,
            ),
        )
        assertTrue(
            VpnNetworkSwitchPolicy.shouldNotifyEngine(
                vpnActive = true,
                previousNetwork = "cell-1",
                selectedNetwork = "wifi-2",
                lastBoundNetwork = "cell-1",
                pendingReconnectAfterOutage = false,
            ),
        )
        assertTrue(
            VpnNetworkSwitchPolicy.shouldNotifyEngine(
                vpnActive = true,
                previousNetwork = null,
                selectedNetwork = "wifi-1",
                lastBoundNetwork = null,
                pendingReconnectAfterOutage = true,
            ),
        )
        assertFalse(
            VpnNetworkSwitchPolicy.shouldNotifyEngine(
                vpnActive = true,
                previousNetwork = "cell-1",
                selectedNetwork = null,
                lastBoundNetwork = "cell-1",
                pendingReconnectAfterOutage = false,
            ),
        )
    }
}
