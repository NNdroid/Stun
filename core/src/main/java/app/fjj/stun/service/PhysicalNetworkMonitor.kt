package app.fjj.stun.service

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.Handler
import android.os.Looper
import app.fjj.stun.repo.Profile
import app.fjj.stun.repo.StunLogger
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Tracks usable non-VPN physical networks (Ethernet / Wi-Fi / Cellular) for both
 * VPN outer-socket binding and TProxy fast-reconnect when the default physical
 * network changes, while strictly excluding any VPN / TUN self interfaces.
 *
 * Metered policy: Cellular is treated as metered; all other physical networks are
 * treated as unmetered.
 */
internal class PhysicalNetworkMonitor(
    private val context: Context,
    private val logTag: String,
    private val onNetworkChanged: (previous: Network?, current: Network?, isMetered: Boolean, candidates: List<Network>) -> Unit,
) {
    private var connectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var defaultNetworkCallback: ConnectivityManager.NetworkCallback? = null
    private var bestMatchingCallback: ConnectivityManager.NetworkCallback? = null
    private var lockedRequestCallback: ConnectivityManager.NetworkCallback? = null
    private val lock = ReentrantLock()
    private val networkAvailable = lock.newCondition()
    private val trackedNetworks = ConcurrentHashMap.newKeySet<Network>()
    private val vpnNetworks = ConcurrentHashMap.newKeySet<Network>()
    private val excludedVpnInterfaces = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    private var preferredDefaultNetwork: Network? = null

    @Volatile
    var requiredMode: String = Profile.OUTBOUND_NETWORK_AUTO
        private set

    // Monotonic generation for the selected physical-network snapshot.
    private var networkGeneration: Long = 0L

    @Volatile
    var currentNetwork: Network? = null
        private set

    fun snapshotState(): PhysicalNetworkState? = lock.withLock {
        val network = currentNetwork ?: return@withLock null
        val iface = currentInterfaceName.orEmpty()
        PhysicalNetworkState(network, iface, networkGeneration, true, currentDnsServers)
    }

    fun isGenerationCurrent(generation: Long): Boolean = lock.withLock {
        networkGeneration == generation && currentNetwork != null
    }

    @Volatile
    var currentInterfaceName: String? = null
        private set

    @Volatile
    var currentNetworkMetered: Boolean = false
        private set

    private var currentDnsServers: List<String> = emptyList()

    fun setRequiredMode(mode: String) {
        val normalized = Profile.normalizeOutboundNetworkMode(mode)
        var changed = false
        lock.withLock {
            if (requiredMode != normalized) {
                requiredMode = normalized
                changed = true
            }
            if (networkCallback != null && (changed || (normalized != Profile.OUTBOUND_NETWORK_AUTO && lockedRequestCallback == null))) {
                ensureManager()?.let { registerLockedRequestLocked(it, normalized) }
            }
        }
        if (changed) {
            StunLogger.i(logTag, "Outbound network mode updated: mode=$normalized")
            refresh("mode:$normalized")
        }
    }

    fun start() {
        val manager = ensureManager()
        if (manager == null) {
            StunLogger.e(logTag, "ConnectivityManager unavailable; physical network tracking disabled")
            return
        }
        if (networkCallback != null) return

        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                super.onAvailable(network)
                val caps = manager.getNetworkCapabilities(network)
                if (caps != null && !isPhysicalInternetNetwork(network, caps, manager.getLinkProperties(network))) {
                    recordExcludedVpnLocked(network, caps, manager.getLinkProperties(network))
                    return
                }
                StunLogger.i(logTag, "Non-VPN network available: $network")
                trackedNetworks.add(network)
                refresh("available:$network")
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                super.onCapabilitiesChanged(network, networkCapabilities)
                val props = manager.getLinkProperties(network)
                if (isPhysicalInternetNetwork(network, networkCapabilities, props)) {
                    vpnNetworks.remove(network)
                    trackedNetworks.add(network)
                } else {
                    recordExcludedVpnLocked(network, networkCapabilities, props)
                    trackedNetworks.remove(network)
                    if (preferredDefaultNetwork == network) preferredDefaultNetwork = null
                }
                refresh("capabilities:$network")
            }

            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                super.onLinkPropertiesChanged(network, linkProperties)
                refresh("link-properties:$network")
            }

            override fun onLost(network: Network) {
                super.onLost(network)
                trackedNetworks.remove(network)
                vpnNetworks.remove(network)
                if (preferredDefaultNetwork == network) preferredDefaultNetwork = null
                StunLogger.w(logTag, "Non-VPN network lost: $network")
                refresh("lost:$network")
            }
        }

        val defaultCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                super.onAvailable(network)
                handleDefaultCandidateEvent(manager, network, "default-available:$network")
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                super.onCapabilitiesChanged(network, networkCapabilities)
                val props = manager.getLinkProperties(network)
                if (isPhysicalInternetNetwork(network, networkCapabilities, props)) {
                    vpnNetworks.remove(network)
                    preferredDefaultNetwork = network
                    trackedNetworks.add(network)
                } else {
                    recordExcludedVpnLocked(network, networkCapabilities, props)
                    if (preferredDefaultNetwork == network) preferredDefaultNetwork = null
                }
                refresh("default-capabilities:$network")
            }

            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                super.onLinkPropertiesChanged(network, linkProperties)
                if (network in vpnNetworks) {
                    linkProperties.interfaceName?.takeIf { it.isNotBlank() }?.let { excludedVpnInterfaces.add(it) }
                }
                refresh("default-link-properties:$network")
            }

            override fun onLost(network: Network) {
                super.onLost(network)
                vpnNetworks.remove(network)
                if (preferredDefaultNetwork == network) {
                    preferredDefaultNetwork = null
                }
                refresh("default-lost:$network")
            }
        }

        networkCallback = callback
        defaultNetworkCallback = defaultCallback
        try {
            // Seed the initial physical default before VPN establishment switches manager.activeNetwork to tun.
            manager.activeNetwork?.let { initialActive ->
                val activeCaps = manager.getNetworkCapabilities(initialActive)
                val activeProps = manager.getLinkProperties(initialActive)
                if (activeCaps != null && isPhysicalInternetNetwork(initialActive, activeCaps, activeProps)) {
                    preferredDefaultNetwork = initialActive
                    trackedNetworks.add(initialActive)
                }
            }
            // Track all eligible physical networks as fallback candidates.
            manager.registerNetworkCallback(request, callback)
            // Track system default changes while explicitly excluding VPN interfaces.
            manager.registerDefaultNetworkCallback(defaultCallback)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                registerBestMatchingPhysicalCallback(manager, request)
            }
            val activeMode = lock.withLock { requiredMode }
            if (activeMode != Profile.OUTBOUND_NETWORK_AUTO) {
                lock.withLock {
                    registerLockedRequestLocked(manager, activeMode)
                }
            }
            refresh("initial-scan")
        } catch (error: Exception) {
            unregisterAllCallbacks(manager)
            lock.withLock {
                trackedNetworks.clear()
                vpnNetworks.clear()
                excludedVpnInterfaces.clear()
                preferredDefaultNetwork = null
                currentNetwork = null
                currentNetworkMetered = false
                networkAvailable.signalAll()
            }
            StunLogger.e(logTag, "Failed to register physical network callback", error)
        }
    }

    private fun registerBestMatchingPhysicalCallback(
        manager: ConnectivityManager,
        request: NetworkRequest,
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val bestCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                super.onAvailable(network)
                handleDefaultCandidateEvent(manager, network, "best-default-available:$network")
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                super.onCapabilitiesChanged(network, networkCapabilities)
                val props = manager.getLinkProperties(network)
                if (isPhysicalInternetNetwork(network, networkCapabilities, props)) {
                    vpnNetworks.remove(network)
                    preferredDefaultNetwork = network
                    trackedNetworks.add(network)
                } else {
                    recordExcludedVpnLocked(network, networkCapabilities, props)
                    if (preferredDefaultNetwork == network) preferredDefaultNetwork = null
                }
                refresh("best-default-capabilities:$network")
            }

            override fun onLost(network: Network) {
                super.onLost(network)
                if (preferredDefaultNetwork == network) {
                    preferredDefaultNetwork = null
                }
                trackedNetworks.remove(network)
                refresh("best-default-lost:$network")
            }
        }
        try {
            manager.registerBestMatchingNetworkCallback(
                request,
                bestCallback,
                Handler(Looper.getMainLooper()),
            )
            bestMatchingCallback = bestCallback
        } catch (error: Throwable) {
            bestMatchingCallback = null
            StunLogger.w(logTag, "registerBestMatchingNetworkCallback unavailable: ${error.message}")
        }
    }

    private fun handleDefaultCandidateEvent(
        manager: ConnectivityManager,
        network: Network,
        reason: String,
    ) {
        val caps = manager.getNetworkCapabilities(network)
        val props = manager.getLinkProperties(network)
        if (caps != null && isPhysicalInternetNetwork(network, caps, props)) {
            vpnNetworks.remove(network)
            preferredDefaultNetwork = network
            trackedNetworks.add(network)
            StunLogger.i(logTag, "System default non-VPN network updated: $network")
        } else {
            recordExcludedVpnLocked(network, caps, props)
            if (preferredDefaultNetwork == network) {
                preferredDefaultNetwork = null
            }
        }
        refresh(reason)
    }

    private fun recordExcludedVpnLocked(
        network: Network,
        capabilities: NetworkCapabilities?,
        properties: LinkProperties?,
    ) {
        if (capabilities == null ||
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ||
            !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
        ) {
            vpnNetworks.add(network)
            properties?.interfaceName?.takeIf { it.isNotBlank() }?.let { excludedVpnInterfaces.add(it) }
        }
    }

    private fun registerLockedRequestLocked(
        manager: ConnectivityManager,
        mode: String,
    ) {
        lockedRequestCallback?.let { prev ->
            try {
                manager.unregisterNetworkCallback(prev)
            } catch (_: Exception) {}
            lockedRequestCallback = null
        }

        val transport = when (mode) {
            Profile.OUTBOUND_NETWORK_CELLULAR -> NetworkCapabilities.TRANSPORT_CELLULAR
            Profile.OUTBOUND_NETWORK_WIFI -> NetworkCapabilities.TRANSPORT_WIFI
            Profile.OUTBOUND_NETWORK_ETHERNET -> NetworkCapabilities.TRANSPORT_ETHERNET
            Profile.OUTBOUND_NETWORK_USB ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) NetworkCapabilities.TRANSPORT_USB else -1
            else -> -1
        }
        if (transport < 0) return

        val lockedRequest = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .addTransportType(transport)
            .build()

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                super.onAvailable(network)
                val caps = manager.getNetworkCapabilities(network)
                val props = manager.getLinkProperties(network)
                if (caps != null && isPhysicalInternetNetwork(network, caps, props)) {
                    vpnNetworks.remove(network)
                    trackedNetworks.add(network)
                    refresh("locked-available:$mode:$network")
                }
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                super.onCapabilitiesChanged(network, networkCapabilities)
                val props = manager.getLinkProperties(network)
                if (isPhysicalInternetNetwork(network, networkCapabilities, props)) {
                    vpnNetworks.remove(network)
                    trackedNetworks.add(network)
                } else {
                    recordExcludedVpnLocked(network, networkCapabilities, props)
                    trackedNetworks.remove(network)
                }
                refresh("locked-capabilities:$mode:$network")
            }

            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                super.onLinkPropertiesChanged(network, linkProperties)
                refresh("locked-link-properties:$mode:$network")
            }

            override fun onLost(network: Network) {
                super.onLost(network)
                trackedNetworks.remove(network)
                refresh("locked-lost:$mode:$network")
            }
        }
        try {
            // Active requestNetwork keeps the locked transport (e.g. cellular while Wi-Fi is up)
            // brought up by Android instead of being torn down as a secondary network.
            manager.requestNetwork(lockedRequest, callback)
            lockedRequestCallback = callback
            StunLogger.i(logTag, "Requested active physical transport for strict lock: mode=$mode")
        } catch (error: Exception) {
            lockedRequestCallback = null
            StunLogger.w(logTag, "requestNetwork failed for mode=$mode: ${error.message}")
        }
    }

    fun stop() {
        ensureManager()?.let { unregisterAllCallbacks(it) }
        lock.withLock {
            trackedNetworks.clear()
            vpnNetworks.clear()
            excludedVpnInterfaces.clear()
            preferredDefaultNetwork = null
            currentNetwork = null
            currentInterfaceName = null
            currentNetworkMetered = false
            currentDnsServers = emptyList()
            networkGeneration++
            networkAvailable.signalAll()
        }
    }

    private fun unregisterAllCallbacks(manager: ConnectivityManager) {
        listOfNotNull(networkCallback, defaultNetworkCallback, bestMatchingCallback, lockedRequestCallback).forEach { cb ->
            try {
                manager.unregisterNetworkCallback(cb)
            } catch (error: Exception) {
                StunLogger.w(logTag, "Failed to unregister physical network callback: ${error.message}")
            }
        }
        networkCallback = null
        defaultNetworkCallback = null
        bestMatchingCallback = null
        lockedRequestCallback = null
    }

    fun signalWaiters() {
        lock.withLock {
            networkAvailable.signalAll()
        }
    }

    fun waitForNetwork(timeoutMs: Long, shouldAbort: () -> Boolean): Boolean {
        var remainingNs = TimeUnit.MILLISECONDS.toNanos(timeoutMs)
        lock.withLock {
            while (currentNetwork == null && !shouldAbort() && remainingNs > 0L) {
                remainingNs = networkAvailable.awaitNanos(remainingNs)
            }
            return currentNetwork != null && !shouldAbort()
        }
    }

    fun snapshotBindCandidates(): Triple<Network?, Network?, List<Network>> {
        val snapshot = snapshotBindState()
        return Triple(snapshot.previous, snapshot.selected, snapshot.candidates)
    }

    fun snapshotBindState(): PhysicalNetworkBindSnapshot {
        val manager = ensureManager()
            ?: return PhysicalNetworkBindSnapshot(null, null, emptyList(), -1L)
        return lock.withLock {
            val mode = requiredMode
            val candidates = scanPhysicalCandidatesLocked(manager)
            val previous = currentNetwork
            val best = PhysicalNetworkSelector.select(candidates, previous, mode)
            val ordered = PhysicalNetworkSelector.orderedForBind(candidates, best, mode)
            val bestCandidate = candidates.firstOrNull { it.network == best }
            if (best != previous) {
                currentNetwork = best
                currentInterfaceName = bestCandidate?.interfaceName
                currentNetworkMetered = PhysicalNetworkSelector.isMetered(bestCandidate)
                currentDnsServers = dnsServersForLocked(manager, best)
                networkGeneration++
            }
            PhysicalNetworkBindSnapshot(previous, best, ordered, networkGeneration)
        }
    }

    fun hasLiveCandidates(): Boolean {
        val manager = ensureManager() ?: return false
        return lock.withLock {
            val candidates = scanPhysicalCandidatesLocked(manager)
            PhysicalNetworkSelector.filterForMode(candidates, requiredMode).isNotEmpty()
        }
    }

    fun markBindSuccess(candidate: Network): Boolean {
        val manager = ensureManager()
        return lock.withLock {
            if (currentNetwork == candidate) return@withLock false
            currentNetwork = candidate
            currentInterfaceName = manager?.getLinkProperties(candidate)?.interfaceName
            currentNetworkMetered = isNetworkMeteredLocked(manager, candidate)
            currentDnsServers = dnsServersForLocked(manager, candidate)
            networkGeneration++
            networkAvailable.signalAll()
            true
        }
    }

    /** Commit a successful fd bind only if the observed network snapshot is current. */
    fun markBindSuccess(candidate: Network, expectedGeneration: Long?): Boolean {
        val manager = ensureManager()
        return lock.withLock {
            if (expectedGeneration != null && networkGeneration != expectedGeneration) {
                StunLogger.w(
                    logTag,
                    "Discarding stale socket-bind result: candidate=$candidate expected_generation=$expectedGeneration current_generation=$networkGeneration current_network=" + (currentNetwork?.toString() ?: "none"),
                )
                return@withLock false
            }
            if (currentNetwork != candidate) {
                currentNetwork = candidate
                currentInterfaceName = manager?.getLinkProperties(candidate)?.interfaceName
                currentNetworkMetered = isNetworkMeteredLocked(manager, candidate)
                currentDnsServers = dnsServersForLocked(manager, candidate)
                networkGeneration++
                networkAvailable.signalAll()
            }
            true
        }
    }

    fun invalidateNetwork(candidate: Network) {
        lock.withLock {
            trackedNetworks.remove(candidate)
            if (preferredDefaultNetwork == candidate) {
                preferredDefaultNetwork = null
            }
            if (currentNetwork == candidate) {
                currentNetwork = null
                currentInterfaceName = null
                currentNetworkMetered = false
                currentDnsServers = emptyList()
                networkGeneration++
            }
        }
    }

    private fun ensureManager(): ConnectivityManager? =
        connectivityManager
            ?: (context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager)
                ?.also { connectivityManager = it }

    private fun refresh(reason: String) {
        val manager = ensureManager() ?: return
        val change = lock.withLock {
            val mode = requiredMode
            val candidates = scanPhysicalCandidatesLocked(manager)
            val previous = currentNetwork
            val previousIface = currentInterfaceName
            val previousMetered = currentNetworkMetered
            val selected = PhysicalNetworkSelector.select(candidates, previous, mode)
            val selectedCandidate = candidates.firstOrNull { it.network == selected }
            val newIface = selectedCandidate?.interfaceName
            val newMetered = PhysicalNetworkSelector.isMetered(selectedCandidate)
            val newDnsServers = dnsServersForLocked(manager, selected)
            if (selected != null) {
                networkAvailable.signalAll()
            }
            if (previous == selected && previousIface == newIface &&
                previousMetered == newMetered && currentDnsServers == newDnsServers
            ) {
                return@withLock null
            }
            currentNetwork = selected
            currentInterfaceName = newIface
            currentNetworkMetered = newMetered
            currentDnsServers = newDnsServers
            networkGeneration++
            ChangeSnapshot(
                previous,
                selected,
                newMetered,
                PhysicalNetworkSelector.filterForMode(candidates, mode).map { it.network },
                networkGeneration,
            )
        } ?: return

        StunLogger.i(
            logTag,
            "Physical network selected (mode=$requiredMode): previous=${change.previous ?: "none"} current=${change.current ?: "none"} iface=${currentInterfaceName ?: "none"} network_generation=${change.generation} metered=${change.isMetered} reason=$reason candidates=${change.candidates.joinToString()}"
        )
        onNetworkChanged(change.previous, change.current, change.isMetered, change.candidates)
    }

    private data class ChangeSnapshot(
        val previous: Network?,
        val current: Network?,
        val isMetered: Boolean,
        val candidates: List<Network>,
        val generation: Long,
    )

    private fun isPhysicalInternetNetwork(
        network: Network,
        capabilities: NetworkCapabilities,
        properties: LinkProperties?,
    ): Boolean {
        if (network in vpnNetworks) return false
        if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false
        if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)) return false
        if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return false
        val iface = properties?.interfaceName
        if (!iface.isNullOrBlank() && iface in excludedVpnInterfaces) return false
        return true
    }

    private fun resolveTransport(capabilities: NetworkCapabilities): PhysicalTransport =
        when {
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> PhysicalTransport.ETHERNET
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_USB) -> PhysicalTransport.USB
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> PhysicalTransport.WIFI
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> PhysicalTransport.CELLULAR
            else -> PhysicalTransport.OTHER
        }

    private fun dnsServersForLocked(manager: ConnectivityManager?, network: Network?): List<String> {
        if (network == null) return emptyList()
        return runCatching {
            manager?.getLinkProperties(network)?.dnsServers?.mapNotNull { it.hostAddress }.orEmpty()
        }.getOrDefault(emptyList())
    }

    private fun isNetworkMeteredLocked(manager: ConnectivityManager?, network: Network): Boolean {
        val caps = manager?.getNetworkCapabilities(network) ?: return false
        return resolveTransport(caps).isMetered
    }

    private fun toPhysicalCandidate(
        manager: ConnectivityManager,
        network: Network,
        systemDefaultPhysicalNetwork: Network?,
    ): PhysicalNetworkCandidate<Network>? {
        val capabilities = manager.getNetworkCapabilities(network) ?: return null
        val properties = manager.getLinkProperties(network) ?: return null
        if (!isPhysicalInternetNetwork(network, capabilities, properties)) {
            recordExcludedVpnLocked(network, capabilities, properties)
            return null
        }
        if (!properties.routes.any { it.isDefaultRoute }) return null

        val hasRoutableAddress = properties.linkAddresses.any {
            !it.address.isLinkLocalAddress && !it.address.isLoopbackAddress
        } || properties.linkAddresses.isNotEmpty()

        return PhysicalNetworkCandidate(
            network = network,
            stableId = network.toString(),
            isValidated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
            isNotSuspended = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED),
            hasLinkAddresses = hasRoutableAddress,
            transport = resolveTransport(capabilities),
            isSystemActive = network == systemDefaultPhysicalNetwork,
            interfaceName = properties.interfaceName,
        )
    }

    @Suppress("DEPRECATION")
    private fun scanPhysicalCandidatesLocked(manager: ConnectivityManager): List<PhysicalNetworkCandidate<Network>> {
        val active = manager.activeNetwork
        if (active != null) {
            val activeCaps = manager.getNetworkCapabilities(active)
            val activeProps = manager.getLinkProperties(active)
            if (activeCaps != null && isPhysicalInternetNetwork(active, activeCaps, activeProps)) {
                vpnNetworks.remove(active)
                trackedNetworks.add(active)
            } else if (activeCaps != null) {
                recordExcludedVpnLocked(active, activeCaps, activeProps)
                if (preferredDefaultNetwork == active) preferredDefaultNetwork = null
            }
        }

        val tracked = LinkedHashSet<Network>(trackedNetworks)
        manager.allNetworks.forEach { network ->
            val capabilities = manager.getNetworkCapabilities(network) ?: return@forEach
            val props = manager.getLinkProperties(network)
            if (isPhysicalInternetNetwork(network, capabilities, props)) {
                trackedNetworks.add(network)
                tracked.add(network)
            } else {
                recordExcludedVpnLocked(network, capabilities, props)
                trackedNetworks.remove(network)
                tracked.remove(network)
            }
        }

        val systemDefaultPhysical = preferredDefaultNetwork
            ?.takeIf { candidate ->
                candidate !in vpnNetworks &&
                    manager.getNetworkCapabilities(candidate)?.let { caps ->
                        isPhysicalInternetNetwork(candidate, caps, manager.getLinkProperties(candidate))
                    } == true
            }
            ?: active?.takeIf { candidate ->
                candidate !in vpnNetworks &&
                    manager.getNetworkCapabilities(candidate)?.let { caps ->
                        isPhysicalInternetNetwork(candidate, caps, manager.getLinkProperties(candidate))
                    } == true
            }

        val candidates = ArrayList<PhysicalNetworkCandidate<Network>>(tracked.size)
        for (network in tracked) {
            val candidate = toPhysicalCandidate(manager, network, systemDefaultPhysical)
            if (candidate != null) {
                candidates += candidate
            } else if (manager.getNetworkCapabilities(network) == null || network in vpnNetworks) {
                trackedNetworks.remove(network)
            }
        }
        return candidates
    }
}
