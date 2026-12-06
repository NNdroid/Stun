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
import android.content.res.ColorStateList
import android.text.util.Linkify
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.color.MaterialColors
import app.fjj.stun.R
import app.fjj.stun.databinding.FragmentActiveConnectionsBinding
import app.fjj.stun.databinding.ItemActiveConnectionBinding
import app.fjj.stun.geo.ActiveConnection
import app.fjj.stun.geo.ActiveConnections
import app.fjj.stun.geo.ActiveConnectionGeoLookup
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
        binding.toolbar.logo = requireContext().getDrawable(R.drawable.ic_menu_connections)?.mutate()?.apply {
            setTint(MaterialColors.getColor(binding.toolbar, com.google.android.material.R.attr.colorOnSurfaceVariant))
        }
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

        val appContext = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                val previous = HashMap<Long, TrafficSample>()
                while (isActive) {
                    val state = StunRepository.vpnState.value ?: VpnState.DISCONNECTED
                    val connected = state == VpnState.CONNECTED || state == VpnState.RECONNECTING
                    val snapshot = withContext(Dispatchers.IO) {
                        if (connected) {
                            runCatching {
                                val parsed = ActiveConnections.parseAll(StunRepository.proxy.getActiveConnectionsJSON())
                                val geoByHost = ActiveConnectionGeoLookup.lookupAll(
                                    appContext,
                                    parsed.map { it.host },
                                )
                                parsed.map { connection ->
                                    val geo = geoByHost[connection.host] ?: return@map connection
                                    connection.copy(
                                        geoSiteTags = geo.geoSiteTags,
                                        geoIpTags = geo.geoIpTags,
                                        resolvedIp = geo.resolvedIp,
                                        geoPoint = geo.location,
                                        geoLocationDatabaseAvailable = geo.locationDatabaseAvailable,
                                        geoAsnNumber = geo.asnNumber,
                                        geoAsnOrganization = geo.asnOrganization,
                                        geoAsnDatabaseAvailable = geo.asnDatabaseAvailable,
                                    )
                                }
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
                    binding.tvConnectionStatus.setCompoundDrawablesRelativeWithIntrinsicBounds(
                        R.drawable.ic_status_indicator,
                        0,
                        0,
                        0,
                    )
                    binding.tvConnectionStatus.compoundDrawablePadding =
                        resources.getDimensionPixelSize(R.dimen.space_2)
                    binding.tvConnectionStatus.compoundDrawableTintList =
                        ColorStateList.valueOf(requireContext().getColor(statusColor))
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
                    it.proxyAddr.contains(query, ignoreCase = true) ||
                    it.resolvedIp.contains(query, ignoreCase = true) ||
                    it.geoSiteTags.any { tag -> tag.contains(query, ignoreCase = true) } ||
                    it.geoIpTags.any { tag -> tag.contains(query, ignoreCase = true) } ||
                    it.geoPoint?.city.orEmpty().contains(query, ignoreCase = true) ||
                    it.geoPoint?.countryCode.orEmpty().contains(query, ignoreCase = true) ||
                    it.geoAsnNumber?.toString().orEmpty().contains(query, ignoreCase = true) ||
                    it.geoAsnOrganization.orEmpty().contains(query, ignoreCase = true)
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

    override fun onBindViewHolder(holder: ConnectionViewHolder, position: Int, payloads: MutableList<Any>) {
        if (payloads.isNotEmpty() && payloads.all { it === PAYLOAD_TRAFFIC }) {
            holder.bindTraffic(getItem(position))
        } else {
            holder.bind(getItem(position))
        }
    }

    class ConnectionViewHolder(
        private val binding: ItemActiveConnectionBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(connection: ActiveConnection) {
            val context = binding.root.context
            when (connection.protocol) {
                "tcp" -> {
                    binding.tvConnectionProtocol.visibility = View.VISIBLE
                    binding.tvConnectionProtocol.text = "TCP"
                    binding.tvConnectionProtocol.setBackgroundResource(R.drawable.bg_protocol_tcp)
                    binding.tvConnectionProtocol.setTextColor(
                        MaterialColors.getColor(binding.root, com.google.android.material.R.attr.colorOnPrimaryContainer)
                    )
                }
                "udp" -> {
                    binding.tvConnectionProtocol.visibility = View.VISIBLE
                    binding.tvConnectionProtocol.text = "UDP"
                    binding.tvConnectionProtocol.setBackgroundResource(R.drawable.bg_protocol_udp)
                    binding.tvConnectionProtocol.setTextColor(
                        MaterialColors.getColor(binding.root, com.google.android.material.R.attr.colorOnSecondaryContainer)
                    )
                }
                else -> binding.tvConnectionProtocol.visibility = View.GONE
            }
            when (connection.route) {
                "direct" -> {
                    binding.tvConnectionRoute.visibility = View.VISIBLE
                    binding.tvConnectionRoute.text = context.getString(R.string.active_connections_route_direct)
                    binding.tvConnectionRoute.contentDescription = context.getString(R.string.active_connections_route_direct_description)
                    binding.tvConnectionRoute.setBackgroundResource(R.drawable.bg_route_direct)
                    binding.tvConnectionRoute.setTextColor(
                        MaterialColors.getColor(binding.root, com.google.android.material.R.attr.colorOnSecondaryContainer)
                    )
                }
                "proxy" -> {
                    binding.tvConnectionRoute.visibility = View.VISIBLE
                    binding.tvConnectionRoute.text = context.getString(R.string.active_connections_route_proxy)
                    binding.tvConnectionRoute.contentDescription = context.getString(R.string.active_connections_route_proxy_description)
                    binding.tvConnectionRoute.setBackgroundResource(R.drawable.bg_route_proxy)
                    binding.tvConnectionRoute.setTextColor(
                        MaterialColors.getColor(binding.root, com.google.android.material.R.attr.colorOnTertiaryContainer)
                    )
                }
                else -> binding.tvConnectionRoute.visibility = View.GONE
            }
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
            bindTraffic(connection)
            bindGeoInfo(connection)
        }

        /** Update volatile counters without rebinding badges, location, ASN, or GeoSite chips. */
        fun bindTraffic(connection: ActiveConnection) {
            val context = binding.root.context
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

        private fun bindGeoInfo(connection: ActiveConnection) {
            val context = binding.root.context
            bindTagChips(
                binding.chipsConnectionGeosite,
                connection.geoSiteTags,
                "geosite",
                com.google.android.material.R.attr.colorPrimaryContainer,
                com.google.android.material.R.attr.colorOnPrimaryContainer,
            )
            bindTagChips(
                binding.chipsConnectionGeoip,
                connection.geoIpTags,
                "geoip",
                com.google.android.material.R.attr.colorSecondaryContainer,
                com.google.android.material.R.attr.colorOnSecondaryContainer,
            )
            binding.tvConnectionGeositeLabel.visibility =
                if (connection.geoSiteTags.isEmpty()) View.GONE else View.VISIBLE
            binding.chipsConnectionGeosite.visibility =
                if (connection.geoSiteTags.isEmpty()) View.GONE else View.VISIBLE
            binding.tvConnectionGeoipLabel.visibility =
                if (connection.geoIpTags.isEmpty()) View.GONE else View.VISIBLE
            binding.chipsConnectionGeoip.visibility =
                if (connection.geoIpTags.isEmpty()) View.GONE else View.VISIBLE
            binding.tvConnectionGeoEmpty.visibility =
                if (connection.geoSiteTags.isEmpty() && connection.geoIpTags.isEmpty()) View.VISIBLE else View.GONE

            val point = connection.geoPoint
            val countryCode = point?.countryCode.orEmpty()
            val country = countryCode.takeIf { it.isNotBlank() }?.let { code ->
                Locale("", code).getDisplayCountry(Locale.getDefault()).takeIf { it.isNotBlank() }
            }.orEmpty()
            val place = listOfNotNull(point?.city?.takeIf { it.isNotBlank() }, country.takeIf { it.isNotBlank() })
                .joinToString(", ")
            val ip = connection.resolvedIp.ifBlank {
                connection.host.takeIf { app.fjj.stun.geo.MmdbReader.packIp(it) != null }.orEmpty()
            }
            val countryLabel = countryCode.takeIf { it.matches(Regex("[A-Za-z]{2}")) }
                ?.uppercase(Locale.ROOT)
            // Keep the country flag as a semantic location marker; all decorative status/metadata
            // glyphs are vector drawables so the flag remains the only color-emoji exception.
            val countryFlag = countryLabel?.toCountryFlagEmoji().orEmpty()
            val locationText = listOfNotNull(ip.takeIf { it.isNotBlank() }, place.takeIf { it.isNotBlank() })
                .joinToString(" · ")
            binding.tvConnectionLocation.text = listOf(
                countryFlag,
                locationText.ifBlank { context.getString(R.string.active_connections_location_unknown) }
            ).filter { it.isNotBlank() }.joinToString(" ")
            val asnParts = buildList {
                connection.geoAsnNumber?.let { add("AS$it") }
                connection.geoAsnOrganization?.takeIf { it.isNotBlank() }?.let(::add)
            }
            binding.tvConnectionAsn.visibility = if (asnParts.isEmpty()) View.GONE else View.VISIBLE
            binding.tvConnectionAsn.text = context.getString(R.string.active_connections_asn) + ": " + asnParts.joinToString(" · ")
            binding.tvConnectionAsnNote.visibility =
                if (connection.geoAsnDatabaseAvailable) View.GONE else View.VISIBLE
            if (!connection.geoAsnDatabaseAvailable) {
                binding.tvConnectionAsnNote.setText(R.string.active_connections_asn_db_missing)
            }
            binding.tvConnectionAsnSource.setText(R.string.active_connections_asn_source)
            binding.tvConnectionAsnSource.autoLinkMask = Linkify.WEB_URLS
            binding.tvConnectionAsnSource.movementMethod = android.text.method.LinkMovementMethod.getInstance()

            val locationNote = when {
                point?.approximate == true -> R.string.active_connections_location_approximate
                point != null -> null
                !connection.geoLocationDatabaseAvailable -> R.string.active_connections_location_db_missing
                else -> R.string.active_connections_location_unknown
            }
            binding.tvConnectionLocationNote.visibility = if (locationNote == null) View.GONE else View.VISIBLE
            if (locationNote != null) {
                binding.tvConnectionLocationNote.setText(locationNote)
                val noteIcon = when (locationNote) {
                    R.string.active_connections_location_db_missing -> R.drawable.ic_database
                    R.string.active_connections_location_approximate -> R.drawable.ic_location_pin
                    else -> R.drawable.ic_info_outline
                }
                binding.tvConnectionLocationNote.setCompoundDrawablesRelativeWithIntrinsicBounds(
                    noteIcon,
                    0,
                    0,
                    0,
                )
                binding.tvConnectionLocationNote.compoundDrawablePadding =
                    context.resources.getDimensionPixelSize(R.dimen.space_1)
                binding.tvConnectionLocationNote.compoundDrawableTintList = ColorStateList.valueOf(
                    MaterialColors.getColor(binding.tvConnectionLocationNote, com.google.android.material.R.attr.colorOnSurfaceVariant)
                )
            }
        }

        private fun bindTagChips(
            group: ChipGroup,
            tags: List<String>,
            prefix: String,
            backgroundAttr: Int,
            foregroundAttr: Int,
        ) {
            group.removeAllViews()
            if (tags.isEmpty()) return
            val context = group.context
            val background = MaterialColors.getColor(group, backgroundAttr)
            val foreground = MaterialColors.getColor(group, foregroundAttr)
            val density = context.resources.displayMetrics.density
            tags.forEach { tag ->
                group.addView(Chip(context).apply {
                    text = "$prefix:$tag"
                    isCheckable = false
                    isClickable = false
                    isFocusable = false
                    setEnsureMinTouchTargetSize(false)
                    chipBackgroundColor = ColorStateList.valueOf(background)
                    setTextColor(foreground)
                    chipStrokeWidth = 0f
                    chipCornerRadius = 9f * density
                    chipMinHeight = 26f * density
                    chipStartPadding = 8f * density
                    chipEndPadding = 8f * density
                    textSize = 11f
                })
            }
        }
    }

    private companion object {
        val PAYLOAD_TRAFFIC = Any()

        val DIFF = object : DiffUtil.ItemCallback<ActiveConnection>() {
            override fun areItemsTheSame(oldItem: ActiveConnection, newItem: ActiveConnection) =
                oldItem.id == newItem.id

            override fun areContentsTheSame(oldItem: ActiveConnection, newItem: ActiveConnection) =
                oldItem == newItem

            override fun getChangePayload(oldItem: ActiveConnection, newItem: ActiveConnection): Any? =
                if (
                    oldItem.copy(readBytes = 0L, writeBytes = 0L) ==
                    newItem.copy(readBytes = 0L, writeBytes = 0L)
                ) PAYLOAD_TRAFFIC else null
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


private fun String.toCountryFlagEmoji(): String {
    if (length != 2 || any { it !in 'A'..'Z' }) return ""
    val first = 0x1F1E6 + (this[0] - 'A')
    val second = 0x1F1E6 + (this[1] - 'A')
    return String(Character.toChars(first)) + String(Character.toChars(second))
}
