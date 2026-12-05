package app.fjj.stun.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VpnSocketProtectionTest {

    @Test
    fun `API 28 protect success is logged with fd and underlying network`() {
        val messages = mutableListOf<String>()
        val protector = VpnSocketProtection(
            apiLevel = 28,
            underlyingNetwork = { "Network(100)" },
            protectSocket = { it == 43 },
            log = { message, error ->
                assertEquals(null, error)
                messages += message
            },
        )

        assertTrue(protector.protect(43))
        assertEquals(1, messages.size)
        assertTrue(messages.single().contains("fd=43"))
        assertTrue(messages.single().contains("result=true"))
        assertTrue(messages.single().contains("api=28"))
        assertTrue(messages.single().contains("underlying=Network(100)"))
        assertTrue(messages.single().contains("elapsed_ms="))
    }

    @Test
    fun `protect false remains fail closed and is logged`() {
        val messages = mutableListOf<String>()
        val protector = VpnSocketProtection(
            apiLevel = 28,
            underlyingNetwork = { "Network(100)" },
            protectSocket = { false },
            log = { message, _ -> messages += message },
        )

        assertFalse(protector.protect(85))
        assertTrue(messages.single().contains("fd=85"))
        assertTrue(messages.single().contains("result=false"))
    }

    @Test
    fun `protect exception fails closed and preserves diagnostic cause`() {
        val messages = mutableListOf<String>()
        val errors = mutableListOf<Throwable?>()
        val protector = VpnSocketProtection(
            apiLevel = 28,
            underlyingNetwork = { "unavailable" },
            protectSocket = { throw SecurityException("permission denied") },
            log = { message, error ->
                messages += message
                errors += error
            },
        )

        assertFalse(protector.protect(9))
        assertTrue(messages.single().contains("fd=9"))
        assertTrue(messages.single().contains("VpnService.protect threw"))
        assertTrue(errors.single() is SecurityException)
    }

    @Test
    fun `network diagnostics failure does not prevent protect`() {
        var called = false
        val messages = mutableListOf<String>()
        val protector = VpnSocketProtection(
            apiLevel = 28,
            underlyingNetwork = { throw IllegalStateException("network unavailable") },
            protectSocket = {
                called = true
                true
            },
            log = { message, _ -> messages += message },
        )

        assertTrue(protector.protect(7))
        assertTrue(called)
        assertTrue(messages.single().contains("underlying=unavailable"))
    }

    @Test
    fun `startup order establishes TUN before Go and HEV`() {
        val events = mutableListOf<String>()

        val tun = VpnStartupSequence.run(
            establishTun = {
                events += "tun"
                "tun-fd"
            },
            startEngine = { events += "go" },
            startForwarder = { fd ->
                assertEquals("tun-fd", fd)
                events += "hev"
            },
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
                establishTun = {
                    events += "tun"
                    "tun-fd".also { ownedTun = it }
                },
                startEngine = {
                    events += "go"
                    throw IllegalStateException("Go startup failed")
                },
                startForwarder = { events += "hev" },
            )
        }.exceptionOrNull()

        assertTrue(failure is IllegalStateException)
        assertEquals("tun-fd", ownedTun)
        assertEquals(listOf("tun", "go"), events)
    }

    @Test
    fun `HEV startup failure is propagated and VPN startup is not reported successful`() {
        val events = mutableListOf<String>()
        val failure = runCatching {
            VpnStartupSequence.run(
                establishTun = {
                    events += "tun"
                    "tun-fd"
                },
                startEngine = { events += "go" },
                startForwarder = {
                    events += "hev"
                    throw IllegalStateException("HEV native start failed")
                },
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
                establishTun = {
                    events += "tun"
                    throw IllegalStateException("TUN establish failed")
                },
                startEngine = { events += "go" },
                startForwarder = { events += "hev" },
            )
        }.exceptionOrNull()

        assertTrue(failure is IllegalStateException)
        assertEquals(listOf("tun"), events)
    }
}
