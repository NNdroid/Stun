package app.fjj.stun.service

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import app.fjj.stun.repo.StunLogger
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Tracks usable non-VPN physical networks (Ethernet / Wi-Fi / Cellular) for both
 * VPN outer-socket binding and TProxy fast-reconnect on underlying network switches.
 */
internal class PhysicalNetworkMonitor(
    private val context: Context,
    private val logTag: String,
    private val onNetworkChanged: (previous: Network?, current: Network?, candidates: List<Network>) -> Unit,
) {
    private var connectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private val lock = ReentrantLock()
    private val networkAvailable = lock.newCondition()
    private val trackedNetworks = ConcurrentHashMap.newKeySet<Network>()

    @Volatile
    var currentNetwork: Network? = null
        private set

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
                StunLogger.i(logTag, "Non-VPN network available: $network")
                trackedNetworks.add(network)
                refresh("available:$network")
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                super.onCapabilitiesChanged(network, networkCapabilities)
                if (isPhysicalInternetNetwork(networkCapabilities)) {
                    trackedNetworks.add(network)
                } else {
                    trackedNetworks.remove(network)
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
                StunLogger.w(logTag, "Non-VPN network lost: $network")
                refresh("lost:$network")
            }
        }

        networkCallback = callback
        try {
            // Excludes this app's VPN network so we only track real physical uplinks.
            manager.registerNetworkCallback(request, callback)
            refresh("initial-scan")
        } catch (error: Exception) {
            networkCallback = null
            lock.withLock {
                trackedNetworks.clear()
                currentNetwork = null
                networkAvailable.signalAll()
            }
            StunLogger.e(logTag, "Failed to register physical network callback", error)
        }
    }

    fun stop() {
        try {
            networkCallback?.let { ensureManager()?.unregisterNetworkCallback(it) }
        } catch (error: Exception) {
            StunLogger.w(logTag, "Failed to unregister physical network callback: ${error.message}")
        }
        networkCallback = null
        lock.withLock {
            trackedNetworks.clear()
            currentNetwork = null
            networkAvailable.signalAll()
        }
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
        val manager = ensureManager() ?: return Triple(null, null, emptyList())
        return lock.withLock {
            val candidates = scanPhysicalCandidatesLocked(manager)
            val previous = currentNetwork
            val best = PhysicalNetworkSelector.select(candidates, previous)
            val ordered = PhysicalNetworkSelector.orderedForBind(candidates, best)
            if (best != null && best != previous) {
                currentNetwork = best
            }
            Triple(previous, best, ordered)
        }
    }

    fun hasLiveCandidates(): Boolean {
        val manager = ensureManager() ?: return false
        return lock.withLock {
            scanPhysicalCandidatesLocked(manager).isNotEmpty()
        }
    }

    fun markBindSuccess(candidate: Network): Boolean =
        lock.withLock {
            if (currentNetwork != candidate) {
                currentNetwork = candidate
                networkAvailable.signalAll()
                true
            } else {
                false
            }
        }

    fun invalidateNetwork(candidate: Network) {
        lock.withLock {
            trackedNetworks.remove(candidate)
            if (currentNetwork == candidate) {
                currentNetwork = null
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
            val candidates = scanPhysicalCandidatesLocked(manager)
            val previous = currentNetwork
            val selected = PhysicalNetworkSelector.select(candidates, previous)
            if (selected != null) {
                networkAvailable.signalAll()
            }
            if (previous == selected) {
                return@withLock null
            }
            currentNetwork = selected
            Triple(previous, selected, candidates.map { it.network })
        } ?: return

        val (previous, selected, candidateNetworks) = change
        StunLogger.i(
            logTag,
            "Physical network selected: previous=${previous ?: "none"} current=${selected ?: "none"} reason=$reason candidates=${candidateNetworks.joinToString()}"
        )
        onNetworkChanged(previous, selected, candidateNetworks)
    }

    private fun isPhysicalInternetNetwork(capabilities: NetworkCapabilities): Boolean =
        capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN) &&
            !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)

    private fun toPhysicalCandidate(
        manager: ConnectivityManager,
        network: Network,
        systemActiveNetwork: Network?,
    ): PhysicalNetworkCandidate<Network>? {
        val capabilities = manager.getNetworkCapabilities(network) ?: return null
        if (!isPhysicalInternetNetwork(capabilities)) return null
        val properties = manager.getLinkProperties(network) ?: return null
        if (!properties.routes.any { it.isDefaultRoute }) return null

        val transport = when {
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> PhysicalTransport.ETHERNET
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> PhysicalTransport.WIFI
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> PhysicalTransport.CELLULAR
            else -> PhysicalTransport.OTHER
        }
        val hasRoutableAddress = properties.linkAddresses.any {
            !it.address.isLinkLocalAddress && !it.address.isLoopbackAddress
        } || properties.linkAddresses.isNotEmpty()

        return PhysicalNetworkCandidate(
            network = network,
            stableId = network.toString(),
            isValidated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
            isNotSuspended = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED),
            hasLinkAddresses = hasRoutableAddress,
            transport = transport,
            isSystemActive = network == systemActiveNetwork,
        )
    }

    @Suppress("DEPRECATION")
    private fun scanPhysicalCandidatesLocked(manager: ConnectivityManager): List<PhysicalNetworkCandidate<Network>> {
        val tracked = LinkedHashSet<Network>(trackedNetworks)
        manager.allNetworks.forEach { network ->
            val capabilities = manager.getNetworkCapabilities(network)
            if (capabilities != null && isPhysicalInternetNetwork(capabilities)) {
                trackedNetworks.add(network)
                tracked.add(network)
            }
        }
        val active = manager.activeNetwork
        if (active != null) {
            val capabilities = manager.getNetworkCapabilities(active)
            if (capabilities != null && isPhysicalInternetNetwork(capabilities)) {
                trackedNetworks.add(active)
                tracked.add(active)
            }
        }

        val candidates = ArrayList<PhysicalNetworkCandidate<Network>>(tracked.size)
        for (network in tracked) {
            val candidate = toPhysicalCandidate(manager, network, active)
            if (candidate != null) {
                candidates += candidate
            } else if (manager.getNetworkCapabilities(network) == null) {
                trackedNetworks.remove(network)
            }
        }
        return candidates
    }
}
