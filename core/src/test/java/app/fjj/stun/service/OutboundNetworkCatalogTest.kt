package app.fjj.stun.service

import android.app.Application
import android.net.LinkAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.net.InetAddress

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class OutboundNetworkCatalogTest {

    private fun link(host: String): LinkAddress =
        ReflectionHelpers.callConstructor(
            LinkAddress::class.java,
            ReflectionHelpers.ClassParameter.from(InetAddress::class.java, InetAddress.getByName(host)),
            ReflectionHelpers.ClassParameter.from(Int::class.javaPrimitiveType, 24),
        )

    @Test
    fun classifySplitsV4AndV6AndDeduplicates() {
        val (v4, v6) = classifyLinkAddresses(
            listOf(
                link("192.168.1.5"),
                link("10.0.0.2"),
                link("192.168.1.5"), // duplicate
                link("2001:db8::1"),
                link("fd00::abcd"),
                link("2001:db8::1"), // duplicate
            )
        )
        assertEquals(listOf("192.168.1.5", "10.0.0.2"), v4)
        assertEquals(listOf("2001:db8::1", "fd00::abcd"), v6)
    }

    @Test
    fun classifyDropsLoopbackAndLinkLocal() {
        val (v4, v6) = classifyLinkAddresses(
            listOf(
                link("127.0.0.1"),
                link("169.254.1.2"),
                link("::1"),
                link("fe80::1"),
                link("192.168.0.9"),
                link("2001:db8::9"),
            )
        )
        assertEquals(listOf("192.168.0.9"), v4)
        assertEquals(listOf("2001:db8::9"), v6)
    }

    @Test
    fun classifyKeepsAddressFamiliesDistinct() {
        // Guard against an implementation that lumps all hosts into one list.
        val (v4, v6) = classifyLinkAddresses(listOf(link("8.8.8.8"), link("2001:4860:4860::8888")))
        assertTrue(v4.all { it.contains('.') && !it.contains(':') })
        assertTrue(v6.all { it.contains(':') })
    }

    @Test
    fun compressIpv6NormalizesExpandedFormsCanonically() {
        assertEquals("2001:db8::1", compressIpv6("2001:0db8:0000:0000:0000:0000:0000:0001"))
        assertEquals("fd00::abcd", compressIpv6("fd00:0:0:0:0:0:0:abcd"))
        assertEquals("::", compressIpv6("0:0:0:0:0:0:0:0"))
        assertEquals("2001:db8:0:1::1", compressIpv6("2001:db8:0:1:0:0:0:1"))
    }

    @Test
    fun compressIpv6OnlyShortensLongAddresses() {
        assertEquals("2001:db8::1", OutboundNetworkOption.compressIpv6ForLabel("2001:db8::1"))
        val long = "2001:0db8:85a3:0000:0000:8a2e:0370:7334"
        val compressed = OutboundNetworkOption.compressIpv6ForLabel(long)
        assertTrue("compressed must be shorter: $compressed", compressed.length < long.length)
        assertTrue("keeps leading hextets: $compressed", compressed.startsWith("2001:0db8:"))
        assertTrue("keeps trailing hextets: $compressed", compressed.endsWith(":0370:7334"))
        assertTrue("marks elision: $compressed", compressed.contains("…"))
    }

    @Test
    fun ipv6CompressHandlesMaxLengthBoundary() {
        // Exactly at the limit -> verbatim; one over -> compressed.
        val exact = "a:b:c:d:e:f:1:2" // 15 chars
        assertEquals(exact, OutboundNetworkOption.compressIpv6ForLabel(exact, 15))
        val over = "aaaa:bbbb:cccc:dddd:eeee:ffff:1111:2222"
        assertTrue(OutboundNetworkOption.compressIpv6ForLabel(over, 15).contains("…"))
    }

    @Test
    fun toJsonObjectExposesBothIpArrays() {
        val option = OutboundNetworkOption(
            id = "wifi",
            supported = true,
            active = true,
            metered = false,
            interfaceNames = listOf("wlan0"),
            ipv4Addresses = listOf("192.168.1.5"),
            ipv6Addresses = listOf("2001:db8::1"),
        )
        val json = option.toJsonObject()
        assertEquals("192.168.1.5", json.getJSONArray("ipv4Addresses").getString(0))
        assertEquals("2001:db8::1", json.getJSONArray("ipv6Addresses").getString(0))
    }

    @Test
    fun optionDefaultsToEmptyIpArrays() {
        // Backwards compatibility: callers constructing options without IPs must still work.
        val option = OutboundNetworkOption("auto", true, false, false, emptyList())
        assertTrue(option.ipv4Addresses.isEmpty())
        assertTrue(option.ipv6Addresses.isEmpty())
    }
}
