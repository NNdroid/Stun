package app.fjj.stun.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import app.fjj.stun.R
import app.fjj.stun.databinding.FragmentActiveConnectionsBinding
import app.fjj.stun.databinding.ItemActiveConnectionBinding
import app.fjj.stun.geo.ActiveConnection
import app.fjj.stun.geo.ActiveConnections
import app.fjj.stun.repo.StunRepository
import app.fjj.stun.repo.VpnState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private const val CONNECTION_REFRESH_INTERVAL_MS = 1_000L

class ActiveConnectionsFragment : Fragment() {

    private var _binding: FragmentActiveConnectionsBinding? = null
    private val binding get() = _binding!!
    private lateinit var adapter: ActiveConnectionAdapter
    private var searchQuery = ""

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentActiveConnectionsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.toolbar.setNavigationIcon(R.drawable.ic_back)
        binding.toolbar.setNavigationOnClickListener {
            (requireActivity() as MainActivity).navigateToHome()
        }

        adapter = ActiveConnectionAdapter()
        binding.rvConnections.layoutManager = LinearLayoutManager(requireContext())
        binding.rvConnections.adapter = adapter
        binding.etSearchConnections.doAfterTextChanged {
            searchQuery = it?.toString()?.trim().orEmpty()
            renderConnections(latestConnections)
        }

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.root.updatePadding(left = bars.left, right = bars.right)
            binding.appBar.updatePadding(top = bars.top)
            binding.rvConnections.updatePadding(bottom = bars.bottom + resources.getDimensionPixelSize(R.dimen.space_4))
            insets
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                val previous = HashMap<Long, TrafficSample>()
                while (isActive) {
                    val state = StunRepository.vpnState.value ?: VpnState.DISCONNECTED
                    val connected = state == VpnState.CONNECTED || state == VpnState.RECONNECTING
                    val snapshot = withContext(Dispatchers.IO) {
                        if (connected) {
                            runCatching {
                                ActiveConnections.parseAll(StunRepository.proxy.getActiveConnectionsJSON())
                            }.getOrDefault(emptyList())
                        } else {
                            emptyList()
                        }
                    }
                    updateSummary(snapshot, previous)
                    latestConnections = snapshot
                    renderConnections(snapshot)
                    val statusRes = when (state) {
                        VpnState.CONNECTED -> R.string.active_connections_status_connected
                        VpnState.RECONNECTING -> R.string.active_connections_status_reconnecting
                        else -> R.string.active_connections_status_disconnected
                    }
                    val statusColor = when (state) {
                        VpnState.CONNECTED -> R.color.connection_state_online
                        VpnState.RECONNECTING -> R.color.connection_state_pending
                        else -> R.color.connection_state_offline
                    }
                    binding.tvConnectionStatus.text = getString(statusRes)
                    binding.tvConnectionStatus.setTextColor(requireContext().getColor(statusColor))
                    binding.layoutConnectionEmpty.visibility =
                        if (snapshot.isEmpty()) View.VISIBLE else View.GONE
                    binding.rvConnections.visibility =
                        if (snapshot.isEmpty()) View.GONE else View.VISIBLE
                    binding.tvConnectionEmpty.text = getString(
                        if (connected) R.string.active_connections_empty
                        else R.string.active_connections_connect_hint
                    )
                    delay(CONNECTION_REFRESH_INTERVAL_MS)
                }
            }
        }
    }

    private var latestConnections: List<ActiveConnection> = emptyList()

    private data class TrafficSample(
        val readBytes: Long,
        val writeBytes: Long,
        val sampledAtMs: Long,
    )

    private fun updateSummary(
        connections: List<ActiveConnection>,
        previous: MutableMap<Long, TrafficSample>,
    ) {
        val now = android.os.SystemClock.elapsedRealtime()
        var rxRate = 0L
        var txRate = 0L
        connections.forEach { connection ->
            val old = previous[connection.id]
            if (old != null) {
                val elapsed = (now - old.sampledAtMs).coerceAtLeast(1L)
                rxRate += ((connection.readBytes - old.readBytes).coerceAtLeast(0L) * 1_000L) / elapsed
                txRate += ((connection.writeBytes - old.writeBytes).coerceAtLeast(0L) * 1_000L) / elapsed
            }
            previous[connection.id] = TrafficSample(
                readBytes = connection.readBytes,
                writeBytes = connection.writeBytes,
                sampledAtMs = now,
            )
        }
        val activeIds = connections.mapTo(HashSet()) { it.id }
        previous.keys.retainAll(activeIds)

        binding.tvActiveConnectionCount.text = connections.size.toString()
        binding.tvActiveDownloadRate.text = getString(R.string.active_connections_rate_format, formatRate(rxRate))
        binding.tvActiveUploadRate.text = getString(R.string.active_connections_rate_format, formatRate(txRate))
        binding.tvActiveTraffic.text = getString(
            R.string.active_connections_traffic_format,
            formatBytes(connections.sumOf { it.readBytes }),
            formatBytes(connections.sumOf { it.writeBytes }),
        )
    }

    private fun renderConnections(connections: List<ActiveConnection>) {
        val query = searchQuery
        val filtered = if (query.isBlank()) {
            connections
        } else {
            connections.filter {
                it.targetAddr.contains(query, ignoreCase = true) ||
                    it.host.contains(query, ignoreCase = true) ||
                    it.proxyAddr.contains(query, ignoreCase = true)
            }
        }.sortedWith(compareByDescending<ActiveConnection> { it.startedAtMillis }.thenBy { it.id })
        adapter.submitList(filtered)
        binding.tvConnectionResultCount.text = getString(
            R.string.active_connections_result_count,
            filtered.size,
            connections.size,
        )
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

private class ActiveConnectionAdapter :
    ListAdapter<ActiveConnection, ActiveConnectionAdapter.ConnectionViewHolder>(DIFF) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ConnectionViewHolder {
        val binding = ItemActiveConnectionBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false,
        )
        return ConnectionViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ConnectionViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    class ConnectionViewHolder(
        private val binding: ItemActiveConnectionBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(connection: ActiveConnection) {
            val context = binding.root.context
            binding.tvConnectionTarget.text = connection.host.ifBlank {
                connection.targetAddr.ifBlank { context.getString(R.string.active_connections_unknown_target) }
            }
            if (connection.domain.isNotEmpty()) {
                binding.tvConnectionDomain.visibility = View.VISIBLE
                binding.tvConnectionDomain.text = context.getString(
                    R.string.active_connections_domain_source_note,
                    connection.domain,
                )
            } else {
                binding.tvConnectionDomain.visibility = View.GONE
            }
            binding.tvConnectionAddress.text = connection.targetAddr.ifBlank { "—" }
            binding.tvConnectionDuration.text = context.getString(
                R.string.active_connections_duration_format,
                formatDuration(connection.startedAtMillis),
            )
            binding.tvConnectionDownload.text = context.getString(
                R.string.active_connections_direction_format,
                context.getString(R.string.active_connections_download),
                formatBytes(connection.readBytes),
            )
            binding.tvConnectionUpload.text = context.getString(
                R.string.active_connections_direction_format,
                context.getString(R.string.active_connections_upload),
                formatBytes(connection.writeBytes),
            )
            binding.tvConnectionTotal.text = context.getString(
                R.string.active_connections_total_format,
                formatBytes(connection.totalBytes),
            )
        }
    }

    private companion object {
        val DIFF = object : DiffUtil.ItemCallback<ActiveConnection>() {
            override fun areItemsTheSame(oldItem: ActiveConnection, newItem: ActiveConnection) =
                oldItem.id == newItem.id

            override fun areContentsTheSame(oldItem: ActiveConnection, newItem: ActiveConnection) =
                oldItem == newItem
        }
    }
}

private fun formatDuration(startedAtMillis: Long): String {
    if (startedAtMillis <= 0L) return "—"
    val seconds = ((System.currentTimeMillis() - startedAtMillis).coerceAtLeast(0L)) / 1_000L
    val hours = seconds / 3_600L
    val minutes = (seconds % 3_600L) / 60L
    val remainder = seconds % 60L
    return if (hours > 0) {
        String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, remainder)
    } else {
        String.format(Locale.ROOT, "%02d:%02d", minutes, remainder)
    }
}

private fun formatRate(bytesPerSecond: Long): String = "${formatBytes(bytesPerSecond)}/s"

private fun formatBytes(bytes: Long): String {
    if (bytes < 1_000L) return "$bytes B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unit = -1
    while (value >= 1_000.0 && unit < units.lastIndex) {
        value /= 1_000.0
        unit++
    }
    return String.format(Locale.getDefault(), "%.1f %s", value, units[unit])
}
