package app.fjj.stun.service

import app.fjj.stun.repo.Profile

/**
 * Physical transport priority used when selecting among usable non-VPN networks.
 * Higher rank wins once liveness, default-network preference, and validation match
 * (Ethernet -> USB -> Wi-Fi -> Cellular).
 *
 * Metered policy: Cellular transports are treated as metered; all other physical
 * transports (Wi-Fi, Ethernet, USB, etc.) are treated as unmetered.
 */
internal enum class PhysicalTransport(val priorityRank: Int) {
    ETHERNET(30),
    USB(25),
    WIFI(20),
    CELLULAR(10),
    OTHER(0),
    ;

    val isMetered: Boolean
        get() = this == CELLULAR
}

/**
 * Pure snapshot of a candidate physical network for VPN outer-socket binding.
 * Kept framework-free so handover scenarios can be tested directly on JVM.
 */
internal data class PhysicalNetworkCandidate<T>(
    val network: T,
    val stableId: String,
    val isValidated: Boolean,
    val isNotSuspended: Boolean,
    val hasLinkAddresses: Boolean,
    val transport: PhysicalTransport,
    val isSystemActive: Boolean,
    val interfaceName: String? = null,
) {
    val isMetered: Boolean
        get() = transport.isMetered

    val score: Int
        get() = (if (isNotSuspended) 4000 else 0) +
            (if (hasLinkAddresses) 2000 else 0) +
            (if (isSystemActive) 1000 else 0) +
            (if (isValidated) 200 else 0) +
            transport.priorityRank
}

/**
 * Deterministic selection, metered classification, and bind-fallback ordering for VPN outer sockets.
 */
internal object PhysicalNetworkSelector {

    private fun <T> candidateComparator(): Comparator<PhysicalNetworkCandidate<T>> =
        compareBy<PhysicalNetworkCandidate<T>> { it.score }
            .thenBy { it.stableId }

    fun <T> isMetered(candidate: PhysicalNetworkCandidate<T>?): Boolean =
        candidate?.isMetered == true

    fun isUsbInterfaceName(raw: String?): Boolean {
        val iface = raw?.trim()?.lowercase().orEmpty()
        return iface.startsWith("usb") ||
            iface.startsWith("rndis") ||
            iface.startsWith("ncm") ||
            iface.startsWith("ecm")
    }

    fun <T> matchesMode(
        candidate: PhysicalNetworkCandidate<T>,
        rawMode: String?,
    ): Boolean {
        return when (Profile.normalizeOutboundNetworkMode(rawMode)) {
            Profile.OUTBOUND_NETWORK_AUTO -> true
            Profile.OUTBOUND_NETWORK_CELLULAR -> candidate.transport == PhysicalTransport.CELLULAR
            Profile.OUTBOUND_NETWORK_WIFI -> candidate.transport == PhysicalTransport.WIFI
            Profile.OUTBOUND_NETWORK_ETHERNET -> candidate.transport == PhysicalTransport.ETHERNET
            Profile.OUTBOUND_NETWORK_USB ->
                candidate.transport == PhysicalTransport.USB ||
                    (candidate.transport == PhysicalTransport.ETHERNET && isUsbInterfaceName(candidate.interfaceName))
            else -> false
        }
    }

    fun <T> filterForMode(
        candidates: List<PhysicalNetworkCandidate<T>>,
        requiredMode: String = Profile.OUTBOUND_NETWORK_AUTO,
    ): List<PhysicalNetworkCandidate<T>> {
        val normalized = Profile.normalizeOutboundNetworkMode(requiredMode)
        if (normalized == Profile.OUTBOUND_NETWORK_AUTO) return candidates
        return candidates.filter { matchesMode(it, normalized) }
    }

    /**
     * Picks the best physical network among [candidates], strictly scoped to [requiredMode].
     *
     * Key invariants for Cellular <-> Wi-Fi / default-network handovers and strict locking:
     * - When [requiredMode] is not `"auto"`, non-matching transports are excluded completely;
     *   if no matching transport exists, returns `null` (fail closed, no silent fallback).
     * - Liveness and routable addresses outrank all other signals.
     * - When Android switches the system default non-VPN network ([isSystemActive]),
     *   selection follows that non-VPN default network immediately.
     * - When no explicit non-VPN default signal is present, validated networks beat
     *   unvalidated ones (preventing an unvalidated Wi-Fi from preempting validated
     *   Cellular) and Ethernet > USB > Wi-Fi > Cellular breaks remaining ties.
     * - Equal scores keep [current] to avoid gratuitous reconnect churn.
     */
    fun <T> select(
        candidates: List<PhysicalNetworkCandidate<T>>,
        current: T?,
        requiredMode: String = Profile.OUTBOUND_NETWORK_AUTO,
    ): T? {
        val scoped = filterForMode(candidates, requiredMode)
        if (scoped.isEmpty()) return null
        val best = scoped.maxWithOrNull(candidateComparator()) ?: return null
        val currentCandidate = current?.let { cur -> scoped.firstOrNull { it.network == cur } }
        if (currentCandidate != null && currentCandidate.score >= best.score) {
            return currentCandidate.network
        }
        return best.network
    }

    /**
     * Orders candidates for on-demand socket binding so [preferred] is attempted first
     * and any remaining eligible networks matching [requiredMode] follow in descending quality order.
     */
    fun <T> orderedForBind(
        candidates: List<PhysicalNetworkCandidate<T>>,
        preferred: T?,
        requiredMode: String = Profile.OUTBOUND_NETWORK_AUTO,
    ): List<T> {
        val scoped = filterForMode(candidates, requiredMode)
        if (scoped.isEmpty()) return emptyList()
        val chosen = select(scoped, preferred, requiredMode)
        return scoped
            .sortedWith(
                compareByDescending<PhysicalNetworkCandidate<T>> { it.network == chosen }
                    .thenByDescending { it.score }
                    .thenByDescending { it.stableId }
            )
            .map { it.network }
    }
}
