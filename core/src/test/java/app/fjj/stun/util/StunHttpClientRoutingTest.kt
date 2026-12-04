package app.fjj.stun.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StunHttpClientRoutingTest {
    @Test
    fun bypassesLoopbackPrivateAndLinkLocalIpv4() {
        listOf("localhost", "127.0.0.1", "10.0.0.8", "172.16.1.2", "192.168.1.10", "169.254.1.1")
            .forEach { assertTrue("$it must bypass SOCKS", StunHttpClient.isLocalOrPrivateHost(it)) }
    }

    @Test
    fun bypassesIpv6LocalRanges() {
        listOf("::1", "fc00::1", "fd12:3456::1", "fe80::1", "ff02::1")
            .forEach { assertTrue("$it must bypass SOCKS", StunHttpClient.isLocalOrPrivateHost(it)) }
    }

    @Test
    fun bypassesLocalDnsSuffixes() {
        listOf("printer.local", "router.lan", "device.home.arpa", "service.internal", "test.localhost")
            .forEach { assertTrue("$it must bypass SOCKS", StunHttpClient.isLocalOrPrivateHost(it)) }
    }

    @Test
    fun keepsPublicDestinationsOnProxyEligiblePath() {
        listOf("8.8.8.8", "1.1.1.1", "2606:4700:4700::1111", "example.com")
            .forEach { assertFalse("$it must remain proxy eligible", StunHttpClient.isLocalOrPrivateHost(it)) }
    }
}
