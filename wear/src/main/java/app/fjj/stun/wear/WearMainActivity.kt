package app.fjj.stun.wear

import app.fjj.stun.service.VpnDisclosureManager

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.util.Base64
import android.view.View
import android.view.InputDevice
import android.view.MotionEvent
import android.widget.Toast
import android.widget.EditText
import java.io.ByteArrayOutputStream
import java.util.UUID
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import app.fjj.stun.core.R as CoreR
import app.fjj.stun.platform.DeviceOperation
import app.fjj.stun.repo.Profile
import app.fjj.stun.repo.ProfileManager
import app.fjj.stun.repo.SettingsManager
import app.fjj.stun.repo.StunRepository
import app.fjj.stun.repo.VpnState
import app.fjj.stun.service.MyTransparentProxyService
import app.fjj.stun.service.MyVpnService
import app.fjj.stun.util.AppUtils
import app.fjj.stun.util.CrashHandler
import app.fjj.stun.util.ProfileTransferCodec
import app.fjj.stun.util.RootShell
import app.fjj.stun.util.ShareCryptoUtils
import app.fjj.stun.wear.databinding.ActivityWearMainBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.fjj.stun.ui.UserFeedback

class WearMainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityWearMainBinding
    private lateinit var adapter: ProfileAdapterWear
    private var isVpnRunning = false
    private var isVpnTransitioning = false
    private var hasRootForTProxy = false

    private val profileImportLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            lifecycleScope.launch(Dispatchers.IO) {
                runCatching {
                    contentResolver.openInputStream(uri)?.use { input ->
                        readBoundedText(input, ProfileTransferCodec.MAX_TRANSFER_JSON_BYTES * 2)
                    } ?: throw IllegalArgumentException("Unable to open selected file")
                }.onSuccess { text ->
                    withContext(Dispatchers.Main) { handleImportText(text) }
                }.onFailure { error ->
                    withContext(Dispatchers.Main) { showImportError(error) }
                }
            }
        }
    }

    private val vpnLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            checkAndRequestNotificationPermission()
        } else {
            UserFeedback.error(this, binding.root,
                    getString(CoreR.string.vpn_permission_denied))
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startSelectedService()
        } else {
            UserFeedback.error(this, binding.root,
                    getString(CoreR.string.notification_permission_required))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityWearMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupRoundScreenInsets()
        setupRotaryInput()
        setupRecyclerView()
        setupListeners()
        observeData()
        loadProfiles()
        handleIncomingIntent(intent)
        handleTileAction(intent)
    }

    override fun onResume() {
        super.onResume()
        loadProfiles()
    }

    /**
     * Circular Wear OS displays clip corners of linear content near the top/bottom edges.
     * Apply proportional chin/bezel insets only on round screens while preserving square watch geometry.
     */
    private fun setupRoundScreenInsets() {
        if (!resources.configuration.isScreenRound) return
        val insetPx = (minOf(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels) * 0.14f).toInt()
        binding.wearScroll.getChildAt(0)?.let { inner ->
            inner.setPadding(insetPx, insetPx, insetPx, insetPx)
        }
    }

    /**
     * Wear rotary crowns send SOURCE_ROTARY_ENCODER scroll events rather than touch gestures.
     * Route them to the single parent scroller so the nested, non-scrolling node list remains usable.
     */
    private fun setupRotaryInput() {
        val rotaryListener = View.OnGenericMotionListener { _, event ->
            if (event.action == MotionEvent.ACTION_SCROLL &&
                event.isFromSource(InputDevice.SOURCE_ROTARY_ENCODER)
            ) {
                val pixels = (-event.getAxisValue(MotionEvent.AXIS_SCROLL) *
                    48f * resources.displayMetrics.density).toInt()
                if (pixels != 0) binding.wearScroll.scrollBy(0, pixels)
                true
            } else {
                false
            }
        }
        binding.wearScroll.setOnGenericMotionListener(rotaryListener)
        binding.rvWearNodes.setOnGenericMotionListener(rotaryListener)
    }

    private fun setupRecyclerView() {
        adapter = ProfileAdapterWear(
            onProfileClick = { profile ->
                when {
                    !WearDeviceRuntime.supports(DeviceOperation.SELECT_PROFILE) ->
                        UserFeedback.error(this, binding.root, getString(CoreR.string.error_unknown))
                    isVpnTransitioning ->
                        Toast.makeText(this, getString(CoreR.string.main_profile_switch_disabled), Toast.LENGTH_SHORT).show()
                    // 与 TV 对齐：连接中点别的节点 → 确认后「切换 + 重连」
                    isVpnRunning && profile.id != SettingsManager.getSelectedProfileId(this) ->
                        confirmSwitchProfile(profile)
                    else -> {
                        SettingsManager.setSelectedProfileId(this, profile.id)
                        loadProfiles()
                        Toast.makeText(this, getString(CoreR.string.main_selected, profile.name), Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )

        binding.rvWearNodes.layoutManager = LinearLayoutManager(this)
        binding.rvWearNodes.adapter = adapter
    }

    private fun confirmSwitchProfile(profile: app.fjj.stun.repo.Profile) {
        if (isFinishing || isDestroyed) return
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(getString(CoreR.string.tv_switch_confirm_title))
            .setMessage(getString(CoreR.string.tv_switch_confirm_message, profile.name))
            .setPositiveButton(CoreR.string.ok) { _, _ ->
                stopVpnService()
                lifecycleScope.launch(Dispatchers.Main) {
                    awaitDisconnectedThenStart(profile.id)
                }
            }
            .setNegativeButton(CoreR.string.cancel, null)
            .show()
    }

    private suspend fun awaitDisconnectedThenStart(profileId: String) {
        kotlinx.coroutines.delay(600L)
        var waitedMs = 0L
        while ((StunRepository.vpnState.value ?: VpnState.DISCONNECTED) != VpnState.DISCONNECTED) {
            if (waitedMs >= 3_000L) break
            kotlinx.coroutines.delay(100L)
            waitedMs += 100L
        }
        SettingsManager.setSelectedProfileId(this, profileId)
        startSelectedService()
    }

    private fun setupListeners() {
        binding.btnWearPower.setOnClickListener {
            handleStartStop()
        }
        binding.btnWearImport.setOnClickListener {
            if (WearDeviceRuntime.supports(DeviceOperation.IMPORT_PROFILE)) {
                profileImportLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
            } else {
                UserFeedback.error(this, binding.root, getString(CoreR.string.error_unknown))
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
        handleTileAction(intent)
    }

    companion object {
        const val EXTRA_TILE_ACTION = "app.fjj.stun.wear.extra.TILE_ACTION"
        const val ACTION_TOGGLE_VPN = "toggle_vpn"
    }

    private fun handleTileAction(intent: Intent?) {
        if (intent?.getStringExtra(EXTRA_TILE_ACTION) != ACTION_TOGGLE_VPN) return
        intent.removeExtra(EXTRA_TILE_ACTION)
        // Reuse the same consent, notification-permission, and service transition path as the
        // on-screen power control. A tile tap must never bypass VpnService consent.
        binding.root.post { handleStartStop() }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val payload = when (intent.action) {
            Intent.ACTION_SEND -> intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
            Intent.ACTION_VIEW -> intent.data
                ?.takeIf { it.scheme.equals("stun", ignoreCase = true) }
                ?.schemeSpecificPart
                ?.removePrefix("//")
            else -> null
        }?.takeIf { it.isNotBlank() } ?: return
        handleImportText(payload)
    }

    private fun handleImportText(raw: String) {
        val text = raw.trim().removePrefix("\uFEFF")
        val payload = when {
            text.startsWith("stun://", ignoreCase = true) -> text.substring(7)
            text.startsWith("stun:", ignoreCase = true) -> text.substring(5).removePrefix("//")
            else -> text
        }.trim()

        try {
            require(payload.isNotEmpty()) { "Empty import payload" }
            require(payload.length <= ProfileTransferCodec.MAX_TRANSFER_JSON_BYTES * 2) {
                "Import payload exceeds the supported size limit"
            }
            if (ShareCryptoUtils.isEncryptedPayload(payload)) {
                showImportPinDialog(payload)
                return
            }

            val json = if (payload.startsWith("{") || payload.startsWith("[")) {
                payload.also {
                    require(it.toByteArray(Charsets.UTF_8).size <= ProfileTransferCodec.MAX_TRANSFER_JSON_BYTES) {
                        "Profile transfer exceeds the 4 MiB limit"
                    }
                }
            } else {
                val decoded = Base64.decode(payload.filterNot { it.isWhitespace() }, Base64.DEFAULT)
                require(decoded.size <= ProfileTransferCodec.MAX_TRANSFER_JSON_BYTES) {
                    "Profile transfer exceeds the 4 MiB limit"
                }
                String(decoded, Charsets.UTF_8)
            }
            importProfilesFromJson(json)
        } catch (error: Exception) {
            showImportError(error)
        }
    }

    private fun showImportPinDialog(encryptedPayload: String) {
        val pinInput = EditText(this).apply {
            hint = getString(CoreR.string.pin_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            isSingleLine = true
        }
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(CoreR.string.enter_pin_title)
            .setView(pinInput)
            .setNegativeButton(CoreR.string.cancel, null)
            .setPositiveButton(CoreR.string.ok) { _, _ ->
                val pin = pinInput.text?.toString().orEmpty()
                if (pin.isBlank()) {
                    Toast.makeText(this, getString(CoreR.string.error_pin_empty), Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                lifecycleScope.launch(Dispatchers.Default) {
                    val decrypted = ShareCryptoUtils.decrypt(encryptedPayload, pin)
                    withContext(Dispatchers.Main) {
                        if (decrypted == null) {
                            Toast.makeText(this@WearMainActivity, getString(CoreR.string.error_invalid_pin), Toast.LENGTH_LONG).show()
                        } else {
                            importProfilesFromJson(decrypted)
                        }
                    }
                }
            }
            .show()
    }

    private fun importProfilesFromJson(json: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching {
                val profiles = ProfileTransferCodec.decodeProfiles(applicationContext, json)
                require(profiles.isNotEmpty()) { "No profiles found in the selected data" }
                if (profiles.any { it.sshAddr.isBlank() }) {
                    ProfileManager.addProfiles(applicationContext, emptyList())
                    throw IllegalArgumentException("Imported profile is missing its server address")
                }

                val existing = ProfileManager.getProfiles(applicationContext)
                    .map { it.name to it.sshAddr }
                    .toMutableSet()
                val imported = profiles.filter { existing.add(it.name to it.sshAddr) }
                ProfileManager.addProfiles(
                    applicationContext,
                    imported.map { it.copy(id = UUID.randomUUID().toString()) }
                )
                if (SettingsManager.getSelectedProfileId(applicationContext) == null) {
                    (imported.firstOrNull() ?: ProfileManager.getProfiles(applicationContext).firstOrNull())?.let {
                        SettingsManager.setSelectedProfileId(applicationContext, it.id)
                    }
                }
                imported.size
            }.onSuccess { count ->
                withContext(Dispatchers.Main) {
                    loadProfiles()
                    val message = if (count == 0) {
                        getString(CoreR.string.profile_already_exists)
                    } else {
                        getString(CoreR.string.profiles_imported_count, count)
                    }
                    Toast.makeText(this@WearMainActivity, message, Toast.LENGTH_LONG).show()
                }
            }.onFailure { error ->
                withContext(Dispatchers.Main) { showImportError(error) }
            }
        }
    }

    private fun showImportError(error: Throwable) {
        android.util.Log.e("WearImport", "Profile import failed", error)
        Toast.makeText(
            this,
            getString(
                CoreR.string.import_failed,
                getString(CoreR.string.wear_import_invalid_payload)
            ),
            Toast.LENGTH_LONG
        ).show()
    }

    private fun readBoundedText(input: java.io.InputStream, maxBytes: Int): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            require(total <= maxBytes) { "Selected file exceeds the ${maxBytes / (1024 * 1024)} MiB import limit" }
            output.write(buffer, 0, count)
        }
        return String(output.toByteArray(), Charsets.UTF_8)
    }

    private var lastEngineError: String? = null
    private var cachedProfiles: List<Profile> = emptyList()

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

        StunRepository.vpnState.observe(this) { state ->
            updateVpnUi(state)
        }

        StunRepository.txRate.observe(this) { rate ->
            val rx = StunRepository.rxRate.value ?: 0L
            if (isVpnRunning) {
                binding.tvWearSpeed.text = "▲ ${AppUtils.formatBytes(rate)}  ▼ ${AppUtils.formatBytes(rx)}"
            }
        }

        StunRepository.rxRate.observe(this) { rate ->
            val tx = StunRepository.txRate.value ?: 0L
            if (isVpnRunning) {
                binding.tvWearSpeed.text = "▲ ${AppUtils.formatBytes(tx)}  ▼ ${AppUtils.formatBytes(rate)}"
            }
        }

        StunRepository.engineError.observe(this) { msg ->
            val clean = msg?.takeIf { it.isNotBlank() }
            // 只在值变化时提示，避免引擎刷错误时连环 Toast
            if (clean != null && clean != lastEngineError) {
                Toast.makeText(this, clean, Toast.LENGTH_LONG).show()
                lastEngineError = clean
            } else if (clean == null) {
                lastEngineError = null
            }
            if (StunRepository.vpnState.value == VpnState.ERROR) {
                binding.tvWearStatus.text = clean ?: lastEngineError ?: getString(CoreR.string.wear_tile_error)
            }
        }

        // Go 引擎 Panic：手机/TV 端都有弹窗，表盘上不能悄无声息
        StunRepository.crashEvent.observe(this) { crashLog ->
            if (!crashLog.isNullOrEmpty()) {
                showCrashDialog(crashLog)
                StunRepository.crashEvent.postValue(null)
            }
        }
    }

    private fun showCrashDialog(crashLog: String) {
        if (isFinishing || isDestroyed) return
        // 弹窗构造收口到 CrashHandler（core）。此前这里抄了一份，且比别端少一样东西：
        // **连"文本可选中"都没有**，加上没有复制/分享按钮 —— 手表上崩溃日志完全无法导出。
        // 字号同样误用 `textSize = 11f`（px 而非 sp）。
        CrashHandler.showCrashDialog(
            this,
            crashLog,
            CrashHandler.CrashDialogStyle(
                titleRes = CoreR.string.crash_dialog_title,
                // 手表屏幕小：字号更小、留白更少
                textSizeSp = 11f,
                horizontalPaddingDp = 12,
                verticalPaddingDp = 8,
                feedbackAnchor = binding.root,
            ),
        )
    }

    private fun applyProfiles(profiles: List<Profile>, selectedId: String?) {
        adapter.updateProfiles(profiles, selectedId)
        val selectedName = profiles.firstOrNull { it.id == selectedId }?.name
        binding.tvWearCurrentNode.text = selectedName?.let {
            getString(CoreR.string.wear_current_node_format, it)
        }.orEmpty()
        binding.tvWearCurrentNode.visibility =
            if (selectedName.isNullOrBlank()) View.GONE else View.VISIBLE
        // 空列表提示：手表没有添加节点的入口，必须告诉用户去手机端推送
        binding.tvWearEmptyHint.visibility = if (profiles.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun loadProfiles() {
        lifecycleScope.launch(Dispatchers.IO) {
            val profiles = ProfileManager.getProfiles(this@WearMainActivity)
            val selectedId = SettingsManager.getSelectedProfileId(this@WearMainActivity)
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
                binding.btnWearPower.isEnabled = true
                binding.ivWearPowerIcon.setImageResource(CoreR.drawable.ic_pause)
                binding.wearStatusDot.backgroundTintList =
                    android.content.res.ColorStateList.valueOf(getColor(CoreR.color.status_connected))
                binding.tvWearStatus.text = getString(CoreR.string.main_connected)
            }
            VpnState.CONNECTING, VpnState.RECONNECTING -> {
                isVpnRunning = false
                isVpnTransitioning = true
                // 连接中按钮 = 取消连接（TV 同一语义）：禁用会让卡死的重连无处可逃
                binding.btnWearPower.isEnabled = true
                binding.ivWearPowerIcon.setImageResource(CoreR.drawable.ic_sync)
                binding.wearStatusDot.backgroundTintList =
                    android.content.res.ColorStateList.valueOf(getColor(CoreR.color.status_connecting))
                binding.tvWearStatus.text = getString(CoreR.string.main_connecting)
            }
            VpnState.ERROR -> {
                // 引擎报错要与「正常断开」区分：直接把原因顶到状态行
                isVpnRunning = false
                isVpnTransitioning = false
                binding.btnWearPower.isEnabled = true
                binding.ivWearPowerIcon.setImageResource(CoreR.drawable.ic_play)
                binding.wearStatusDot.backgroundTintList =
                    android.content.res.ColorStateList.valueOf(getColor(CoreR.color.status_disconnected))
                binding.tvWearStatus.text =
                    StunRepository.engineError.value?.takeIf { it.isNotBlank() } ?: getString(CoreR.string.wear_tile_error)
                binding.tvWearSpeed.text = ""
            }
            else -> {
                isVpnRunning = false
                isVpnTransitioning = false
                binding.btnWearPower.isEnabled = true
                binding.ivWearPowerIcon.setImageResource(CoreR.drawable.ic_play)
                binding.wearStatusDot.backgroundTintList =
                    android.content.res.ColorStateList.valueOf(getColor(CoreR.color.status_disconnected))
                binding.tvWearStatus.text = getString(CoreR.string.main_disconnected)
                // 断开后清掉上一轮会话的残留速率（观察者只在 isVpnRunning 时写）
                binding.tvWearSpeed.text = ""
            }
        }
    }

    private fun handleStartStop() {
        val currentState = StunRepository.vpnState.value ?: VpnState.DISCONNECTED
        val operation = if (
            currentState == VpnState.CONNECTED ||
            currentState == VpnState.CONNECTING ||
            currentState == VpnState.RECONNECTING
        ) {
            DeviceOperation.STOP_ACTIVE_SERVICE
        } else if (SettingsManager.getServiceMode(this) == SettingsManager.SERVICE_MODE_TPROXY) {
            DeviceOperation.START_TPROXY
        } else {
            DeviceOperation.START_VPN
        }
        val isActive = currentState == VpnState.CONNECTED ||
            currentState == VpnState.CONNECTING || currentState == VpnState.RECONNECTING
        if (!isActive &&
            SettingsManager.getServiceMode(this) == SettingsManager.SERVICE_MODE_TPROXY &&
            !hasRootForTProxy
        ) {
            // su may show a superuser prompt; request it only after an explicit power/tile action.
            lifecycleScope.launch {
                hasRootForTProxy = withContext(Dispatchers.IO) { RootShell.isRoot() }
                if (hasRootForTProxy) {
                    handleStartStop()
                } else {
                    UserFeedback.error(this@WearMainActivity, binding.root, getString(CoreR.string.error_root_required))
                }
            }
            return
        }
        if (!WearDeviceRuntime.supports(operation, isRooted = hasRootForTProxy)) {
            UserFeedback.error(this, binding.root, getString(CoreR.string.error_unknown))
            return
        }
        when (currentState) {
            VpnState.CONNECTED -> stopVpnService()
            // 连接中再按 = 取消连接（此前按钮被禁用，卡死的重连无处可逃）
            VpnState.CONNECTING, VpnState.RECONNECTING -> stopVpnService()
            else -> checkAndRequestNotificationPermission()
        }
    }

    private fun checkAndRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        startSelectedService()
    }

    private fun startSelectedService() {
        val operation = if (SettingsManager.getServiceMode(this) == SettingsManager.SERVICE_MODE_TPROXY) {
            DeviceOperation.START_TPROXY
        } else {
            DeviceOperation.START_VPN
        }
        if (!WearDeviceRuntime.supports(operation, isRooted = hasRootForTProxy)) {
            UserFeedback.error(
                this,
                binding.root,
                getString(if (operation == DeviceOperation.START_TPROXY) CoreR.string.error_root_required else CoreR.string.error_unknown)
            )
            return
        }
        // 没选节点就拉服务只会空转重连（首跑点了电源没反应的根因）
        if (SettingsManager.getSelectedProfileId(this) == null) {
            Toast.makeText(this, getString(CoreR.string.tv_select_node_hint), Toast.LENGTH_SHORT).show()
            return
        }
        val mode = SettingsManager.getServiceMode(this)
        if (mode == SettingsManager.SERVICE_MODE_TPROXY) {
            val intent = Intent(this, MyTransparentProxyService::class.java).apply { action = MyTransparentProxyService.ACTION_START }
            ContextCompat.startForegroundService(this, intent)
        } else {
            VpnDisclosureManager.showIfRequired(this, onAccepted = {
                val intent = VpnService.prepare(this)
                if (intent != null) {
                    vpnLauncher.launch(intent)
                } else {
                    val vpnIntent = Intent(this, MyVpnService::class.java).apply { action = MyVpnService.ACTION_START }
                    ContextCompat.startForegroundService(this, vpnIntent)
                }
            })
        }
    }

    private fun stopVpnService() {
        val mode = SettingsManager.getServiceMode(this)
        val isTProxy = mode == SettingsManager.SERVICE_MODE_TPROXY
        val intentClass = if (isTProxy) {
            MyTransparentProxyService::class.java
        } else {
            MyVpnService::class.java
        }
        val action = if (isTProxy) MyTransparentProxyService.ACTION_STOP else MyVpnService.ACTION_STOP
        val intent = Intent(this, intentClass).apply { this.action = action }
        ContextCompat.startForegroundService(this, intent)
    }
}
