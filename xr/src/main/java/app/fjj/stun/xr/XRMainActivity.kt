package app.fjj.stun.xr

import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.xr.compose.platform.LocalSpatialCapabilities
import androidx.xr.compose.spatial.Subspace
import androidx.xr.compose.subspace.SpatialPanel
import androidx.xr.compose.subspace.SpatialRow
import androidx.xr.compose.subspace.layout.SubspaceModifier
import androidx.xr.compose.subspace.layout.height
import androidx.xr.compose.subspace.layout.width
import androidx.xr.compose.subspace.layout.movable
import androidx.xr.compose.subspace.layout.resizable
import androidx.lifecycle.lifecycleScope
import app.fjj.stun.core.R as CoreR
import app.fjj.stun.platform.DeviceOperation
import app.fjj.stun.repo.Profile
import app.fjj.stun.repo.ProfileManager
import app.fjj.stun.repo.SettingsManager
import app.fjj.stun.repo.StunRepository
import app.fjj.stun.repo.VpnState
import app.fjj.stun.service.VpnConfigBuilder
import app.fjj.stun.service.VpnControls
import app.fjj.stun.util.AppUtils
import app.fjj.stun.util.CrashHandler
import app.fjj.stun.util.GridSpans
import app.fjj.stun.util.PingResults
import app.fjj.stun.util.RootShell
import app.fjj.stun.xr.databinding.ActivityXrMainBinding
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import app.fjj.stun.ui.UserFeedback

class XRMainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityXrMainBinding
    private lateinit var adapter: ProfileAdapterXR
    private var isVpnRunning = false
    private var isVpnTransitioning = false
    // Compose state for the independent spatial quick-control panel.
    private var spatialVpnState by mutableStateOf(VpnState.DISCONNECTED)
    private var spatialTxRate by mutableStateOf(0L)
    private var spatialRxRate by mutableStateOf(0L)
    private var spatialProfileName by mutableStateOf("")
    private var spatialServiceMode by mutableStateOf(SettingsManager.SERVICE_MODE_VPN)
    private var spatialEngineError by mutableStateOf<String?>(null)
    private var hasRootForTProxy = false

    private val vpnLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            checkAndRequestNotificationPermission()
        } else {
            UserFeedback.error(this@XRMainActivity, binding.root,
                    getString(CoreR.string.vpn_permission_denied))
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startSelectedService()
        } else {
            UserFeedback.error(this@XRMainActivity, binding.root,
                    getString(CoreR.string.notification_permission_required))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityXrMainBinding.inflate(layoutInflater)
        spatialServiceMode = SettingsManager.getServiceMode(this)
        installAdaptiveContent()

        setupRecyclerView()
        setupListeners()
        observeData()
        loadProfiles()
    }

    /**
     * Android XR gets a movable/resizable spatial panel; Horizon OS and ordinary Android
     * runtimes keep the existing 2D Views screen until their own spatial adapter is available.
     * The existing view hierarchy remains the single source of truth for all VPN controls.
     */
    private fun installAdaptiveContent() {
        setContent {
            val runtime = XRDeviceRuntime.create(LocalSpatialCapabilities.current.isSpatialUiEnabled)
            if (XRDeviceRuntime.supports(runtime, DeviceOperation.SHOW_SPATIAL_CONTROLS)) {
                Subspace {
                    SpatialRow {
                        // Main workspace keeps the existing profile list and full VPN controls.
                        SpatialPanel(
                            SubspaceModifier
                                .width(1400.dp)
                                .height(824.dp)
                                .movable()
                                .resizable()
                        ) {
                            AndroidView(
                                factory = { binding.root },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        // A separate glanceable panel keeps connection state and one-tap controls
                        // visible while the larger workspace is moved or resized independently.
                        SpatialPanel(
                            SubspaceModifier
                                .width(420.dp)
                                .height(560.dp)
                                .movable()
                                .resizable()
                        ) {
                            XRSpatialQuickPanel(
                                vpnState = spatialVpnState,
                                profileName = spatialProfileName,
                                serviceMode = spatialServiceMode,
                                engineError = spatialEngineError,
                                txRate = spatialTxRate,
                                rxRate = spatialRxRate,
                                onToggle = ::handleStartStop
                            )
                        }
                    }
                }
            } else {
                AndroidView(factory = { binding.root })
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // The native 2D settings screen may change VPN/TProxy mode or profiles while the
        // spatial panel remains alive; refresh both whenever we return.
        spatialServiceMode = SettingsManager.getServiceMode(this)
        loadProfiles()
    }

    private fun setupRecyclerView() {
        adapter = ProfileAdapterXR(
            onProfileClick = { profile ->
                if (!XRDeviceRuntime.supports(
                        XRDeviceRuntime.create(spatialUiEnabled = false),
                        DeviceOperation.SELECT_PROFILE
                    )
                ) {
                    UserFeedback.error(this, binding.root, getString(CoreR.string.error_unknown))
                } else if (!isVpnRunning && !isVpnTransitioning) {
                    SettingsManager.setSelectedProfileId(this, profile.id)
                    loadProfiles()
                    Toast.makeText(this, getString(CoreR.string.main_selected, profile.name), Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, getString(CoreR.string.main_profile_switch_disabled), Toast.LENGTH_SHORT).show()
                }
            }
        )

        // ⚠️ 这个列表只占屏宽 60%（layout_constraintHorizontal_weight=0.6，右边是电源面板），
        // 所以列数必须按 **RecyclerView 自己的宽度**算。GridSpans 内部读的就是 rv.width，
        // 按屏宽算会把列数多给一倍。规则与阈值见 core 的 GridSpans。
        GridSpans.bind(binding.rvXrNodes)
        binding.rvXrNodes.adapter = adapter
    }

    private fun setupListeners() {
        binding.btnXrPower.setOnClickListener {
            handleStartStop()
        }

        binding.btnXrPingAll.setOnClickListener {
            pingAllNodes()
        }
    }

    private var cachedProfiles: List<Profile> = emptyList()
    private var lastEngineError: String? = null

    private fun observeData() {
        ProfileManager.getProfilesLiveData(this).observe(this) { profiles ->
            cachedProfiles = profiles
            applyProfiles(profiles, SettingsManager.getSelectedProfileId(this))
        }

        StunRepository.selectedProfileId.observe(this) { selectedId ->
            if (cachedProfiles.isNotEmpty() || selectedId == null) {
                applyProfiles(cachedProfiles, selectedId)
            } else {
                loadProfiles()
            }
        }

        StunRepository.nodeDelays.observe(this) { delays ->
            if (delays.isNotEmpty()) adapter.updateDelays(delays)
        }

        StunRepository.vpnState.observe(this) { state ->
            spatialVpnState = state ?: VpnState.DISCONNECTED
            updateVpnUi(state)
        }

        StunRepository.txRate.observe(this) { rate ->
            spatialTxRate = if (isVpnRunning) rate else 0L
            if (isVpnRunning) {
                binding.tvXrUpSpeed.text = getString(CoreR.string.traffic_up_format, AppUtils.formatBytes(rate))
            }
        }

        StunRepository.rxRate.observe(this) { rate ->
            spatialRxRate = if (isVpnRunning) rate else 0L
            if (isVpnRunning) {
                binding.tvXrDownSpeed.text = getString(CoreR.string.traffic_down_format, AppUtils.formatBytes(rate))
            }
        }

        StunRepository.engineError.observe(this) { msg ->
            val clean = msg?.takeIf { it.isNotBlank() }
            spatialEngineError = clean
            if (clean != null && clean != lastEngineError) {
                lastEngineError = clean
                Snackbar.make(binding.xrRoot, clean, Snackbar.LENGTH_LONG).show()
            } else if (clean == null) {
                lastEngineError = null
            }
            if (spatialVpnState == VpnState.ERROR) {
                binding.tvXrStatus.text = spatialEngineError ?: getString(CoreR.string.error_unknown)
            }
        }

        // Go 引擎 Panic：手机/TV 端都有弹窗，XR 不能只留在旧界面上
        StunRepository.crashEvent.observe(this) { crashLog ->
            if (!crashLog.isNullOrEmpty()) {
                showCrashDialog(crashLog)
                StunRepository.crashEvent.postValue(null)
            }
        }
    }

    private fun showCrashDialog(crashLog: String) {
        if (isFinishing || isDestroyed) return
        // 弹窗构造收口到 CrashHandler（core）。此前这里抄了一份：**没有复制也没有分享按钮**，
        // 字号还用 `textSize = 13f`（px 而非 sp），3x 密度屏上等效仅 4.3sp。
        CrashHandler.showCrashDialog(
            this,
            crashLog,
            CrashHandler.CrashDialogStyle(
                titleRes = CoreR.string.crash_dialog_title,
                textSizeSp = 13f,
                horizontalPaddingDp = 24,
                verticalPaddingDp = 16,
                feedbackAnchor = binding.root,
            ),
        )
    }

    private fun applyProfiles(profiles: List<Profile>, selectedId: String?) {
        adapter.updateProfiles(profiles, selectedId)
        val cachedDelays = StunRepository.nodeDelaysSnapshot()
        if (cachedDelays.isNotEmpty()) adapter.updateDelays(cachedDelays)
        spatialProfileName = profiles.firstOrNull { it.id == selectedId }?.name.orEmpty()
        // 空列表提示（XR 没有添加节点的入口，首跑必须告诉用户去手机端推）
        binding.tvXrEmptyHint.visibility = if (profiles.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun loadProfiles() {
        lifecycleScope.launch(Dispatchers.IO) {
            val profiles = ProfileManager.getProfiles(this@XRMainActivity)
            val selectedId = SettingsManager.getSelectedProfileId(this@XRMainActivity)
            withContext(Dispatchers.Main) {
                cachedProfiles = profiles
                applyProfiles(profiles, selectedId)
            }
        }
    }

    private fun updateVpnUi(state: VpnState?) {
        when (state) {
            VpnState.CONNECTED -> {
                isVpnRunning = true
                isVpnTransitioning = false
                lastEngineError = null
                spatialEngineError = null
                binding.btnXrPower.isEnabled = true
                binding.btnXrPower.alpha = 1f
                binding.ivXrPowerIcon.setImageResource(CoreR.drawable.ic_pause)
                binding.xrStatusDot.backgroundTintList =
                    android.content.res.ColorStateList.valueOf(getColor(CoreR.color.status_connected))
                binding.tvXrStatus.text = getString(CoreR.string.xr_spatial_status_connected)
                binding.layoutXrTraffic.visibility = View.VISIBLE
            }
            VpnState.CONNECTING, VpnState.RECONNECTING -> {
                isVpnRunning = false
                spatialTxRate = 0L
                spatialRxRate = 0L
                isVpnTransitioning = true
                // Allow tapping power/orb button during CONNECTING/RECONNECTING to cancel.
                binding.btnXrPower.isEnabled = true
                binding.btnXrPower.alpha = 1f
                binding.ivXrPowerIcon.setImageResource(CoreR.drawable.ic_sync)
                binding.xrStatusDot.backgroundTintList =
                    android.content.res.ColorStateList.valueOf(getColor(CoreR.color.status_connecting))
                binding.tvXrStatus.text = getString(CoreR.string.xr_spatial_status_connecting)
                binding.layoutXrTraffic.visibility = View.GONE
            }
            VpnState.ERROR -> {
                isVpnRunning = false
                spatialTxRate = 0L
                spatialRxRate = 0L
                isVpnTransitioning = false
                binding.btnXrPower.isEnabled = true
                binding.btnXrPower.alpha = 1f
                binding.ivXrPowerIcon.setImageResource(CoreR.drawable.ic_play)
                binding.xrStatusDot.backgroundTintList =
                    android.content.res.ColorStateList.valueOf(getColor(CoreR.color.status_disconnected))
                binding.tvXrStatus.text =
                    spatialEngineError ?: getString(CoreR.string.error_unknown)
                binding.layoutXrTraffic.visibility = View.GONE
                binding.tvXrUpSpeed.text = getString(CoreR.string.traffic_up_format, AppUtils.formatBytes(0))
                binding.tvXrDownSpeed.text = getString(CoreR.string.traffic_down_format, AppUtils.formatBytes(0))
            }
            else -> {
                isVpnRunning = false
                spatialTxRate = 0L
                spatialRxRate = 0L
                isVpnTransitioning = false
                binding.btnXrPower.isEnabled = true
                binding.btnXrPower.alpha = 1f
                binding.ivXrPowerIcon.setImageResource(CoreR.drawable.ic_play)
                binding.xrStatusDot.backgroundTintList =
                    android.content.res.ColorStateList.valueOf(getColor(CoreR.color.status_disconnected))
                binding.tvXrStatus.text = getString(CoreR.string.xr_spatial_status_disconnected)
                binding.layoutXrTraffic.visibility = View.GONE
                // 断开后清掉上一轮会话的残留速率（观察者只在 isVpnRunning 时写）
                binding.tvXrUpSpeed.text = getString(CoreR.string.traffic_up_format, AppUtils.formatBytes(0))
                binding.tvXrDownSpeed.text = getString(CoreR.string.traffic_down_format, AppUtils.formatBytes(0))
            }
        }
    }

    private fun handleStartStop() {
        val state = StunRepository.vpnState.value ?: VpnState.DISCONNECTED
        val operation = if (
            state == VpnState.CONNECTED || state == VpnState.CONNECTING || state == VpnState.RECONNECTING
        ) {
            DeviceOperation.STOP_ACTIVE_SERVICE
        } else if (SettingsManager.getServiceMode(this) == SettingsManager.SERVICE_MODE_TPROXY) {
            DeviceOperation.START_TPROXY
        } else {
            DeviceOperation.START_VPN
        }
        val isActive = state == VpnState.CONNECTED ||
            state == VpnState.CONNECTING || state == VpnState.RECONNECTING
        if (!isActive && SettingsManager.getSelectedProfileId(this).isNullOrBlank()) {
            Toast.makeText(this, getString(CoreR.string.tv_select_node_hint), Toast.LENGTH_SHORT).show()
            return
        }
        if (!isActive &&
            SettingsManager.getServiceMode(this) == SettingsManager.SERVICE_MODE_TPROXY &&
            !hasRootForTProxy
        ) {
            // Do not trigger a superuser prompt until the user explicitly starts TProxy.
            lifecycleScope.launch {
                hasRootForTProxy = withContext(Dispatchers.IO) { RootShell.isRoot() }
                if (hasRootForTProxy) {
                    handleStartStop()
                } else {
                    UserFeedback.error(this@XRMainActivity, binding.root, getString(CoreR.string.error_root_required))
                }
            }
            return
        }
        if (!XRDeviceRuntime.supports(
                XRDeviceRuntime.create(spatialUiEnabled = false, isRooted = hasRootForTProxy),
                operation
            )
        ) {
            UserFeedback.error(
                this,
                binding.root,
                getString(if (operation == DeviceOperation.START_TPROXY) CoreR.string.error_root_required else CoreR.string.error_unknown)
            )
            return
        }
        VpnControls.handleStartStop(this) { checkAndRequestNotificationPermission() }
    }

    private fun checkAndRequestNotificationPermission() {
        if (VpnControls.needsNotificationPermission(this)) {
            notificationPermissionLauncher.launch(VpnControls.notificationPermission)
        } else {
            startSelectedService()
        }
    }

    private fun startSelectedService() {
        val operation = if (SettingsManager.getServiceMode(this) == SettingsManager.SERVICE_MODE_TPROXY) {
            DeviceOperation.START_TPROXY
        } else {
            DeviceOperation.START_VPN
        }
        if (!XRDeviceRuntime.supports(
                XRDeviceRuntime.create(spatialUiEnabled = false, isRooted = hasRootForTProxy),
                operation
            )
        ) {
            UserFeedback.error(
                this,
                binding.root,
                getString(if (operation == DeviceOperation.START_TPROXY) CoreR.string.error_root_required else CoreR.string.error_unknown)
            )
            return
        }
        VpnControls.start(this) { vpnLauncher.launch(it) }
    }

    private var latencyTestJob: kotlinx.coroutines.Job? = null

    private fun pingAllNodes() {
        // 进行中再点直接忽略：8s 窗口内连点会叠出两轮并发 pingNodes
        if (latencyTestJob?.isActive == true) return
        latencyTestJob = lifecycleScope.launch(Dispatchers.IO) {
            val profiles = ProfileManager.getProfiles(this@XRMainActivity)
            if (profiles.isEmpty()) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@XRMainActivity, getString(CoreR.string.tv_select_node_hint), Toast.LENGTH_SHORT).show()
                }
                return@launch
            }

            withContext(Dispatchers.Main) {
                Toast.makeText(this@XRMainActivity, getString(CoreR.string.speed_test_started), Toast.LENGTH_SHORT).show()
                binding.btnXrPingAll.isEnabled = false
            }

            try {
                val reqArray = JSONArray()
                profiles.forEach { p ->
                    val configJson = VpnConfigBuilder.buildMySshConfig(this@XRMainActivity, p)
                    reqArray.put(JSONObject().put("id", p.id).put("config", JSONObject(configJson)))
                }
                val jsonResStr = StunRepository.proxy.pingNodes(reqArray.toString(), "http://cp.cloudflare.com/generate_204", 8000L)
                val results = PingResults.parse(this@XRMainActivity, jsonResStr)

                withContext(Dispatchers.Main) {
                    // 整轮结果一次性回填（缺的补网络错误），N 个节点只触发一次重绘
                    val filled = profiles.associate {
                        it.id to (results[it.id] ?: getString(CoreR.string.latency_network_error))
                    }
                    StunRepository.updateNodeDelays(filled)
                    adapter.updateDelays(filled)
                    Toast.makeText(this@XRMainActivity, getString(CoreR.string.speed_test_completed), Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                withContext(Dispatchers.Main) {
                    UserFeedback.error(this@XRMainActivity, binding.root,
                    getString(CoreR.string.speed_test_error, e.message))
                }
            } finally {
                withContext(Dispatchers.Main) {
                    if (!(isFinishing || isDestroyed)) {
                        binding.btnXrPingAll.isEnabled = true
                    }
                }
            }
        }
    }
}

@Composable
private fun XRSpatialQuickPanel(
    vpnState: VpnState,
    profileName: String,
    serviceMode: Int,
    engineError: String?,
    txRate: Long,
    rxRate: Long,
    onToggle: () -> Unit,
) {
    val connected = vpnState == VpnState.CONNECTED
    val transitioning = vpnState == VpnState.CONNECTING || vpnState == VpnState.RECONNECTING
    val statusLabel = when (vpnState) {
        VpnState.CONNECTED -> stringResource(CoreR.string.main_connected)
        VpnState.CONNECTING, VpnState.RECONNECTING -> stringResource(CoreR.string.main_connecting)
        VpnState.ERROR -> engineError?.takeIf { it.isNotBlank() } ?: stringResource(CoreR.string.error_unknown)
        else -> stringResource(CoreR.string.main_disconnected)
    }
    val canToggle = connected || transitioning || profileName.isNotBlank()

    MaterialTheme {
        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(32.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = stringResource(CoreR.string.xr_spatial_quick_control),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.headlineMedium,
                    color = if (connected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurface
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(CoreR.string.service_mode),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = stringResource(
                            if (serviceMode == SettingsManager.SERVICE_MODE_TPROXY) {
                                CoreR.string.service_mode_tproxy
                            } else {
                                CoreR.string.service_mode_vpn
                            }
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                if (profileName.isNotBlank()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResource(CoreR.string.xr_spatial_current_node),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = profileName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(CoreR.string.traffic_up_format, AppUtils.formatBytes(txRate)))
                        Text(stringResource(CoreR.string.traffic_down_format, AppUtils.formatBytes(rxRate)))
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                Button(
                    onClick = onToggle,
                    enabled = canToggle,
                    modifier = Modifier.fillMaxWidth().height(64.dp),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Text(
                        text = stringResource(
                            when {
                                connected -> CoreR.string.disconnect
                                transitioning -> CoreR.string.cancel
                                else -> CoreR.string.connect
                            }
                        ),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
