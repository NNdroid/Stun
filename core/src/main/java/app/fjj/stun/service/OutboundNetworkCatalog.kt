package app.fjj.stun.service

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.LinkAddress
import android.net.NetworkCapabilities
import android.os.Build
import android.telephony.TelephonyManager
import app.fjj.stun.repo.Profile
import org.json.JSONArray
import org.json.JSONObject
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

/**
 * Describes a selectable outbound transport option for a profile and whether the current
 * device supports it and has an active non-VPN interface matching it.
 */
data class OutboundNetworkOption(
    val id: String,
    val supported: Boolean,
    val active: Boolean,
    val metered: Boolean,
    val interfaceNames: List<String>,
    val ipv4Addresses: List<String> = emptyList(),
    val ipv6Addresses: List<String> = emptyList(),
) {
    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("id", id)
        put("supported", supported)
        put("active", active)
        put("metered", metered)
        put("interfaceNames", JSONArray(interfaceNames))
        put("ipv4Addresses", JSONArray(ipv4Addresses))
        put("ipv6Addresses", JSONArray(ipv6Addresses))
    }

    companion object {
        /**
         * Compresses a long IPv6 address for inline display: keeps the first and last
         * hextets so the network prefix and interface tail stay recognizable. Addresses
         * that already fit are returned verbatim.
         */
        fun compressIpv6ForLabel(address: String, maxLength: Int = 28): String {
            val trimmed = address.trim()
            if (trimmed.length <= maxLength) return trimmed
            val parts = trimmed.split(':')
            if (parts.size < 4) return trimmed
            val head = parts.take(2).joinToString(":")
            val tail = parts.takeLast(2).joinToString(":")
            return "$head:…:$tail"
        }
    }
}

/**
 * Compresses an IPv6 address per RFC 5952 (longest zero run -> "::", lowercase hextets).
 * `InetAddress.hostAddress` returns the fully expanded form on Android, which is both
 * verbose and non-canonical for de-duplication, so normalize before storing/displaying.
 */
internal fun compressIpv6(host: String): String {
    val raw = host.trim().lowercase()
    if (raw !in setOf("::", "") && raw.count { it == ':' } < 2) return raw
    // Expand to 8 hextets first (handle "::" runs), then remove the longest zero run.
    val head: List<String>
    val tail: List<String>
    if ("::" in raw) {
        val parts = raw.split("::", limit = 2)
        head = parts[0].split(":").filter { it.isNotEmpty() }
        tail = if (parts.size > 1) parts[1].split(":").filter { it.isNotEmpty() } else emptyList()
    } else {
        head = raw.split(":").filter { it.isNotEmpty() }
        tail = emptyList()
    }
    val missing = 8 - head.size - tail.size
    if (missing < 0) return raw
    fun stripLeadingZeros(hextet: String): String = hextet.trimStart('0').ifEmpty { "0" }
    val full = head.map(::stripLeadingZeros) + List(missing) { "0" } + tail.map(::stripLeadingZeros)
    // Find the longest run of "0" hextets (tie -> first, per RFC 5952).
    var bestStart = -1
    var bestLen = 0
    var i = 0
    while (i < full.size) {
        if (full[i] == "0") {
            var j = i
            while (j < full.size && full[j] == "0") j++
            if (j - i > bestLen) { bestLen = j - i; bestStart = i }
            i = j
        } else i++
    }
    if (bestLen < 2) return full.joinToString(":")
    val left = full.take(bestStart).joinToString(":")
    val right = full.drop(bestStart + bestLen).joinToString(":")
    return when {
        left.isEmpty() && right.isEmpty() -> "::"
        left.isEmpty() -> "::$right"
        right.isEmpty() -> "$left::"
        else -> "$left::$right"
    }
}

/**
 * Pure helper: splits link addresses into stable, de-duplicated IPv4/IPv6 host strings.
 * Link-local and loopback addresses are dropped — they cannot serve as an outbound address
 * and would only clutter the selector. IPv6 hosts are compressed canonically so that
 * `"2001:db8::1"` and its expanded form de-duplicate to one entry.
 */
internal fun classifyLinkAddresses(addresses: List<LinkAddress>): Pair<List<String>, List<String>> {
    val v4 = LinkedHashSet<String>()
    val v6 = LinkedHashSet<String>()
    for (link in addresses) {
        val inet: InetAddress = link.address ?: continue
        if (inet.isLoopbackAddress || inet.isLinkLocalAddress) continue
        val host = inet.hostAddress?.trim().orEmpty()
        if (host.isEmpty()) continue
        when (inet) {
            is Inet4Address -> v4 += host
            is Inet6Address -> v6 += compressIpv6(host)
        }
    }
    return v4.toList() to v6.toList()
}

/**
 * Auto-detects hardware support and live physical non-VPN interfaces for per-profile
 * strict outbound network selection across Android UI, WebUI, and MCP.
 */
object OutboundNetworkCatalog {

    @Suppress("DEPRECATION")
    fun detect(context: Context): List<OutboundNetworkOption> {
        val pm = context.packageManager
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager

        val cellularIfaces = LinkedHashSet<String>()
        val wifiIfaces = LinkedHashSet<String>()
        val ethernetIfaces = LinkedHashSet<String>()
        val usbIfaces = LinkedHashSet<String>()
        val allPhysicalIfaces = LinkedHashSet<String>()

        // IP addresses per transport, de-duplicated across all matching networks.
        val cellularV4 = LinkedHashSet<String>()
        val cellularV6 = LinkedHashSet<String>()
        val wifiV4 = LinkedHashSet<String>()
        val wifiV6 = LinkedHashSet<String>()
        val ethernetV4 = LinkedHashSet<String>()
        val ethernetV6 = LinkedHashSet<String>()
        val usbV4 = LinkedHashSet<String>()
        val usbV6 = LinkedHashSet<String>()
        val allV4 = LinkedHashSet<String>()
        val allV6 = LinkedHashSet<String>()

        if (cm != null) {
            val networks = cm.allNetworks
            for (network in networks) {
                val caps = cm.getNetworkCapabilities(network) ?: continue
                if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) continue
                if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)) continue
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue

