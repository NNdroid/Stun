package app.fjj.stun.service

import android.net.Network

/** Immutable snapshot used for one outbound socket's protect/bind/connect cycle. */
internal data class PhysicalNetworkState(
    val network: Network,
    val interfaceName: String,
    val generation: Long,
    val available: Boolean,
    val dnsServers: List<String>,
)
