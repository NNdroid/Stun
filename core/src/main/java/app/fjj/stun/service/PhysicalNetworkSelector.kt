package app.fjj.stun.service

/**
 * Physical transport priority used when selecting among usable non-VPN networks.
 * Higher rank wins once validation and liveness ties match Android's own preference
 * (Ethernet -> Wi-Fi -> Cellular).
 */
internal enum class PhysicalTransport(val priorityRank: Int) {
    ETHERNET(30),
    WIFI(20),
    CELLULAR(10),
    OTHER(0),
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
) {
    val score: Int
        get() = (if (isValidated) 1000 else 0) +
            (if (isNotSuspended) 500 else 0) +
            (if (hasLinkAddresses) 200 else 0) +
            transport.priorityRank +
            (if (isSystemActive) 5 else 0)
}

/**
 * Deterministic selection and bind-fallback ordering for VPN outer sockets.
 */
internal object PhysicalNetworkSelector {

    private fun <T> candidateComparator(): Comparator<PhysicalNetworkCandidate<T>> =
        compareBy<PhysicalNetworkCandidate<T>> { it.score }
            .thenBy { it.stableId }

    /**
     * Picks the best physical network among [candidates].
     *
     * Key invariants for Cellular <-> Wi-Fi handovers:
     * - An already-validated physical connection (e.g. Cellular) is never preempted by a
     *   newly associated but unvalidated Wi-Fi network until Wi-Fi actually validates.
     * - Once a higher-ranked network validates (e.g. validated Wi-Fi > validated Cellular),
     *   selection upgrades deterministically rather than remaining stuck on the older network.
     * - Ties keep [current] to avoid gratuitous reconnect churn.
     */
    fun <T> select(
        candidates: List<PhysicalNetworkCandidate<T>>,
        current: T?,
    ): T? {
        if (candidates.isEmpty()) return null
        val best = candidates.maxWithOrNull(candidateComparator()) ?: return null
        val currentCandidate = current?.let { cur -> candidates.firstOrNull { it.network == cur } }
        if (currentCandidate != null && currentCandidate.score >= best.score) {
            return currentCandidate.network
        }
        return best.network
    }

    /**
     * Orders candidates for on-demand socket binding so [preferred] is attempted first
     * and any remaining usable networks follow in descending quality order.
     */
    fun <T> orderedForBind(
        candidates: List<PhysicalNetworkCandidate<T>>,
        preferred: T?,
    ): List<T> {
        if (candidates.isEmpty()) return emptyList()
        val chosen = select(candidates, preferred)
        return candidates
            .sortedWith(
                compareByDescending<PhysicalNetworkCandidate<T>> { it.network == chosen }
                    .thenByDescending { it.score }
                    .thenByDescending { it.stableId }
            )
            .map { it.network }
    }
}
