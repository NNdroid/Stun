package app.fjj.stun.car

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import app.fjj.stun.car.databinding.ActivityCarMainBinding
import app.fjj.stun.core.R as CoreR
import app.fjj.stun.platform.DeviceOperation
import app.fjj.stun.remote.BluetoothSyncManager
import app.fjj.stun.repo.Profile
import app.fjj.stun.repo.ProfileManager
import app.fjj.stun.repo.SettingsManager
import app.fjj.stun.repo.StunLogger
import app.fjj.stun.repo.StunRepository
import app.fjj.stun.repo.VpnState
import app.fjj.stun.service.VpnConfigBuilder
import app.fjj.stun.service.VpnControls
import app.fjj.stun.util.AppUtils
import app.fjj.stun.util.CrashHandler
import app.fjj.stun.util.GridSpans
import app.fjj.stun.util.PingResults
import app.fjj.stun.util.RootShell
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import app.fjj.stun.ui.UserFeedback

class CarMainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityCarMainBinding
    private lateinit var adapter: ProfileAdapterCar
    private var isVpnRunning = false
    private var isVpnTransitioning = false
    private var hasRootForTProxy = false
    private var lastEngineError: String? = null
    private var cachedProfiles: List<Profile> = emptyList()

    private fun localRuntime() = CarDeviceRuntime.localHost(
        isAutomotive = packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_AUTOMOTIVE),
        isRooted = hasRootForTProxy
    )

    private val vpnLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            checkAndRequestNotificationPermission()
        } else {
            UserFeedback.error(this@CarMainActivity, binding.root,
                    getString(CoreR.string.vpn_permission_denied))
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startSelectedService()
        } else {
            UserFeedback.error(this@CarMainActivity, binding.root,
                    getString(CoreR.string.notification_permission_required))
        }
    }

    /**
     * Android 12+ gates RFCOMM server creation behind the runtime BLUETOOTH_CONNECT grant, so the
     * Bluetooth sync server can only come up after this returns. See [startBluetoothSyncServer].
     */
    private val btConnectPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            BluetoothSyncManager.startServer(this)
        } else {
            StunLogger.w("CarMainActivity", "BLUETOOTH_CONNECT denied; phone-to-car Bluetooth sync disabled")
        }
        updateBtBadge()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCarMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupRecyclerView()
        setupListeners()
        observeData()
        loadProfiles()
        startBluetoothSyncServer(prompt = true)
        updateBtBadge()
    }

    override fun onResume() {
        super.onResume()
        loadProfiles()
        startBluetoothSyncServer(prompt = false)
        updateBtBadge()
    }

    /** BT 徽标反映服务器真实状态（原来硬编码 "ON"，BT 被拒/没开时也在撒谎）。 */
    private fun updateBtBadge() {
        val on = BluetoothSyncManager.isRunning()
        binding.tvBtStatusBadge.text = getString(
            if (on) CoreR.string.car_bt_sync_on else CoreR.string.car_bt_sync_off
        )
        binding.tvBtStatusBadge.alpha = if (on) 1f else 0.5f
    }

    /**
     * Starts the Bluetooth sync server, prompting for BLUETOOTH_CONNECT first when it has not been
     * granted yet. The framework reads the local adapter address while creating the RFCOMM server
     * socket, which throws SecurityException on API 31+ without the runtime grant.
     */
    private fun startBluetoothSyncServer(prompt: Boolean = true) {
        if (!packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_AUTOMOTIVE)) {
            // The phone build is an Android Auto projection client, not the car-side target.
            updateBtBadge()
            return
        }
        if (BluetoothSyncManager.hasBluetoothConnectPermission(this)) {
            BluetoothSyncManager.startServer(this)
        } else if (prompt && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            btConnectPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
        }
    }

    private fun setupRecyclerView() {
        adapter = ProfileAdapterCar(
            onProfileClick = { profile ->
                if (!CarDeviceRuntime.supports(localRuntime(), DeviceOperation.SELECT_PROFILE)) {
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

        // 车机横屏很宽（常见 1280dp 起），列表切成一行多列才不浪费横向空间。规则见 core 的 GridSpans。
        // ⚠️ 列数按 RecyclerView 自己的宽度算 —— 这个列表外面还包着 12dp padding 的卡片，
        // 按屏宽算会偏多。
        GridSpans.bind(binding.rvCarNodes)
        binding.rvCarNodes.adapter = adapter
    }

    private fun setupListeners() {
        binding.btnCarPower.setOnClickListener {
            handleStartStop()
        }

        binding.btnCarPingAll.setOnClickListener {
            pingAllNodes()
        }
    }

    private fun observeData() {
        ProfileManager.getProfilesLiveData(this).observe(this) { profiles ->
            cachedProfiles = profiles
            val selectedId = SettingsManager.getSelectedProfileId(this)
            applyProfiles(profiles, selectedId)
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
            updateVpnUi(state)
        }

        StunRepository.txRate.observe(this) { rate ->
            if (isVpnRunning) {
                binding.tvCarUpSpeed.text = getString(CoreR.string.traffic_up_format, AppUtils.formatBytes(rate))
            }
        }

        StunRepository.rxRate.observe(this) { rate ->
            if (isVpnRunning) {
                binding.tvCarDownSpeed.text = getString(CoreR.string.traffic_down_format, AppUtils.formatBytes(rate))
            }
        }

        StunRepository.engineError.observe(this) { msg ->
            val clean = msg?.takeIf { it.isNotBlank() }
            if (clean != null && clean != lastEngineError) {
                lastEngineError = clean
                Snackbar.make(binding.carRoot, clean, Snackbar.LENGTH_LONG).show()
            } else if (clean == null) {
                lastEngineError = null
            }
            if (StunRepository.vpnState.value == VpnState.ERROR) {
                binding.tvCarStatus.text = clean ?: lastEngineError ?: getString(CoreR.string.error_unknown)
            }
        }

        // Go 引擎 Panic：手机/TV 端都有弹窗，车机端不能只留在旧界面上
        StunRepository.crashEvent.observe(this) { crashLog ->
            if (!crashLog.isNullOrEmpty()) {
                showCrashDialog(crashLog)
                StunRepository.crashEvent.postValue(null)
            }
        }
    }

    private fun showCrashDialog(crashLog: String) {
        if (isFinishing || isDestroyed) return
        // 弹窗构造收口到 CrashHandler（core）。此前这里抄了一份：**没有复制也没有分享按钮**
        // （车机崩了日志完全出不来），字号还用 `textSize = 13f`（px 而非 sp）。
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
        binding.tvCarEmptyHint.visibility = if (profiles.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun loadProfiles() {
        lifecycleScope.launch(Dispatchers.IO) {
            val profiles = ProfileManager.getProfiles(this@CarMainActivity)
            val selectedId = SettingsManager.getSelectedProfileId(this@CarMainActivity)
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
                binding.btnCarPower.isEnabled = true
                binding.ivCarPowerIcon.setImageResource(CoreR.drawable.ic_pause)
                binding.tvCarPowerLabel.text = getString(CoreR.string.car_power_button_disconnect)
                binding.carStatusDot.backgroundTintList = android.content.res.ColorStateList.valueOf(getColor(CoreR.color.status_connected))
                binding.tvCarStatus.text = getString(CoreR.string.car_status_protected)
                binding.layoutCarTraffic.visibility = View.VISIBLE
            }
            VpnState.CONNECTING, VpnState.RECONNECTING -> {
                isVpnRunning = false
                isVpnTransitioning = true
                // Allow tapping the power button during CONNECTING/RECONNECTING to cancel a stalled attempt.
                binding.btnCarPower.isEnabled = true
                binding.ivCarPowerIcon.setImageResource(CoreR.drawable.ic_sync)
                binding.tvCarPowerLabel.text = getString(CoreR.string.cancel)
                binding.carStatusDot.backgroundTintList = android.content.res.ColorStateList.valueOf(getColor(CoreR.color.status_connecting))
                binding.tvCarStatus.text = getString(CoreR.string.main_connecting)
                binding.layoutCarTraffic.visibility = View.GONE
                resetTrafficLabels()
            }
            VpnState.ERROR -> {
                isVpnRunning = false
                isVpnTransitioning = false
                binding.btnCarPower.isEnabled = true
                binding.ivCarPowerIcon.setImageResource(CoreR.drawable.ic_play)
                binding.tvCarPowerLabel.text = getString(CoreR.string.car_power_button_connect)
                binding.carStatusDot.backgroundTintList = android.content.res.ColorStateList.valueOf(getColor(CoreR.color.status_disconnected))
                binding.tvCarStatus.text =
                    StunRepository.engineError.value?.takeIf { it.isNotBlank() }
                        ?: lastEngineError
                        ?: getString(CoreR.string.error_unknown)
                binding.layoutCarTraffic.visibility = View.GONE
                resetTrafficLabels()
            }
            else -> {
                isVpnRunning = false
                isVpnTransitioning = false
                binding.btnCarPower.isEnabled = true
                binding.ivCarPowerIcon.setImageResource(CoreR.drawable.ic_play)
                binding.tvCarPowerLabel.text = getString(CoreR.string.car_power_button_connect)
                binding.carStatusDot.backgroundTintList = android.content.res.ColorStateList.valueOf(getColor(CoreR.color.status_disconnected))
                binding.tvCarStatus.text = getString(CoreR.string.car_status_unprotected)
                binding.layoutCarTraffic.visibility = View.GONE
                resetTrafficLabels()
            }
        }
    }

    private fun resetTrafficLabels() {
        binding.tvCarUpSpeed.text = getString(CoreR.string.traffic_up_format, AppUtils.formatBytes(0))
        binding.tvCarDownSpeed.text = getString(CoreR.string.traffic_down_format, AppUtils.formatBytes(0))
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
            // RootShell may request superuser access; only do so after an explicit user action.
            lifecycleScope.launch {
                hasRootForTProxy = withContext(Dispatchers.IO) { RootShell.isRoot() }
                if (hasRootForTProxy) {
                    handleStartStop()
                } else {
                    UserFeedback.error(this@CarMainActivity, binding.root, getString(CoreR.string.error_root_required))
                }
            }
            return
        }
        if (!CarDeviceRuntime.supports(localRuntime(), operation)) {
            UserFeedback.error(this, binding.root, getString(CoreR.string.error_unknown))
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
        if (!CarDeviceRuntime.supports(localRuntime(), operation)) {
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
            val profiles = ProfileManager.getProfiles(this@CarMainActivity)
            if (profiles.isEmpty()) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@CarMainActivity, getString(CoreR.string.tv_select_node_hint), Toast.LENGTH_SHORT).show()
                }
                return@launch
            }

            withContext(Dispatchers.Main) {
                Toast.makeText(this@CarMainActivity, getString(CoreR.string.speed_test_started), Toast.LENGTH_SHORT).show()
                binding.btnCarPingAll.isEnabled = false
            }

            try {
                val reqArray = JSONArray()
                profiles.forEach { p ->
                    val configJson = VpnConfigBuilder.buildMySshConfig(this@CarMainActivity, p)
                    reqArray.put(JSONObject().put("id", p.id).put("config", JSONObject(configJson)))
                }
                val jsonResStr = StunRepository.proxy.pingNodes(reqArray.toString(), "http://cp.cloudflare.com/generate_204", 8000L)
                val results = PingResults.parse(this@CarMainActivity, jsonResStr)

                withContext(Dispatchers.Main) {
                    // 批量回填：整轮测速只刷一次。原来是逐个 updateDelay ⇒ N 个节点触发
                    // N 次 notifyDataSetChanged，节点多时在大屏上肉眼可见地卡。
                    val filled = profiles.associate { p ->
                        p.id to (results[p.id] ?: getString(CoreR.string.latency_network_error))
                    }
                    StunRepository.updateNodeDelays(filled)
                    adapter.updateDelays(filled)
                    Toast.makeText(this@CarMainActivity, getString(CoreR.string.speed_test_completed), Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                withContext(Dispatchers.Main) {
                    UserFeedback.error(this@CarMainActivity, binding.root,
                    getString(CoreR.string.speed_test_error, e.message))
                }
            } finally {
                withContext(Dispatchers.Main) {
                    if (!(isFinishing || isDestroyed)) {
                        binding.btnCarPingAll.isEnabled = true
                    }
                }
            }
        }
    }
}

