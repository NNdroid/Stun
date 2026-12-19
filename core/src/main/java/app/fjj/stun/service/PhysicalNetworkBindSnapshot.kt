package app.fjj.stun.service

import android.net.Network

/** Immutable candidate set and generation used for one socket bind attempt. */
internal data class PhysicalNetworkBindSnapshot(
    val previous: Network?,
    val selected: Network?,
    val candidates: List<Network>,
    val generation: Long,
)
