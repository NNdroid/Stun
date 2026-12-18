package app.fjj.stun.service

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.telephony.TelephonyManager
import app.fjj.stun.repo.Profile
import org.json.JSONArray
import org.json.JSONObject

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
) {
    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("id", id)
        put("supported", supported)
        put("active", active)
        put("metered", metered)
        put("interfaceNames", JSONArray(interfaceNames))
    }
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

        if (cm != null) {
            val networks = cm.allNetworks
            for (network in networks) {
                val caps = cm.getNetworkCapabilities(network) ?: continue
                if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) continue
                if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)) continue
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue

                val iface = cm.getLinkProperties(network)?.interfaceName?.trim().orEmpty()
                if (iface.isNotEmpty()) {
                    allPhysicalIfaces += iface
                }
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                    if (iface.isNotEmpty()) cellularIfaces += iface else cellularIfaces += "cellular"
                }
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                    if (iface.isNotEmpty()) wifiIfaces += iface else wifiIfaces += "wifi"
                }
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) {
                    if (iface.isNotEmpty()) ethernetIfaces += iface else ethernetIfaces += "ethernet"
                    if (PhysicalNetworkSelector.isUsbInterfaceName(iface)) {
                        usbIfaces += iface
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_USB)
                ) {
                    if (iface.isNotEmpty()) usbIfaces += iface else usbIfaces += "usb"
                }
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
            ),
            OutboundNetworkOption(
                id = Profile.OUTBOUND_NETWORK_CELLULAR,
                supported = hasCellularFeature || cellularIfaces.isNotEmpty(),
                active = cellularIfaces.isNotEmpty(),
                metered = true,
                interfaceNames = cellularIfaces.toList(),
            ),
            OutboundNetworkOption(
                id = Profile.OUTBOUND_NETWORK_WIFI,
                supported = hasWifiFeature || wifiIfaces.isNotEmpty(),
                active = wifiIfaces.isNotEmpty(),
                metered = false,
                interfaceNames = wifiIfaces.toList(),
            ),
            OutboundNetworkOption(
                id = Profile.OUTBOUND_NETWORK_ETHERNET,
                supported = hasEthernetFeature || ethernetIfaces.isNotEmpty(),
                active = ethernetIfaces.isNotEmpty(),
                metered = false,
                interfaceNames = ethernetIfaces.toList(),
            ),
            OutboundNetworkOption(
                id = Profile.OUTBOUND_NETWORK_USB,
                supported = hasUsbNetworkFeature || usbIfaces.isNotEmpty(),
                active = usbIfaces.isNotEmpty(),
                metered = false,
                interfaceNames = usbIfaces.toList(),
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