                val linkProperties = cm.getLinkProperties(network)
                val iface = linkProperties?.interfaceName?.trim().orEmpty()
                val (v4, v6) = classifyLinkAddresses(linkProperties?.linkAddresses.orEmpty())

                val transports = mutableListOf<String>()
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                    transports += Profile.OUTBOUND_NETWORK_CELLULAR
                    if (iface.isNotEmpty()) cellularIfaces += iface else cellularIfaces += "cellular"
                }
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                    transports += Profile.OUTBOUND_NETWORK_WIFI
                    if (iface.isNotEmpty()) wifiIfaces += iface else wifiIfaces += "wifi"
                }
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) {
                    transports += Profile.OUTBOUND_NETWORK_ETHERNET
                    if (iface.isNotEmpty()) ethernetIfaces += iface else ethernetIfaces += "ethernet"
                    if (PhysicalNetworkSelector.isUsbInterfaceName(iface)) {
                        usbIfaces += iface
                    }
                }
                val isUsb = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_USB)
                if (isUsb) {
                    transports += Profile.OUTBOUND_NETWORK_USB
                    if (iface.isNotEmpty()) usbIfaces += iface else usbIfaces += "usb"
                }

                if (iface.isNotEmpty()) {
                    allPhysicalIfaces += iface
                }
                // Auto aggregates every physical network's addresses.
                allV4 += v4
                allV6 += v6
                if (Profile.OUTBOUND_NETWORK_CELLULAR in transports) { cellularV4 += v4; cellularV6 += v6 }
                if (Profile.OUTBOUND_NETWORK_WIFI in transports) { wifiV4 += v4; wifiV6 += v6 }
                if (Profile.OUTBOUND_NETWORK_ETHERNET in transports) { ethernetV4 += v4; ethernetV6 += v6 }
                if (Profile.OUTBOUND_NETWORK_USB in transports || iface.isNotEmpty() &&
                    PhysicalNetworkSelector.isUsbInterfaceName(iface)
                ) { usbV4 += v4; usbV6 += v6 }
            }
        }

        val hasCellularFeature = pm?.hasSystemFeature(PackageManager.FEATURE_TELEPHONY) == true ||
            (tm != null && tm.phoneType != TelephonyManager.PHONE_TYPE_NONE)
        val hasWifiFeature = pm?.hasSystemFeature(PackageManager.FEATURE_WIFI) == true
        val hasEthernetFeature = pm?.hasSystemFeature(PackageManager.FEATURE_ETHERNET) == true
        val hasUsbNetworkFeature = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && (
            pm?.hasSystemFeature(PackageManager.FEATURE_USB_HOST) == true ||
                pm?.hasSystemFeature(PackageManager.FEATURE_USB_ACCESSORY) == true
            )

        return listOf(
            OutboundNetworkOption(
                id = Profile.OUTBOUND_NETWORK_AUTO,
                supported = true,
                active = allPhysicalIfaces.isNotEmpty(),
                metered = false,
                interfaceNames = allPhysicalIfaces.toList(),
                ipv4Addresses = allV4.toList(),
                ipv6Addresses = allV6.toList(),
            ),
            OutboundNetworkOption(
                id = Profile.OUTBOUND_NETWORK_CELLULAR,
                supported = hasCellularFeature || cellularIfaces.isNotEmpty(),
                active = cellularIfaces.isNotEmpty(),
                metered = true,
                interfaceNames = cellularIfaces.toList(),
                ipv4Addresses = cellularV4.toList(),
                ipv6Addresses = cellularV6.toList(),
            ),
            OutboundNetworkOption(
                id = Profile.OUTBOUND_NETWORK_WIFI,
                supported = hasWifiFeature || wifiIfaces.isNotEmpty(),
                active = wifiIfaces.isNotEmpty(),
                metered = false,
                interfaceNames = wifiIfaces.toList(),
                ipv4Addresses = wifiV4.toList(),
                ipv6Addresses = wifiV6.toList(),
            ),
            OutboundNetworkOption(
                id = Profile.OUTBOUND_NETWORK_ETHERNET,
                supported = hasEthernetFeature || ethernetIfaces.isNotEmpty(),
                active = ethernetIfaces.isNotEmpty(),
                metered = false,
                interfaceNames = ethernetIfaces.toList(),
                ipv4Addresses = ethernetV4.toList(),
                ipv6Addresses = ethernetV6.toList(),
            ),
            OutboundNetworkOption(
                id = Profile.OUTBOUND_NETWORK_USB,
                supported = hasUsbNetworkFeature || usbIfaces.isNotEmpty(),
                active = usbIfaces.isNotEmpty(),
                metered = false,
                interfaceNames = usbIfaces.toList(),
                ipv4Addresses = usbV4.toList(),
                ipv6Addresses = usbV6.toList(),
            ),
        )
    }

    fun toJsonObject(context: Context): JSONObject = JSONObject().apply {
        val detected = detect(context)
        put("strictLockingSupported", true)
        put("options", JSONArray().apply {
            detected.forEach { put(it.toJsonObject()) }
        })
    }
}
