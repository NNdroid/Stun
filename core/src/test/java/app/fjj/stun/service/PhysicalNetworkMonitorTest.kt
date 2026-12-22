package app.fjj.stun.service

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.IpPrefix
import android.net.LinkAddress
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkInfo
import android.net.RouteInfo
import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.shadows.ShadowNetworkInfo
import org.robolectric.util.ReflectionHelpers
import java.net.InetAddress

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PhysicalNetworkMonitorTest {

    private fun buildPhysicalCapabilities(transport: Int): NetworkCapabilities {
        val caps = ShadowNetworkCapabilities.newInstance()
        val shadow = Shadows.shadowOf(caps)
        shadow.addTransportType(transport)
        shadow.addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        shadow.addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
        shadow.addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        shadow.addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED)
        return caps
    }

    private fun buildVpnCapabilities(): NetworkCapabilities {
        val caps = ShadowNetworkCapabilities.newInstance()
        val shadow = Shadows.shadowOf(caps)
        shadow.addTransportType(NetworkCapabilities.TRANSPORT_VPN)
        shadow.addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        return caps
    }

    private fun buildDefaultRouteLinkProperties(iface: String, address: String, gateway: String): LinkProperties {
        val lp = LinkProperties()
        lp.interfaceName = iface
        val linkAddr = ReflectionHelpers.callConstructor(
            LinkAddress::class.java,
            ReflectionHelpers.ClassParameter.from(InetAddress::class.java, InetAddress.getByName(address)),
            ReflectionHelpers.ClassParameter.from(Int::class.javaPrimitiveType, 24),
        )
        lp.setLinkAddresses(listOf(linkAddr))
        val prefix = ReflectionHelpers.callConstructor(
            IpPrefix::class.java,
            ReflectionHelpers.ClassParameter.from(InetAddress::class.java, InetAddress.getByName("0.0.0.0")),
            ReflectionHelpers.ClassParameter.from(Int::class.javaPrimitiveType, 0),
        )
        val route = ReflectionHelpers.callConstructor(
            RouteInfo::class.java,
            ReflectionHelpers.ClassParameter.from(IpPrefix::class.java, prefix),
            ReflectionHelpers.ClassParameter.from(InetAddress::class.java, InetAddress.getByName(gateway)),
            ReflectionHelpers.ClassParameter.from(String::class.java, iface),
        )
        lp.addRoute(route)
        return lp
    }

    @Suppress("DEPRECATION")
    private fun connectedInfo(type: Int): NetworkInfo =
        ShadowNetworkInfo.newInstance(
            NetworkInfo.DetailedState.CONNECTED,
            type,
            0,
            true,
            NetworkInfo.State.CONNECTED,
        )

    @Test
    @Suppress("DEPRECATION")
    fun `monitor excludes vpn self interface and updates metered state when default physical network switches`() {
        val context = RuntimeEnvironment.getApplication()
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val shadowCm = Shadows.shadowOf(cm)

        val cellular = ShadowNetwork.newInstance(101)
        val wifi = ShadowNetwork.newInstance(102)
        val vpnSelf = ShadowNetwork.newInstance(999)

        val cellInfo = connectedInfo(ConnectivityManager.TYPE_MOBILE)
        val wifiInfo = connectedInfo(ConnectivityManager.TYPE_WIFI)
        val vpnInfo = connectedInfo(ConnectivityManager.TYPE_VPN)

        val cellCaps = buildPhysicalCapabilities(NetworkCapabilities.TRANSPORT_CELLULAR)
        val cellProps = buildDefaultRouteLinkProperties("rmnet_data0", "10.10.0.2", "10.10.0.1")
        val wifiCaps = buildPhysicalCapabilities(NetworkCapabilities.TRANSPORT_WIFI)
        val wifiProps = buildDefaultRouteLinkProperties("wlan0", "192.168.1.50", "192.168.1.1")
        val vpnCaps = buildVpnCapabilities()
        val vpnProps = buildDefaultRouteLinkProperties("tun0", "10.0.0.2", "10.0.0.1")

        shadowCm.addNetwork(cellular, cellInfo)
        shadowCm.setNetworkCapabilities(cellular, cellCaps)
        shadowCm.setLinkProperties(cellular, cellProps)
        shadowCm.addNetwork(wifi, wifiInfo)
        val unvalidatedWifiCaps = ShadowNetworkCapabilities.newInstance().also { caps ->
            Shadows.shadowOf(caps).apply {
                addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED)
            }
        }
        shadowCm.setNetworkCapabilities(wifi, unvalidatedWifiCaps)
        shadowCm.setLinkProperties(wifi, wifiProps)
        shadowCm.addNetwork(vpnSelf, vpnInfo)
        shadowCm.setNetworkCapabilities(vpnSelf, vpnCaps)
        shadowCm.setLinkProperties(vpnSelf, vpnProps)
        shadowCm.setActiveNetworkInfo(cellInfo)

        val events = mutableListOf<Triple<Network?, Network?, Boolean>>()
        val monitor = PhysicalNetworkMonitor(context, "MonitorTest") { prev, cur, metered, _ ->
            events += Triple(prev, cur, metered)
        }

        monitor.start()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertEquals(cellular, monitor.currentNetwork)
        assertTrue(monitor.currentNetworkMetered)

        // Seed cellular via system default callback as Android does when cellular is active default.
        shadowCm.networkCallbacks.toList().forEach { cb ->
            cb.onAvailable(cellular)
            cb.onCapabilitiesChanged(cellular, cellCaps)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val settledEventCount = events.size

        // Simulate VPN startup: Android switches activeNetwork to vpnSelf even after Wi-Fi validates.
        // Because cellular was preserved as preferredDefaultNetwork, VPN startup must NOT drop/flip it.
        shadowCm.setNetworkCapabilities(wifi, wifiCaps)
        shadowCm.setActiveNetworkInfo(vpnInfo)
        shadowCm.networkCallbacks.toList().forEach { cb ->
            cb.onAvailable(vpnSelf)
            cb.onCapabilitiesChanged(vpnSelf, vpnCaps)
            cb.onLinkPropertiesChanged(vpnSelf, vpnProps)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertNotEquals(vpnSelf, monitor.currentNetwork)
        assertEquals(cellular, monitor.currentNetwork)
        assertEquals(settledEventCount, events.size)

        // Switching non-VPN default to Wi-Fi follows default to Wi-Fi and marks metered = false.
        shadowCm.networkCallbacks.toList().forEach { cb ->
            cb.onAvailable(wifi)
            cb.onCapabilitiesChanged(wifi, wifiCaps)
            cb.onLinkPropertiesChanged(wifi, wifiProps)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertEquals(wifi, monitor.currentNetwork)
        assertFalse(monitor.currentNetworkMetered)

        // Switching non-VPN default back to Cellular follows default and marks metered = true.
        shadowCm.networkCallbacks.toList().forEach { cb ->
            cb.onAvailable(cellular)
            cb.onCapabilitiesChanged(cellular, cellCaps)
            cb.onLinkPropertiesChanged(cellular, cellProps)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertEquals(cellular, monitor.currentNetwork)
        assertTrue(monitor.currentNetworkMetered)
        assertTrue(events.any { it.second == wifi && !it.third })
        assertTrue(events.any { it.second == cellular && it.third })

        monitor.stop()
    }

    @Test
    @Suppress("DEPRECATION")
    fun `strict mode locks to matching transport and fails closed without falling back to default wifi`() {
        val context = RuntimeEnvironment.getApplication()
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val shadowCm = Shadows.shadowOf(cm)

        val cellular = ShadowNetwork.newInstance(201)
        val wifi = ShadowNetwork.newInstance(202)
        val cellCaps = buildPhysicalCapabilities(NetworkCapabilities.TRANSPORT_CELLULAR)
        val cellProps = buildDefaultRouteLinkProperties("rmnet_data0", "10.20.0.2", "10.20.0.1")
        val wifiCaps = buildPhysicalCapabilities(NetworkCapabilities.TRANSPORT_WIFI)
        val wifiProps = buildDefaultRouteLinkProperties("wlan0", "192.168.2.50", "192.168.2.1")

        shadowCm.addNetwork(cellular, connectedInfo(ConnectivityManager.TYPE_MOBILE))
        shadowCm.setNetworkCapabilities(cellular, cellCaps)
        shadowCm.setLinkProperties(cellular, cellProps)
        shadowCm.addNetwork(wifi, connectedInfo(ConnectivityManager.TYPE_WIFI))
        shadowCm.setNetworkCapabilities(wifi, wifiCaps)
        shadowCm.setLinkProperties(wifi, wifiProps)
        shadowCm.setActiveNetworkInfo(connectedInfo(ConnectivityManager.TYPE_WIFI))

        val monitor = PhysicalNetworkMonitor(context, "StrictMonitorTest") { _, _, _, _ -> }
        monitor.setRequiredMode("cellular")
        monitor.start()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertEquals(cellular, monitor.currentNetwork)
        assertEquals("rmnet_data0", monitor.currentInterfaceName)
        assertTrue(monitor.currentNetworkMetered)

        // Remove cellular from ConnectivityManager: strict mode must fail closed instead of falling back to Wi-Fi.
        shadowCm.removeNetwork(cellular)
        shadowCm.networkCallbacks.toList().forEach { it.onLost(cellular) }
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertEquals(null, monitor.currentNetwork)
        assertEquals(null, monitor.currentInterfaceName)
        assertTrue(monitor.snapshotBindCandidates().third.isEmpty())

        // OutboundNetworkCatalog still reports active Wi-Fi interface cleanly.
        val wifiOption = OutboundNetworkCatalog.detect(context).first { it.id == "wifi" }
        assertTrue(wifiOption.active)
        assertTrue("wlan0" in wifiOption.interfaceNames)

        monitor.stop()
    }

    @Test
    @Suppress("DEPRECATION")
    fun `dns only link properties change advances physical snapshot generation`() {
        val context = RuntimeEnvironment.getApplication()
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val shadowCm = Shadows.shadowOf(cm)
        val wifi = ShadowNetwork.newInstance(401)
        val wifiCaps = buildPhysicalCapabilities(NetworkCapabilities.TRANSPORT_WIFI)
        val initialProps = buildDefaultRouteLinkProperties("wlan0", "192.168.4.20", "192.168.4.1").apply {
            ReflectionHelpers.setField(this, "mDnses", arrayListOf(InetAddress.getByName("192.168.4.1")))
        }

        shadowCm.addNetwork(wifi, connectedInfo(ConnectivityManager.TYPE_WIFI))
        shadowCm.setNetworkCapabilities(wifi, wifiCaps)
        shadowCm.setLinkProperties(wifi, initialProps)
        shadowCm.setActiveNetworkInfo(connectedInfo(ConnectivityManager.TYPE_WIFI))

        val changes = mutableListOf<Triple<Network?, Network?, Boolean>>()
        val monitor = PhysicalNetworkMonitor(context, "DnsGenerationTest") { previous, current, metered, _ ->
            changes += Triple(previous, current, metered)
        }
        monitor.start()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val before = monitor.snapshotState()
        assertEquals(wifi, before?.network)
        assertEquals(listOf("192.168.4.1"), before?.dnsServers)
        val eventCountBeforeDnsChange = changes.size

        val updatedProps = buildDefaultRouteLinkProperties("wlan0", "192.168.4.20", "192.168.4.1").apply {
            ReflectionHelpers.setField(this, "mDnses", arrayListOf(InetAddress.getByName("1.1.1.1"), InetAddress.getByName("8.8.8.8")))
        }
        shadowCm.setLinkProperties(wifi, updatedProps)
        shadowCm.networkCallbacks.toList().forEach { callback ->
            callback.onLinkPropertiesChanged(wifi, updatedProps)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val after = monitor.snapshotState()
        assertEquals(wifi, after?.network)
        assertEquals(listOf("1.1.1.1", "8.8.8.8"), after?.dnsServers)
        assertTrue(after!!.generation > before!!.generation)
        assertTrue("DNS-only change must notify consumers", changes.size > eventCountBeforeDnsChange)

        monitor.stop()
    }
}
