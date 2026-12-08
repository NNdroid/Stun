package app.fjj.stun.ui

import android.content.Context
import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.text.InputType
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.ArrayAdapter
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.fragment.app.viewModels
import app.fjj.stun.BuildConfig
import app.fjj.stun.backup.SettingsBackupSection
import app.fjj.stun.backup.SubscriptionBackupSection
import app.fjj.stun.backup.SubscriptionUsageBackupSection
import app.fjj.stun.R
import app.fjj.stun.core.R as CoreR
import app.fjj.stun.databinding.ActivitySettingsBinding
import app.fjj.stun.repo.SettingsManager
import app.fjj.stun.ui.viewmodel.SettingsState
import app.fjj.stun.ui.viewmodel.SettingsViewModel
import app.fjj.stun.util.ClipboardUtils
import app.fjj.stun.util.LauncherIconManager
import app.fjj.stun.util.revealAboveBottomPadding
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import java.text.SimpleDateFormat
import java.util.*

class SettingsFragment : Fragment(), GeoTagsPickerBottomSheet.OnTagsConfirmedListener {

    private var _binding: ActivitySettingsBinding? = null
    private val binding get() = _binding!!
    private val viewModel: SettingsViewModel by viewModels()

    private val webDavQrScanner = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.getStringExtra(app.fjj.stun.ui.qr.AnimatedQrScanActivity.EXTRA_QR_TEXT)
                ?.let(::handleWebDavQrPayload)
        }
    }
    
    private var globalFocusChangeListener: android.view.ViewTreeObserver.OnGlobalFocusChangeListener? = null
    private var initialFormSnapshot: String? = null
    private var isSaving = false
    private var imeVisible = false

    // Geo 标签选择器的回写目标；旋转后以 kind 兜底重解析到 binding 字段
    private var geoTagPickerTarget: com.google.android.material.textfield.TextInputEditText? = null

    // 桌面图标外观：id → (预览卡, 标签)。跟 _binding 同生命周期，onDestroyView 一并置空，
    // 别在视图销毁后留着引用（Fragment 可能比 Activity 活得久）。
    private var iconThemeChoices: Map<String, Pair<MaterialCardView, TextView>>? = null

    private val logLevels = arrayOf("DEBUG", "INFO", "WARN", "ERROR")
    private lateinit var serviceModes: Array<String>
    private lateinit var languageLabels: Array<String>
    private val languageValues = arrayOf("auto", "en", "zh", "zh-rTW", "de", "fr", "ja")
    private lateinit var mcpAuthLabels: Array<String>
    private val mcpAuthValues = arrayOf(
        SettingsManager.MCP_AUTH_MODE_NONE,
        SettingsManager.MCP_AUTH_MODE_API_KEY,
        SettingsManager.MCP_AUTH_MODE_BASIC,
        SettingsManager.MCP_AUTH_MODE_OAUTH
    )

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = ActivitySettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // :dbwebui 仅 debug 构建启用 —— release 整块隐藏（开关/端口/凭据都不暴露给正式包用户）；
        // 服务端 StunApp 与 DbWebServer 自身也按 BuildConfig.DEBUG 门控。
        binding.cardDbWebSection.isVisible = BuildConfig.DEBUG

        // Initialize resource-dependent arrays
        serviceModes = arrayOf(
            getString(CoreR.string.service_mode_vpn),
            getString(CoreR.string.service_mode_tproxy)
        )
        languageLabels = arrayOf(
            getString(CoreR.string.lang_auto),
            getString(CoreR.string.lang_en),
            getString(CoreR.string.lang_zh_cn),
            getString(CoreR.string.lang_zh_tw),
            getString(CoreR.string.lang_de),
            getString(CoreR.string.lang_fr),
            getString(CoreR.string.lang_ja)
        )
        mcpAuthLabels = arrayOf(
            getString(CoreR.string.mcp_auth_none),
            getString(CoreR.string.mcp_auth_api_key),
            getString(CoreR.string.mcp_auth_basic),
            getString(CoreR.string.mcp_auth_oauth)
        )
        setupAdapters()

        // Geo direct tags：点击放大镜图标弹出搜索多选器（与节点编辑页一致）
        binding.layoutGeositeDirect.setEndIconOnClickListener {
            openGeoTagPicker(GeoTagsPickerBottomSheet.TagKind.SITE, binding.etGeositeDirect)
        }
        binding.layoutGeoipDirect.setEndIconOnClickListener {
            openGeoTagPicker(GeoTagsPickerBottomSheet.TagKind.IP, binding.etGeoipDirect)
        }

        // WebDAV 云备份 / 同步
        binding.btnWebdavBackup.setOnClickListener { runWebDavPrimaryAction() }
        binding.btnWebdavRestore.setOnClickListener { pickAndRestoreWebDav() }
        binding.btnWebdavQrImport.setOnClickListener {
            webDavQrScanner.launch(Intent(requireContext(), app.fjj.stun.ui.qr.AnimatedQrScanActivity::class.java))
        }
        binding.btnWebdavQrExport.setOnClickListener { showWebDavQrExportOptions() }
        binding.switchWebdavAuto.setOnCheckedChangeListener { _, checked -> setWebDavAutoBackup(checked) }
        // 模式选完**立刻生效**：它决定定时任务的方向，也是主按钮的语义，
        // 不该等到点底栏"保存"才起作用（改完就走会让人以为没生效）。
        binding.spinnerWebdavSyncMode.setOnItemClickListener { _, _, position, _ -> onWebDavSyncModePicked(position) }
        // 同步范围同理：它是"备份内容包含什么"的语义，改完就该立刻落盘。
        // 节点行是禁用的（不可取消），永远不会触发监听。
        binding.cbWebdavSectionSettings.setOnCheckedChangeListener { _, _ -> saveWebDavSectionSelection() }
        binding.cbWebdavSectionSubscription.setOnCheckedChangeListener { _, _ -> saveWebDavSectionSelection() }
        binding.cbWebdavSectionSubscriptionUsage.setOnCheckedChangeListener { _, _ -> saveWebDavSectionSelection() }

        // 桌面图标外观：点哪个就切到哪个，点完立刻生效（不排队等底部「保存」）。
        iconThemeChoices = linkedMapOf(
            SettingsManager.ICON_THEME_DEFAULT to (binding.cardIconThemeDefault to binding.tvIconThemeDefault),
            SettingsManager.ICON_THEME_AURORA to (binding.cardIconThemeAurora to binding.tvIconThemeAurora),
            SettingsManager.ICON_THEME_OCEAN to (binding.cardIconThemeOcean to binding.tvIconThemeOcean),
            SettingsManager.ICON_THEME_MINT to (binding.cardIconThemeMint to binding.tvIconThemeMint),
            SettingsManager.ICON_THEME_GRAPE to (binding.cardIconThemeGrape to binding.tvIconThemeGrape),
        )
        iconThemeChoices?.forEach { (id, choice) ->
            choice.first.setOnClickListener { applyIconTheme(id) }
        }
        applyIconThemeTint()

        binding.toolbar.setNavigationIcon(R.drawable.ic_back)
        binding.toolbar.setNavigationOnClickListener {
            confirmDiscardOrNavigateHome()
        }

        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = confirmDiscardOrNavigateHome()
        })

        val bottomBar = binding.btnSave.parent as View
        val initialBottomBarPaddingBottom = bottomBar.paddingBottom
        // 底栏现在是布局流内的兄弟节点（不再是 CoordinatorLayout 悬浮叠层），
        // 静止态不需要再为它预留高度 —— 旧实现写 bottomBar.height，等于在页面底部掏一块空白，
        // 而且一旦 insets 回调没跑到就会留下半途的中间值，把页面末尾压在按钮下面。
        // 这个间距只负责"页面底部呼吸"，并且与布局里 scroll_view 的 paddingBottom 同源，
        // 所以哪怕所有回调一次都没跑到，静止态的留白也是对的。
        val bottomBreathingRoom = resources.getDimensionPixelSize(R.dimen.bottom_scroll_breathing_room)

        // 键盘占多高就留多高 + 呼吸间距；收起（imeBottom <= 0）时回到布局兜底值。
        fun applyScrollBottomSpacing(imeBottom: Int) {
            val currentBinding = _binding ?: return
            val padding = if (imeBottom > 0) imeBottom + bottomBreathingRoom else bottomBreathingRoom
            currentBinding.scrollView.updatePadding(bottom = padding)
        }

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            imeVisible = insets.isVisible(WindowInsetsCompat.Type.ime()) && ime.bottom > 0
            
            v.updatePadding(left = systemBars.left, right = systemBars.right)
            _binding?.appBar?.updatePadding(top = systemBars.top)

            bottomBar.isVisible = !imeVisible
            bottomBar.updatePadding(bottom = initialBottomBarPaddingBottom + systemBars.bottom)
            // 打字时整块底栏让位给内容，只按键盘实际占用的高度留白。
            applyScrollBottomSpacing(if (imeVisible) ime.bottom else 0)
            if (imeVisible) {
                v.postDelayed({
                    activity?.currentFocus?.let { scrollToFocusedView(it) }
                }, 120)
            }
            
            insets
        }
        ViewCompat.requestApplyInsets(binding.root)

        setupResponsiveContentWidth()

        ViewCompat.setWindowInsetsAnimationCallback(
            binding.root,
            object : androidx.core.view.WindowInsetsAnimationCompat.Callback(DISPATCH_MODE_STOP) {
                override fun onEnd(animation: androidx.core.view.WindowInsetsAnimationCompat) {
                    super.onEnd(animation)
                    val b = _binding ?: return
                    // 收尾两个方向都要做：onProgress 在 imeNow <= 0 时会提前 return，
                    // 关键盘这一程它不会再写终值。少了这一步，paddingBottom 会停在半途的中间值上
                    // —— 这正是"关掉输入法后页面末尾被保存按钮压住"的直接成因。
                    val imeBottom = ViewCompat.getRootWindowInsets(b.root)
                        ?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
                    applyScrollBottomSpacing(imeBottom)
                    if (imeBottom > 0) {
                        activity?.currentFocus?.let { scrollToFocusedView(it) }
                    }
                }

                override fun onProgress(
                    insets: WindowInsetsCompat,
                    runningAnimations: MutableList<androidx.core.view.WindowInsetsAnimationCompat>
                ): WindowInsetsCompat {
                    // 键盘逐帧升降时，底部留白和"可视底边界"一起变，焦点框必须跟着被顶上去 ——
                    // setOnApplyWindowInsetsListener 的最终值要等动画结束才分发，
                    // 只靠 onEnd 补滚的话，整个弹出过程里输入框都压在键盘下面。
                    if (runningAnimations.none { it.typeMask and WindowInsetsCompat.Type.ime() != 0 }) {
                        return insets
                    }
                    val b = _binding ?: return insets
                    val imeNow = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
                    if (imeNow <= 0) return insets
                    b.scrollView.updatePadding(bottom = imeNow + bottomBreathingRoom)
                    activity?.currentFocus
                        ?.takeIf { isDescendantOf(it, b.scrollView) }
                        ?.let { revealAboveBottomPadding(b.scrollView, it, animate = false) }
                    return insets
                }
            }
        )

        globalFocusChangeListener = android.view.ViewTreeObserver.OnGlobalFocusChangeListener { _, newFocus ->
            val scroll = _binding?.scrollView ?: return@OnGlobalFocusChangeListener
            if (newFocus != null && isDescendantOf(newFocus, scroll)) {
                if (newFocus is TextInputEditText) configureImeNavigation(newFocus)
                scrollToFocusedView(newFocus)
            }
        }
        binding.scrollView.viewTreeObserver.addOnGlobalFocusChangeListener(globalFocusChangeListener)

        // 输入法走"窗口 resize"时 ScrollView 高度在获得焦点后才变，焦点那次滚动用的是旧高度。
        // 高度变化时补滚一次，字段才不会被键盘盖住。
        binding.scrollView.addOnLayoutChangeListener { _, _, t, _, b, _, ot, _, ob ->
            if ((b - t) != (ob - ot)) {
                activity?.currentFocus?.let {
                    val scroll = _binding?.scrollView ?: return@let
                    if (isDescendantOf(it, scroll)) scrollToFocusedView(it)
                }
            }
        }

        parentFragmentManager.setFragmentResultListener(
            AppFilterDialogFragment.REQUEST_KEY,
            viewLifecycleOwner
        ) { _, result ->
            val packages = result.getString(AppFilterDialogFragment.RESULT_PACKAGES).orEmpty()
            binding.etFilterApps.setText(packages)
            updateFilterSelectedCount(packages)
        }

        binding.btnManageFilterApps.setOnClickListener {
            val fragment = AppFilterDialogFragment.newInstance(binding.etFilterApps.text.toString())
            fragment.show(parentFragmentManager, "AppFilterDialog")
        }
        binding.etFilterApps.doAfterTextChanged {
            updateFilterSelectedCount(it?.toString().orEmpty())
        }
        binding.cardFilterAllow.setOnClickListener { selectFilterMode(allow = true) }
        binding.cardFilterDisallow.setOnClickListener { selectFilterMode(allow = false) }

        binding.btnUpdateNow.setOnClickListener {
            binding.btnUpdateNow.isEnabled = false
            binding.btnUpdateNow.text = getString(CoreR.string.updating)
            SettingsManager.updateGeoData(requireContext()) { error ->
                activity?.runOnUiThread {
                    val b = _binding ?: return@runOnUiThread
                    b.btnUpdateNow.isEnabled = true
                    b.btnUpdateNow.text = getString(CoreR.string.update_now)
                    if (error == null) {
                        updateLastUpdateText(SettingsManager.getLastUpdateTime(requireContext()))
                        Toast.makeText(requireContext(), getString(CoreR.string.geodata_success), Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(
                            requireContext(),
                            getString(CoreR.string.error_prefix, error.localizedMessage ?: getString(CoreR.string.error_unknown)),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }

        binding.switchMcpServer.setOnCheckedChangeListener { _, isChecked ->
            updateMcpControlsEnabled(isChecked)
        }

        binding.etMcpServerPort.doAfterTextChanged { findTextInputLayout(binding.etMcpServerPort)?.error = null }
        binding.etMcpAuthSecret.doAfterTextChanged { binding.layoutMcpAuthSecret.error = null }

        binding.switchDbWeb.setOnCheckedChangeListener { _, isChecked -> updateDbWebControlsEnabled(isChecked) }
        binding.etDbWebPort.doAfterTextChanged { findTextInputLayout(binding.etDbWebPort)?.error = null }
        binding.etDbWebUser.doAfterTextChanged { findTextInputLayout(binding.etDbWebUser)?.error = null }
        binding.etDbWebPass.doAfterTextChanged { binding.layoutDbWebPass.error = null }

        // 本地 SOCKS5 认证：输入清错；「重新生成」只填表单（Save 时才落盘，取消可无损放弃）
        binding.etSocks5AuthUser.doAfterTextChanged { findTextInputLayout(binding.etSocks5AuthUser)?.error = null }
        binding.etSocks5AuthPass.doAfterTextChanged { findTextInputLayout(binding.etSocks5AuthPass)?.error = null }
        binding.btnSocks5AuthRegen.setOnClickListener {
            val (user, pass) = SettingsManager.newSocks5CredentialPair()
            binding.etSocks5AuthUser.setText(user)
            binding.etSocks5AuthPass.setText(pass)
        }

        binding.btnCopyMcpConfig.setOnClickListener {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(CoreR.string.mcp_server_copy_config)
                .setItems(arrayOf("Codex (config.toml)", "Claude Code (.mcp.json)")) { _, which ->
                    val (label, config) = if (which == 0) {
                        "Codex MCP Config" to app.fjj.stun.remote.StunMcpServer.getCodexConfigToml(requireContext())
                    } else {
                        "Claude Code MCP Config" to app.fjj.stun.remote.StunMcpServer.getClaudeConfigJson(requireContext())
                    }
                    // 专用文案（不是通用 copy_success）：这里复制的不是普通文本，是配置片段
                    ClipboardUtils.copy(requireContext(), label, config, getString(CoreR.string.mcp_server_config_copied))
                }
                .show()
        }

        binding.btnCopyDbWebUrl.setOnClickListener {
            val url = app.fjj.stun.dbwebui.DbWebServer.getEffectiveUrl(requireContext())
            ClipboardUtils.copy(requireContext(), "db_web_url", url, getString(CoreR.string.db_web_url_copied))
        }

        binding.btnSave.setOnClickListener {
            saveSettings()
        }

        viewModel.settingsState.observe(viewLifecycleOwner) { state ->
            binding.spinnerServiceMode.setText(if (state.serviceMode == SettingsManager.SERVICE_MODE_TPROXY) 
                getString(CoreR.string.service_mode_tproxy) else getString(CoreR.string.service_mode_vpn), false)

            val langIndex = languageValues.indexOf(state.language)
            binding.spinnerLanguage.setText(if (langIndex >= 0) languageLabels[langIndex] else languageLabels[0], false)

            binding.spinnerLogLevel.setText(state.logLevel, false)
            binding.etRemoteDnsServer.setText(state.remoteDns)
            binding.etLocalDnsServer.setText(state.localDns)
            binding.rbUdpgwTun2proxy.isChecked = state.udpgwVersion != "badvpn"
            binding.rbUdpgwBadvpn.isChecked = state.udpgwVersion == "badvpn"
            applyUdpgwSelectionTint()
            binding.etUdpgwAddr.setText(state.udpgwAddr)
            binding.rbFilterAllow.isChecked = state.filterMode == 1
            binding.rbFilterDisallow.isChecked = state.filterMode != 1
            applyFilterSelectionTint()
            binding.etFilterApps.setText(state.filterApps)
            updateFilterSelectedCount(state.filterApps)
            binding.etGeositeUrl.setText(state.geositeUrl)
            binding.etGeoipUrl.setText(state.geoipUrl)
            binding.etUpdateInterval.setText(state.updateInterval.toString())
            binding.etUdpMaxSessions.setText(state.udpMaxSessions.toString())
            binding.etUdpIdleTimeout.setText(state.udpIdleTimeoutSec.toString())
            binding.etGeositeDirect.setText(state.geositeDirect)
            binding.etGeoipDirect.setText(state.geoipDirect)
            fillWebDavUi()
            binding.switchShowNotificationSpeed.isChecked = state.showNotificationSpeed

            binding.etMcpServerPort.setText(state.mcpServerPort.toString())
            binding.switchMcpServer.isChecked = state.mcpServerEnabled
            val authIndex = mcpAuthValues.indexOf(state.mcpAuthMode)
            binding.spinnerMcpAuthMode.setText(if (authIndex >= 0) mcpAuthLabels[authIndex] else mcpAuthLabels[0], false)
            updateMcpAuthSecretUI(state.mcpAuthMode, state.mcpAuthSecret)
            updateMcpControlsEnabled(state.mcpServerEnabled)

            updateMcpServerStatus()

            binding.etDbWebPort.setText(state.dbWebPort.toString())
            binding.etDbWebUser.setText(state.dbWebUser)
            binding.etDbWebPass.setText(state.dbWebPass)
            binding.switchDbWeb.isChecked = state.dbWebEnabled
            updateDbWebControlsEnabled(state.dbWebEnabled)
            updateDbWebStatus()

            binding.etSocks5AuthUser.setText(state.socks5AuthUser)
            binding.etSocks5AuthPass.setText(state.socks5AuthPass)

            updateLastUpdateText(state.lastUpdateTime)
            binding.root.post {
                if (_binding != null && isAdded) initialFormSnapshot = captureFormState()
            }
        }

        viewModel.loadSettings()
    }

    private fun setupResponsiveContentWidth() {
        val maxWidth = resources.getDimensionPixelSize(R.dimen.content_max_width)
        binding.scrollView.doOnLayout { scrollView ->
            val content = binding.scrollView.getChildAt(0) ?: return@doOnLayout
            val availableWidth = (scrollView.width - scrollView.paddingLeft - scrollView.paddingRight).coerceAtLeast(0)
            content.updateLayoutParams<FrameLayout.LayoutParams> {
                width = minOf(availableWidth, maxWidth)
                gravity = Gravity.CENTER_HORIZONTAL
            }
        }

        val bottomBar = binding.btnSave.parent as ViewGroup
        bottomBar.doOnLayout { bar ->
            val availableWidth = (bar.width - bar.paddingLeft - bar.paddingRight).coerceAtLeast(0)
            binding.btnSave.updateLayoutParams<FrameLayout.LayoutParams> {
                width = minOf(availableWidth, maxWidth)
                gravity = Gravity.CENTER_HORIZONTAL
            }
        }
    }

    private fun updateMcpAuthSecretUI(mode: Int, currentSecret: String? = null) {
        val context = context ?: return
        when (mode) {
            SettingsManager.MCP_AUTH_MODE_NONE -> {
                binding.layoutMcpAuthSecret.visibility = View.GONE
            }
            SettingsManager.MCP_AUTH_MODE_API_KEY -> {
                binding.layoutMcpAuthSecret.visibility = View.VISIBLE
                binding.layoutMcpAuthSecret.hint = getString(CoreR.string.mcp_auth_api_key)
                val secret = if (!currentSecret.isNullOrBlank()) currentSecret else SettingsManager.getMcpApiKey(context)
                binding.etMcpAuthSecret.setText(secret)
            }
            SettingsManager.MCP_AUTH_MODE_BASIC -> {
                binding.layoutMcpAuthSecret.visibility = View.VISIBLE
                binding.layoutMcpAuthSecret.hint = getString(CoreR.string.mcp_basic_password_hint)
                val secret = if (!currentSecret.isNullOrBlank()) currentSecret else SettingsManager.getMcpBasicPass(context)
                binding.etMcpAuthSecret.setText(secret)
            }
            SettingsManager.MCP_AUTH_MODE_OAUTH -> {
                binding.layoutMcpAuthSecret.visibility = View.VISIBLE
                binding.layoutMcpAuthSecret.hint = getString(CoreR.string.mcp_oauth_secret_hint)
                val secret = if (!currentSecret.isNullOrBlank()) currentSecret else SettingsManager.getMcpOAuthClientSecret(context)
                binding.etMcpAuthSecret.setText(secret)
            }
        }
    }

    private fun updateMcpControlsEnabled(enabled: Boolean) {
        binding.etMcpServerPort.isEnabled = enabled
        binding.spinnerMcpAuthMode.isEnabled = enabled
        binding.etMcpAuthSecret.isEnabled = enabled
    }

    private fun updateMcpServerStatus() {
        val server = app.fjj.stun.remote.StunMcpServer
        val running = server.isRunning()
        if (running) {
            binding.tvMcpServerStatus.text = getString(
                CoreR.string.mcp_server_running_format,
                server.getLocalIpAddress(),
                server.getPort()
            )
        } else {
            binding.tvMcpServerStatus.text = getString(CoreR.string.mcp_server_stopped)
        }
        binding.btnCopyMcpConfig.isEnabled = running
        applyStatusGlobeTint(binding.tvMcpServerStatus, running)
    }

    private fun updateDbWebControlsEnabled(enabled: Boolean) {
        binding.etDbWebPort.isEnabled = enabled
        binding.etDbWebUser.isEnabled = enabled
        binding.etDbWebPass.isEnabled = enabled
    }

    private fun updateDbWebStatus() {
        val server = app.fjj.stun.dbwebui.DbWebServer
        val running = server.isRunning()
        if (running) {
            binding.tvDbWebStatus.text = getString(CoreR.string.db_web_started, server.getEffectiveUrl(requireContext()))
        } else {
            binding.tvDbWebStatus.text = getString(CoreR.string.db_web_stopped)
        }
        binding.btnCopyDbWebUrl.isEnabled = running
        applyStatusGlobeTint(binding.tvDbWebStatus, running)
    }

    /**
     * MCP / 数据库 WebUI 状态条左侧的地球图标按运行状态换色。
     *
     * 运行中用「连接状态」那套既有语义色字面量（`connection_state_online` 绿）；
     * 未启动用主题的次级前景色（跟随动态取色，不写死）——「已停止」是正常状态，
     * 不该拿 `connection_state_offline` 那个红来报警。
     *
     * 布局里的 `android:drawableTint` 只是**上屏前的兜底**（按未启动处理）。运行时一律由这里
     * 覆盖；不覆盖的后果是白色地球在浅色主题上不可见 —— `ic_widget_globe` 的
     * fillColor 是 `@android:color/white`，自带 tint。
     */
    private fun applyStatusGlobeTint(tv: android.widget.TextView, running: Boolean) {
        val color = if (running) {
            ContextCompat.getColor(tv.context, R.color.connection_state_online)
        } else {
            MaterialColors.getColor(tv, com.google.android.material.R.attr.colorOnSurfaceVariant)
        }
        tv.setCompoundDrawableTintList(ColorStateList.valueOf(color))
    }

    private fun setupAdapters() {
        val context = requireContext()
        binding.spinnerServiceMode.setAdapter(ArrayAdapter(context, android.R.layout.simple_dropdown_item_1line, serviceModes))
        binding.spinnerLanguage.setAdapter(ArrayAdapter(context, android.R.layout.simple_dropdown_item_1line, languageLabels))
        binding.spinnerLogLevel.setAdapter(ArrayAdapter(context, android.R.layout.simple_dropdown_item_1line, logLevels))
        // UDP 网关实现：双选卡（点击行为在 setupUI 里挂）
        binding.cardUdpgwTun2proxy.setOnClickListener { selectUdpgw(tun2proxy = true) }
        binding.cardUdpgwBadvpn.setOnClickListener { selectUdpgw(tun2proxy = false) }
        binding.spinnerMcpAuthMode.setAdapter(ArrayAdapter(context, android.R.layout.simple_dropdown_item_1line, mcpAuthLabels))
        binding.spinnerMcpAuthMode.setOnItemClickListener { _, _, position, _ ->
            val mode = mcpAuthValues[position]
            updateMcpAuthSecretUI(mode)
        }
    }

    private fun selectFilterMode(allow: Boolean) {
        binding.rbFilterAllow.isChecked = allow
        binding.rbFilterDisallow.isChecked = !allow
        applyFilterSelectionTint()
    }

    /**
     * 分段选择卡的选中态配色：布局里两卡都是中性底色，谁被选中由这里染成
     * secondaryContainer（与卡片头部徽标同色系），标题文字随之换色。
     * 「应用分流」过滤模式与「UDP 网关实现」两处共用。
     * （四张卡里的说明文字已从布局删掉，所以不再需要 sub 参数。）
     */
    private fun tintSelectionCard(
        card: com.google.android.material.card.MaterialCardView,
        title: android.widget.TextView,
        selected: Boolean
    ) {
        val selBg = MaterialColors.getColor(card, com.google.android.material.R.attr.colorSecondaryContainer)
        val unselBg = MaterialColors.getColor(card, com.google.android.material.R.attr.colorSurfaceContainer)
        val selFg = MaterialColors.getColor(card, com.google.android.material.R.attr.colorOnSecondaryContainer)
        val unselFg = MaterialColors.getColor(card, com.google.android.material.R.attr.colorOnSurface)
        card.setCardBackgroundColor(if (selected) selBg else unselBg)
        title.setTextColor(if (selected) selFg else unselFg)
    }

    private fun applyFilterSelectionTint() {
        val allowSelected = binding.rbFilterAllow.isChecked
        tintSelectionCard(binding.cardFilterAllow, binding.tvFilterAllowTitle, allowSelected)
        tintSelectionCard(binding.cardFilterDisallow, binding.tvFilterDisallowTitle, !allowSelected)
    }

    private fun selectUdpgw(tun2proxy: Boolean) {
        binding.rbUdpgwTun2proxy.isChecked = tun2proxy
        binding.rbUdpgwBadvpn.isChecked = !tun2proxy
        applyUdpgwSelectionTint()
    }

    private fun applyUdpgwSelectionTint() {
        val tunSelected = binding.rbUdpgwTun2proxy.isChecked
        tintSelectionCard(binding.cardUdpgwTun2proxy, binding.tvUdpgwTun2proxyTitle, tunSelected)
        tintSelectionCard(binding.cardUdpgwBadvpn, binding.tvUdpgwBadvpnTitle, !tunSelected)
    }

    /**
     * 选中标签页里那一档外观。点选即生效，**不**走底部「保存」：它只改桌面启动入口，
     * 跟 VPN 配置无关，排队保存会让人以为「没点保存所以没生效」。
     *
     * 也不用动 initialFormSnapshot：MaterialCardView 既不是 CompoundButton 也不是 EditText，
     * captureFormState() 扫不到它，不会误报「有未保存的改动」。
     */
    private fun applyIconTheme(id: String) {
        val theme = LauncherIconManager.byId(id)
        LauncherIconManager.apply(requireContext(), theme.id)
        applyIconThemeTint()
        Toast.makeText(
            requireContext(),
            getString(CoreR.string.icon_theme_applied, getString(theme.labelRes)),
            Toast.LENGTH_SHORT
        ).show()
    }

    /**
     * 外观卡的选中态：选中卡描一道 colorSecondary 边框（与小节徽标同色系）、标签转为
     * colorOnSurface，其余卡退回中性底色 + 弱边框。
     *
     * 刻意不复用 tintSelectionCard() 的「整卡铺 secondaryContainer」——
     * 预览图本身就是彩色玻璃背景，铺一层半透明色块会把它糊掉，用户就分不清选了哪一档了。
     */
    private fun applyIconThemeTint() {
        val selectedId = SettingsManager.getIconTheme(requireContext())
        val strokePx = (2f * resources.displayMetrics.density).toInt()
        for ((id, choice) in iconThemeChoices.orEmpty()) {
            val (card, label) = choice
            val isSelected = id == selectedId
            card.strokeWidth = if (isSelected) strokePx else 0
            card.strokeColor = MaterialColors.getColor(
                card,
                if (isSelected) com.google.android.material.R.attr.colorSecondary
                else com.google.android.material.R.attr.colorOutlineVariant
            )
            label.setTextColor(MaterialColors.getColor(
                card,
                if (isSelected) com.google.android.material.R.attr.colorOnSurface
                else com.google.android.material.R.attr.colorOnSurfaceVariant
            ))
        }
    }

    private fun updateFilterSelectedCount(packages: String) {
        val count = packages.split(',').map { it.trim() }.count { it.isNotEmpty() }
        binding.tvFilterSelectedCount.text = getString(CoreR.string.selected_count, count)
    }

    private fun updateLastUpdateText(lastUpdate: Long) {
        if (lastUpdate > 0) {
            val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
            binding.tvLastUpdate.text = getString(CoreR.string.last_updated, sdf.format(Date(lastUpdate * 1000)))
        } else {
            binding.tvLastUpdate.text = getString(CoreR.string.last_updated, getString(CoreR.string.never))
        }
    }

    private fun saveSettings() {
        if (isSaving) return
        val serviceMode = if (binding.spinnerServiceMode.text.toString() == getString(CoreR.string.service_mode_tproxy)) 
            SettingsManager.SERVICE_MODE_TPROXY else SettingsManager.SERVICE_MODE_VPN

        val mcpAuthIndex = mcpAuthLabels.indexOf(binding.spinnerMcpAuthMode.text.toString())
        val mcpAuthMode = if (mcpAuthIndex >= 0) mcpAuthValues[mcpAuthIndex] else SettingsManager.MCP_AUTH_MODE_NONE
        val authSecret = binding.etMcpAuthSecret.text.toString().trim()

        val mcpEnabled = binding.switchMcpServer.isChecked
        val mcpPort = binding.etMcpServerPort.text.toString().toIntOrNull()
        if (mcpEnabled && (mcpPort == null || mcpPort !in 1..65535)) {
            findTextInputLayout(binding.etMcpServerPort)?.error = getString(CoreR.string.error_invalid_port)
            binding.etMcpServerPort.requestFocus()
            scrollToFocusedView(binding.etMcpServerPort)
            return
        }
        if (mcpEnabled && mcpAuthMode != SettingsManager.MCP_AUTH_MODE_NONE && authSecret.isBlank()) {
            binding.layoutMcpAuthSecret.error = getString(CoreR.string.error_field_required)
            binding.etMcpAuthSecret.requestFocus()
            scrollToFocusedView(binding.etMcpAuthSecret)
            return
        }

        val dbEnabled = binding.switchDbWeb.isChecked
        val dbPort = binding.etDbWebPort.text.toString().toIntOrNull()
        val dbUser = binding.etDbWebUser.text.toString().trim()
        val dbPass = binding.etDbWebPass.text.toString()
        if (dbEnabled && (dbPort == null || dbPort !in 1..65535)) {
            findTextInputLayout(binding.etDbWebPort)?.error = getString(CoreR.string.error_invalid_port)
            binding.etDbWebPort.requestFocus()
            scrollToFocusedView(binding.etDbWebPort)
            return
        }
        if (dbEnabled && dbUser.isBlank()) {
            findTextInputLayout(binding.etDbWebUser)?.error = getString(CoreR.string.error_field_required)
            binding.etDbWebUser.requestFocus()
            scrollToFocusedView(binding.etDbWebUser)
            return
        }

        // 本地 SOCKS5 认证：两项要么都空（= 关闭认证）要么都填。单边配置会被 myssh
        // 的 validateSocks5AuthConfig 拒绝启动 —— 用户看到的是"连不上"而不是"填错了"。
        val socks5AuthUser = binding.etSocks5AuthUser.text.toString().trim()
        val socks5AuthPass = binding.etSocks5AuthPass.text.toString()
        if (socks5AuthUser.isBlank() != socks5AuthPass.isBlank()) {
            val emptyEditor = if (socks5AuthUser.isBlank()) binding.etSocks5AuthUser else binding.etSocks5AuthPass
            findTextInputLayout(emptyEditor)?.error = getString(CoreR.string.socks5_auth_pair_required)
            emptyEditor.requestFocus()
            scrollToFocusedView(emptyEditor)
            return
        }

        // 空值当作 0（= 引擎默认），与 updateInterval 的处理一致；但越界必须在
        // 保存前拦住：myssh 的 validatePerformanceConfig 会让 proxy.start 直接失败，
        // 用户看到的是"连不上"而不是"填错了"。
        val udpMaxSessionsText = binding.etUdpMaxSessions.text.toString().trim()
        val udpMaxSessions = when {
            udpMaxSessionsText.isEmpty() -> SettingsManager.UDP_MAX_SESSIONS_MIN
            else -> udpMaxSessionsText.toIntOrNull()
        }
        if (udpMaxSessions == null || udpMaxSessions !in SettingsManager.UDP_MAX_SESSIONS_MIN..SettingsManager.UDP_MAX_SESSIONS_MAX) {
            findTextInputLayout(binding.etUdpMaxSessions)?.error = getString(CoreR.string.error_invalid_number)
            binding.etUdpMaxSessions.requestFocus()
            scrollToFocusedView(binding.etUdpMaxSessions)
            return
        }
        val udpIdleTimeoutText = binding.etUdpIdleTimeout.text.toString().trim()
        val udpIdleTimeoutSec = when {
            udpIdleTimeoutText.isEmpty() -> SettingsManager.UDP_IDLE_TIMEOUT_SEC_MIN
            else -> udpIdleTimeoutText.toIntOrNull()
        }
        if (udpIdleTimeoutSec == null || udpIdleTimeoutSec !in SettingsManager.UDP_IDLE_TIMEOUT_SEC_MIN..SettingsManager.UDP_IDLE_TIMEOUT_SEC_MAX) {
            findTextInputLayout(binding.etUdpIdleTimeout)?.error = getString(CoreR.string.error_invalid_number)
            binding.etUdpIdleTimeout.requestFocus()
            scrollToFocusedView(binding.etUdpIdleTimeout)
            return
        }

        val currentState = SettingsState(
            serviceMode = serviceMode,
            logLevel = binding.spinnerLogLevel.text.toString(),
            remoteDns = binding.etRemoteDnsServer.text.toString(),
            localDns = binding.etLocalDnsServer.text.toString(),
            udpgwVersion = if (binding.rbUdpgwBadvpn.isChecked) "badvpn" else "tun2proxy",
            udpgwAddr = binding.etUdpgwAddr.text.toString(),
            geositeUrl = binding.etGeositeUrl.text.toString(),
            geoipUrl = binding.etGeoipUrl.text.toString(),
            updateInterval = binding.etUpdateInterval.text.toString().toLongOrNull() ?: 0L,
            udpMaxSessions = udpMaxSessions,
            udpIdleTimeoutSec = udpIdleTimeoutSec,
            geositeDirect = binding.etGeositeDirect.text.toString(),
            geoipDirect = binding.etGeoipDirect.text.toString(),
            filterMode = if (binding.rbFilterAllow.isChecked) 1 else 0,
            filterApps = binding.etFilterApps.text.toString(),
            showNotificationSpeed = binding.switchShowNotificationSpeed.isChecked,
            mcpServerEnabled = mcpEnabled,
            mcpServerPort = mcpPort ?: SettingsManager.DEFAULT_MCP_SERVER_PORT,
            mcpAuthMode = mcpAuthMode,
            mcpAuthSecret = authSecret,
            dbWebEnabled = dbEnabled,
            dbWebPort = dbPort ?: SettingsManager.DEFAULT_DB_WEB_PORT,
            dbWebUser = dbUser,
            dbWebPass = dbPass,
            socks5AuthUser = socks5AuthUser,
            socks5AuthPass = socks5AuthPass
        )

        val langIndex = languageLabels.indexOf(binding.spinnerLanguage.text.toString())
        val newLang = languageValues.getOrElse(langIndex) { "auto" }
        val oldLang = SettingsManager.getLanguage(requireContext())

        isSaving = true
        binding.btnSave.isEnabled = false
        viewModel.saveSettings(currentState) saveResult@ { error ->
            val b = _binding ?: return@saveResult
            isSaving = false
            b.btnSave.isEnabled = true
            if (error != null) {
                Toast.makeText(
                    requireContext(),
                    getString(CoreR.string.error_prefix, error.localizedMessage ?: getString(CoreR.string.error_unknown)),
                    Toast.LENGTH_LONG
                ).show()
                return@saveResult
            }

            val server = app.fjj.stun.remote.StunMcpServer
            if (currentState.mcpServerEnabled) {
                server.restart(requireContext(), currentState.mcpServerPort)
            } else {
                server.stop()
            }
            updateMcpServerStatus()

            val dbServer = app.fjj.stun.dbwebui.DbWebServer
            if (currentState.dbWebEnabled) {
                dbServer.restart(requireContext(), currentState.dbWebPort)
            } else {
                dbServer.stop()
            }
            updateDbWebStatus()

            initialFormSnapshot = captureFormState()

            if (newLang != oldLang) {
                SettingsManager.saveLanguage(requireContext(), newLang)
                val localeTag = when (newLang) {
                    "en" -> "en"
                    "zh" -> "zh-CN"
                    "zh-rTW" -> "zh-TW"
                    "de" -> "de"
                    "fr" -> "fr"
                    "ja" -> "ja"
                    else -> ""
                }
                val appLocale = androidx.core.os.LocaleListCompat.forLanguageTags(localeTag)
                androidx.appcompat.app.AppCompatDelegate.setApplicationLocales(appLocale)
                // Launcher 快捷方式与小组件文案不由 AppCompat 管辖，需手动重注册
                app.fjj.stun.util.DynamicShortcutManager.updateShortcuts(requireContext())
                app.fjj.stun.widget.StunWidgets.refreshAll(requireContext())
            } else {
                Toast.makeText(requireContext(), getString(CoreR.string.settings_saved), Toast.LENGTH_SHORT).show()
                (requireActivity() as MainActivity).navigateToHome()
            }
        }
    }

    // ── WebDAV 云备份 ──

    /** 三档同步模式与显示名的映射 —— 只维护这一份，读回时按下标取，绝不靠比字符串。 */
    private fun webDavSyncModeValues() = listOf(
        app.fjj.stun.backup.WebDavSyncMode.UPLOAD to getString(CoreR.string.webdav_sync_upload),
        app.fjj.stun.backup.WebDavSyncMode.DOWNLOAD to getString(CoreR.string.webdav_sync_download),
        app.fjj.stun.backup.WebDavSyncMode.BOTH to getString(CoreR.string.webdav_sync_both),
    )

    private fun fillWebDavUi() {
        val ctx = requireContext().applicationContext
        binding.etWebdavUrl.setText(SettingsManager.getWebDavUrl(ctx))
        binding.etWebdavUser.setText(SettingsManager.getWebDavUser(ctx))
        binding.etWebdavPass.setText(SettingsManager.getWebDavPass(ctx))
        binding.etWebdavPin.setText(SettingsManager.getWebDavPin(ctx))
        binding.etWebdavInterval.setText(SettingsManager.getWebDavBackupIntervalHours(ctx).toString())
        binding.etWebdavPrefix.setText(SettingsManager.getWebDavPrefix(ctx))

        // 回填期间屏蔽监听 —— 覆盖**整个**卡片，不只是分区复选框：
        // 曾经只挡住分区复选框，而上面那行自动备份开关的赋值依然触发
        // setOnCheckedChangeListener → saveWebDavConfigIfComplete() →
        // captureWebDavSyncSections() 读到的还是**尚未回填**的三个复选框（XML 默认全未勾选）
        // ⇒ 每次打开设置页都把空选集落盘，用户上次保存的勾选当场被清 ——
        // 症状正是「同步内容勾选无法保存、重开回显默认」。回填绝不允许落盘。
        isLoadingWebDavSections = true
        try {
            binding.switchWebdavAuto.isChecked = SettingsManager.isWebDavAutoBackupEnabled(ctx)

            val sections = SettingsManager.getWebDavSyncSections(ctx)
            binding.cbWebdavSectionSettings.isChecked = SettingsBackupSection.id in sections
            binding.cbWebdavSectionSubscription.isChecked = SubscriptionBackupSection.id in sections
            binding.cbWebdavSectionSubscriptionUsage.isChecked = SubscriptionUsageBackupSection.id in sections
            // 节点行恒定勾选（不可取消）：它的状态是布局里写死的，这里显式补一遍，
            // 免得"从云端恢复了设置"之后被某个未设值的路径留成未勾选
            binding.cbWebdavSectionProfiles.isChecked = true
        } finally {
            isLoadingWebDavSections = false
        }

        val modes = webDavSyncModeValues()
        binding.spinnerWebdavSyncMode.setAdapter(
            ArrayAdapter(requireContext(), android.R.layout.simple_dropdown_item_1line, modes.map { it.second })
        )
        renderWebDavSyncMode(modes, SettingsManager.getWebDavSyncMode(ctx))
        updateWebDavLastText(ctx)
    }

    /** 把模式刷进下拉与主按钮文案 —— 两者必须一起变，否则"按钮名"和它实际干的活会打架。 */
    private fun renderWebDavSyncMode(
        modes: List<Pair<app.fjj.stun.backup.WebDavSyncMode, String>>,
        mode: app.fjj.stun.backup.WebDavSyncMode,
    ) {
        val index = modes.indexOfFirst { it.first == mode }.coerceAtLeast(0)
        binding.spinnerWebdavSyncMode.setText(modes[index].second, false)
        binding.btnWebdavBackup.text = getString(
            if (mode == app.fjj.stun.backup.WebDavSyncMode.UPLOAD) CoreR.string.webdav_backup_now
            else CoreR.string.webdav_sync_now
        )
    }

    private fun updateWebDavLastText(ctx: Context) {
        // 仅上传没有"同步"这个概念，硬套"上次同步"会让人以为多了个新东西；
        // 反过来仅下载从不上传，若共用"上次备份"它会永远停在很久以前，看着像坏了。
        val mode = SettingsManager.getWebDavSyncMode(ctx)
        val (time, labelRes) = if (mode == app.fjj.stun.backup.WebDavSyncMode.UPLOAD) {
            SettingsManager.getWebDavLastBackupTime(ctx) to CoreR.string.webdav_last
        } else {
            SettingsManager.getWebDavLastSyncTime(ctx) to CoreR.string.webdav_last_sync
        }
        binding.tvWebdavLast.text = if (time > 0) {
            getString(
                labelRes,
                java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
                    .format(java.util.Date(time))
            )
        } else {
            getString(labelRes, getString(CoreR.string.subscription_never_synced))
        }
    }

    private fun captureWebDavConfig(): app.fjj.stun.backup.WebDavBackupManager.Config {
        return app.fjj.stun.backup.WebDavBackupManager.Config(
            url = binding.etWebdavUrl.text.toString().trim(),
            user = binding.etWebdavUser.text.toString().trim(),
            pass = binding.etWebdavPass.text.toString(),
            pin = binding.etWebdavPin.text.toString().trim(),
            prefix = binding.etWebdavPrefix.text.toString().trim(),
            sections = captureWebDavSyncSections()
        )
    }

    /** 读当前三类分区的勾选状态；节点不参与（它恒定同步，不在可选项中）。 */
    private fun captureWebDavSyncSections(): Set<String> {
        val selected = mutableSetOf<String>()
        if (binding.cbWebdavSectionSettings.isChecked) selected += SettingsBackupSection.id
        if (binding.cbWebdavSectionSubscription.isChecked) selected += SubscriptionBackupSection.id
        if (binding.cbWebdavSectionSubscriptionUsage.isChecked) selected += SubscriptionUsageBackupSection.id
        return selected
    }

    /** 单个分区勾选变化后整体落盘（Set 不能增删单条，只能整组写）。 */
    private fun saveWebDavSectionSelection() {
        if (isLoadingWebDavSections) return
        SettingsManager.saveWebDavSyncSections(requireContext().applicationContext, captureWebDavSyncSections())
    }

    /** 备份 PIN 最短长度：低于它的 PIN 在 PBKDF2 面前约等于没设，直接在字段上拦掉。 */
    private val minWebDavPinLength = 4

    /**
     * PIN 长度校验（就地打字段错误，返回是否放行）。
     *
     * 空 PIN **不算**"太短"：那是"配置还没填完"，该由配置不完整那条提示来说，
     * 两个错同时报只会让人以为 PIN 写错了。
     */
    private fun validateWebDavPin(): Boolean {
        val pin = binding.etWebdavPin.text.toString().trim()
        val tooShort = pin.isNotEmpty() && pin.length < minWebDavPinLength
        binding.tilWebdavPin.error = if (tooShort) getString(CoreR.string.webdav_pin_too_short) else null
        return !tooShort
    }

    /**
     * 把备份/恢复的失败原因翻成人话。
     *
     * 旧实现直接把 `e.message` 拼进提示语，用户看到的是 "wrong pin or no backup file"
     * 这种英文内部串，而且"PIN 记错"和"备份没了"这两件补救方式完全不同的事共用一句话。
     */
    private fun webDavErrorText(e: Exception): String = when {
        e is app.fjj.stun.backup.WebDavBackupManager.BackupException -> when (e.code) {
            app.fjj.stun.backup.WebDavBackupManager.ErrorCode.CONFIG_INCOMPLETE ->
                getString(CoreR.string.webdav_err_config)
            app.fjj.stun.backup.WebDavBackupManager.ErrorCode.PIN_MISMATCH ->
                getString(CoreR.string.webdav_err_pin)
            app.fjj.stun.backup.WebDavBackupManager.ErrorCode.PAYLOAD_MISSING ->
                getString(CoreR.string.webdav_err_missing)
            else -> e.message ?: e.javaClass.simpleName
        }
        else -> e.message ?: e.javaClass.simpleName
    }

    private fun saveWebDavConfigIfComplete() {
        val config = captureWebDavConfig()
        val appCtx = requireContext().applicationContext
        // 太短的 PIN 不落盘（也不去清空已有配置）：让用户改回合规值再说
        if (config.isConfigured && validateWebDavPin()) {
            SettingsManager.saveWebDavConfig(appCtx, config.url, config.user, config.pass, config.pin)
        }
        // 间隔独立保存（无需完整配置）；变更后重排 WorkManager 周期
        binding.etWebdavInterval.text.toString().toLongOrNull()?.let {
            SettingsManager.saveWebDavBackupIntervalHours(appCtx, it)
        }
        // 前缀与同步范围同样不依赖配置是否齐全：它们描述的是"云端那份东西落哪、含什么"
        SettingsManager.saveWebDavPrefix(appCtx, config.prefix)
        SettingsManager.saveWebDavSyncSections(appCtx, config.sections ?: emptySet())
        app.fjj.stun.worker.WebDavBackupWorker.schedule(appCtx)
    }

    private fun runWebDavBackup() {
        if (webDavJob?.isActive == true) return
        // 先拦太短的 PIN：否则备份会用一个人形同虚设的密钥加密后传到公网网盘上
        if (!validateWebDavPin()) return
        saveWebDavConfigIfComplete()
        val config = captureWebDavConfig()
        if (!config.isConfigured) {
            Toast.makeText(requireContext(), CoreR.string.webdav_err_config, Toast.LENGTH_SHORT).show()
            return
        }
        val appCtx = requireContext().applicationContext
        webDavJob = viewLifecycleOwner.lifecycleScope.launch {
            binding.btnWebdavBackup.isEnabled = false
            binding.btnWebdavRestore.isEnabled = false
            try {
                val result = app.fjj.stun.backup.WebDavBackupManager.backup(appCtx, config)
                SettingsManager.saveWebDavLastBackupTime(appCtx, System.currentTimeMillis())
                Toast.makeText(
                    requireContext(),
                    getString(
                        CoreR.string.webdav_ok,
                        result.profiles,
                        app.fjj.stun.backup.WebDavBackupManager.sectionSummary(appCtx, result.sections)
                    ), Toast.LENGTH_LONG
                ).show()
                updateWebDavLastText(appCtx)
            } catch (e: Exception) {
                Toast.makeText(
                    requireContext(),
                    getString(CoreR.string.webdav_failed, webDavErrorText(e)), Toast.LENGTH_LONG
                ).show()
            } finally {
                binding.btnWebdavBackup.isEnabled = true
                binding.btnWebdavRestore.isEnabled = true
            }
        }
    }

    /**
     * 下拉选完立刻落盘、立刻重排定时任务。
     *
     * 顺便把"已推过兜底快照"的标记清掉：换了方向就是换了覆盖风险，
     * 新的模式下第一次跑仍要先把本机现状留一份后路，再去拉云端。
     */
    private fun onWebDavSyncModePicked(position: Int) {
        val modes = webDavSyncModeValues()
        val mode = modes.getOrNull(position)?.first ?: return
        val appCtx = requireContext().applicationContext
        SettingsManager.saveWebDavSyncMode(appCtx, mode)
        SettingsManager.setWebDavSyncBootstrapped(appCtx, false)
        renderWebDavSyncMode(modes, mode)
        updateWebDavLastText(appCtx)
        app.fjj.stun.worker.WebDavBackupWorker.schedule(appCtx)
    }

    /** 主按钮：仅上传＝「立即备份」（引入同步模式之前的老行为），其余两档＝按模式跑一次同步。 */
    private fun runWebDavPrimaryAction() {
        val mode = SettingsManager.getWebDavSyncMode(requireContext().applicationContext)
        if (mode == app.fjj.stun.backup.WebDavSyncMode.UPLOAD) runWebDavBackup() else runWebDavSync()
    }

    /** 手动跑一次同步（仅下载 / 双向）。仅上传不会走到这里，见 [runWebDavPrimaryAction]。 */
    private fun runWebDavSync() {
        if (webDavJob?.isActive == true) return
        if (!validateWebDavPin()) return
        saveWebDavConfigIfComplete()
        val config = captureWebDavConfig()
        if (!config.isConfigured) {
            Toast.makeText(requireContext(), CoreR.string.webdav_err_config, Toast.LENGTH_SHORT).show()
            return
        }
        val appCtx = requireContext().applicationContext
        val mode = SettingsManager.getWebDavSyncMode(appCtx)
        webDavJob = viewLifecycleOwner.lifecycleScope.launch {
            binding.btnWebdavBackup.isEnabled = false
            binding.btnWebdavRestore.isEnabled = false
            try {
                val result = app.fjj.stun.backup.WebDavBackupManager.sync(appCtx, config, mode)
                if (result.pushed) SettingsManager.saveWebDavLastBackupTime(appCtx, System.currentTimeMillis())
                val detail = if (result.pulled.isEmpty()) {
                    getString(CoreR.string.webdav_sync_uptodate)
                } else {
                    getString(CoreR.string.webdav_sync_pulled, result.pulled.size)
                }
                Toast.makeText(
                    requireContext(),
                    getString(CoreR.string.webdav_sync_ok, detail), Toast.LENGTH_LONG
                ).show()
                updateWebDavLastText(appCtx)
            } catch (e: Exception) {
                Toast.makeText(
                    requireContext(),
                    getString(CoreR.string.webdav_sync_failed, webDavErrorText(e)), Toast.LENGTH_LONG
                ).show()
            } finally {
                binding.btnWebdavBackup.isEnabled = true
                binding.btnWebdavRestore.isEnabled = true
            }
        }
    }

    /** 恢复入口：列出服务器上的备份目录 → 单选 → 二次确认（合并/覆盖不可撤销）。 */
    private fun pickAndRestoreWebDav() {
        if (webDavJob?.isActive == true) return
        if (!validateWebDavPin()) return
        saveWebDavConfigIfComplete()
        val config = captureWebDavConfig()
        if (!config.isConfigured) {
            Toast.makeText(requireContext(), CoreR.string.webdav_err_config, Toast.LENGTH_SHORT).show()
            return
        }
        webDavJob = viewLifecycleOwner.lifecycleScope.launch {
            binding.btnWebdavBackup.isEnabled = false
            binding.btnWebdavRestore.isEnabled = false
            try {
                val backups = app.fjj.stun.backup.WebDavBackupManager.listBackups(config)
                if (backups.isEmpty()) {
                    Toast.makeText(requireContext(), CoreR.string.webdav_no_backups, Toast.LENGTH_LONG).show()
                    return@launch
                }
                val labels = backups.map {
                    app.fjj.stun.backup.WebDavBackupManager.formatDirForDisplay(it)
                }.toTypedArray()
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle(CoreR.string.webdav_restore_pick_title)
                    .setItems(labels) { _, idx -> confirmRestoreWebDav(config, backups[idx]) }
                    .setNegativeButton(CoreR.string.cancel, null)
                    .show()
            } catch (e: Exception) {
                Toast.makeText(
                    requireContext(),
                    getString(CoreR.string.webdav_failed, webDavErrorText(e)), Toast.LENGTH_LONG
                ).show()
            } finally {
                binding.btnWebdavBackup.isEnabled = true
                binding.btnWebdavRestore.isEnabled = true
            }
        }
    }

    /** 二次确认：恢复会按 id 合并节点并覆盖设置，必须明确警告。 */
    private fun confirmRestoreWebDav(
        config: app.fjj.stun.backup.WebDavBackupManager.Config,
        dir: String
    ) {
        MaterialAlertDialogBuilder(requireContext())
            .setMessage(CoreR.string.webdav_restore_confirm)
            .setNegativeButton(CoreR.string.cancel, null)
            .setPositiveButton(CoreR.string.webdav_restore) { _, _ -> restoreWebDavFrom(config, dir) }
            .show()
    }

    private fun restoreWebDavFrom(
        config: app.fjj.stun.backup.WebDavBackupManager.Config,
        dir: String
    ) {
        if (webDavJob?.isActive == true) return
        webDavJob = viewLifecycleOwner.lifecycleScope.launch {
            binding.btnWebdavBackup.isEnabled = false
            binding.btnWebdavRestore.isEnabled = false
            try {
                val appCtx = requireContext().applicationContext
                val result = app.fjj.stun.backup.WebDavBackupManager.restore(appCtx, config, dir)
                if (result.settings) {
                    // 快照可能带回新的 auto/interval 配置，重排周期备份
                    app.fjj.stun.worker.WebDavBackupWorker.schedule(appCtx)
                }
                // 按"到底恢复了哪些分区"选文案，而不是只看 settings：
                // 设置分区失败但订阅恢复了的话，报"只恢复了节点"等于把恢复到的内容瞒下来。
                Toast.makeText(
                    requireContext(),
                    if (result.sections.isEmpty()) {
                        getString(CoreR.string.webdav_restore_ok, result.profiles)
                    } else {
                        getString(
                            CoreR.string.webdav_restore_ok_full,
                            result.profiles,
                            app.fjj.stun.backup.WebDavBackupManager.sectionSummary(appCtx, result.sections)
                        )
                    }, Toast.LENGTH_LONG
                ).show()
                updateWebDavLastText(appCtx)
            } catch (e: Exception) {
                Toast.makeText(
                    requireContext(),
                    getString(CoreR.string.webdav_failed, webDavErrorText(e)), Toast.LENGTH_LONG
                ).show()
            } finally {
                binding.btnWebdavBackup.isEnabled = true
                binding.btnWebdavRestore.isEnabled = true
            }
        }
    }

    private var webDavJob: kotlinx.coroutines.Job? = null

    /**
     * fillWebDavUi 回填期间置位：程序化 setChecked 也会触发监听，那时不该回头落盘一次。
     * 必须覆盖**整个 WebDAV 卡片**的回填 —— 自动备份开关的监听链
     * （setWebDavAutoBackup → saveWebDavConfigIfComplete → captureWebDavSyncSections）
     * 会读三个分区复选框的即时状态并落盘，回填中途被它读到就是「打开设置页即清空勾选」。
     */
    private var isLoadingWebDavSections = false

    private fun setWebDavAutoBackup(enabled: Boolean) {
        // fillWebDavUi 回填 switchWebdavAuto 时的程序化触发：只是把持久值画回界面，
        // 不是用户操作 —— 此时落盘会把「尚未回填的分区复选框」当成用户的最新选择存进去。
        if (isLoadingWebDavSections) return
        saveWebDavConfigIfComplete()
        SettingsManager.setWebDavAutoBackup(requireContext().applicationContext, enabled)
        app.fjj.stun.worker.WebDavBackupWorker.schedule(requireContext().applicationContext)
    }


    // ── WebDAV 二维码配置迁移 ──

    private fun captureWebDavQrConfig(): WebDavConfigQrCodec.Config {
        val ctx = requireContext().applicationContext
        val interval = binding.etWebdavInterval.text?.toString()?.toLongOrNull()
            ?.takeIf { it in 1..720 } ?: SettingsManager.getWebDavBackupIntervalHours(ctx)
        return WebDavConfigQrCodec.Config(
            url = binding.etWebdavUrl.text?.toString().orEmpty().trim(),
            user = binding.etWebdavUser.text?.toString().orEmpty().trim(),
            pass = binding.etWebdavPass.text?.toString().orEmpty(),
            pin = binding.etWebdavPin.text?.toString().orEmpty(),
            prefix = binding.etWebdavPrefix.text?.toString().orEmpty().trim(),
            intervalHours = interval,
            autoBackup = binding.switchWebdavAuto.isChecked,
            syncMode = SettingsManager.getWebDavSyncMode(ctx).id,
            sections = captureWebDavSyncSections(),
        )
    }

    private fun showWebDavQrExportOptions() {
        val config = captureWebDavQrConfig()
        if (config.url.isBlank()) {
            Toast.makeText(requireContext(), CoreR.string.webdav_qr_url_required, Toast.LENGTH_LONG).show()
            return
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(CoreR.string.webdav_qr_export_title)
            .setItems(
                arrayOf(
                    getString(CoreR.string.webdav_qr_export_secure),
                    getString(CoreR.string.webdav_qr_export_public),
                )
            ) { _, which ->
                if (which == 0) promptWebDavQrExportPassword(config)
                else showWebDavQr(config, includeSecrets = false, transferPassword = null)
            }
            .setNegativeButton(CoreR.string.cancel, null)
            .show()
    }

    private fun promptWebDavQrExportPassword(config: WebDavConfigQrCodec.Config) {
        val input = TextInputEditText(requireContext()).apply {
            hint = getString(CoreR.string.webdav_qr_transfer_password)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(CoreR.string.webdav_qr_secure_export_title)
            .setMessage(CoreR.string.webdav_qr_secure_export_message)
            .setView(input)
            .setNegativeButton(CoreR.string.cancel, null)
            .setPositiveButton(CoreR.string.webdav_qr_show) { _, _ ->
                val password = input.text?.toString().orEmpty()
                if (password.length < 8) {
                    Toast.makeText(requireContext(), CoreR.string.webdav_qr_password_too_short, Toast.LENGTH_LONG).show()
                } else {
                    showWebDavQr(config, includeSecrets = true, transferPassword = password)
                }
            }
            .show()
    }

    private fun showWebDavQr(
        config: WebDavConfigQrCodec.Config,
        includeSecrets: Boolean,
        transferPassword: String?,
    ) {
        val dialogView = layoutInflater.inflate(R.layout.dialog_qr_code, null)
        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setView(dialogView)
            .setCancelable(true)
            .create()
        val density = resources.displayMetrics.density
        val qrSize = minOf(
            (resources.displayMetrics.widthPixels * 0.72f).toInt(),
            (360 * density).toInt(),
        ).coerceAtLeast((160 * density).toInt())
        val qrView = dialogView.findViewById<ImageView>(R.id.iv_qr_code).apply {
            layoutParams = layoutParams.apply { width = qrSize; height = qrSize }
        }
        dialogView.findViewById<TextView>(R.id.tv_profile_name).text =
            getString(CoreR.string.webdav_qr_export_title)
        dialogView.findViewById<View>(R.id.layout_share_pin).visibility = View.GONE
        dialogView.findViewById<View>(R.id.btn_push_to_tv).visibility = View.GONE
        dialogView.findViewById<View>(R.id.btn_copy_uri).visibility = View.GONE

        val progress = dialogView.findViewWithTag<View>("qr_progress")
        val streamInfo = dialogView.findViewById<TextView>(R.id.tv_qr_stream_info)
        val streamControls = dialogView.findViewById<View>(R.id.qr_stream_controls)
        val streamHint = dialogView.findViewById<TextView>(R.id.tv_qr_stream_hint)
        val streamToggle = dialogView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btn_qr_stream_toggle)
        val streamSpeedGroup = dialogView.findViewById<com.google.android.material.button.MaterialButtonToggleGroup>(R.id.toggle_qr_stream_speed)
        dialogView.findViewById<TextView>(R.id.tv_qr_bottom_hint).setText(
            if (includeSecrets) CoreR.string.webdav_qr_secure_export_note
            else CoreR.string.webdav_qr_public_export_note
        )

        fun setStreamVisible(visible: Boolean) {
            val visibility = if (visible) View.VISIBLE else View.GONE
            streamInfo.visibility = visibility
            streamControls.visibility = visibility
            streamHint.visibility = visibility
        }

        var exportJob: kotlinx.coroutines.Job? = null
        val player = app.fjj.stun.ui.qr.AnimatedQrPlayer(
            scope = viewLifecycleOwner.lifecycleScope,
            imageView = qrView,
            onFrame = { index, total, round ->
                streamInfo.text = getString(R.string.qr_stream_info_format, index + 1, total, round)
            },
            onFailed = {
                if (dialog.isShowing) dialog.dismiss()
                Toast.makeText(requireContext(), CoreR.string.webdav_qr_failed_generic, Toast.LENGTH_LONG).show()
            },
        )
        dialog.setOnDismissListener {
            exportJob?.cancel()
            player.stop()
        }
        streamToggle.setOnClickListener {
            val paused = !player.isPaused
            player.setPaused(paused)
            streamToggle.setText(if (paused) R.string.qr_stream_resume else R.string.qr_stream_pause)
        }
        streamSpeedGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            player.speed = when (checkedId) {
                R.id.btn_qr_speed_slow -> app.fjj.stun.ui.qr.AnimatedQrPlayer.Speed.SLOW
                R.id.btn_qr_speed_fast -> app.fjj.stun.ui.qr.AnimatedQrPlayer.Speed.FAST
                else -> app.fjj.stun.ui.qr.AnimatedQrPlayer.Speed.MEDIUM
            }
        }
        streamSpeedGroup.check(R.id.btn_qr_speed_medium)

        dialog.show()
        exportJob = viewLifecycleOwner.lifecycleScope.launch {
            try {
                val payload = withContext(Dispatchers.Default) {
                    WebDavConfigQrCodec.encode(config, includeSecrets, transferPassword)
                }
                var bitmap: android.graphics.Bitmap? = null
                if (payload.length <= app.fjj.stun.qr.AnimatedQrProtocol.SINGLE_QR_MAX_BYTES) {
                    bitmap = runCatching {
                        withContext(Dispatchers.Default) {
                            app.fjj.stun.util.QRUtils.generateQRCode(payload, qrSize, qrSize)
                        }
                    }.getOrNull()
                }
                if (!dialog.isShowing) {
                    bitmap?.recycle()
                    return@launch
                }
                if (bitmap != null) {
                    progress.visibility = View.GONE
                    qrView.setImageBitmap(bitmap)
                    qrView.visibility = View.VISIBLE
                    setStreamVisible(false)
                    return@launch
                }
                val session = withContext(Dispatchers.Default) {
                    app.fjj.stun.qr.AnimatedQrProtocol.split(payload.toByteArray(Charsets.UTF_8))
                }
                if (!dialog.isShowing) return@launch
                progress.visibility = View.GONE
                streamHint.text = getString(R.string.qr_stream_hint_format, session.totalFrames)
                streamInfo.text = getString(R.string.qr_stream_info_format, 1, session.totalFrames, 1)
                streamToggle.setText(R.string.qr_stream_pause)
                setStreamVisible(true)
                qrView.visibility = View.VISIBLE
                player.start(session, qrSize)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (dialog.isShowing) dialog.dismiss()
                Toast.makeText(requireContext(), getString(CoreR.string.webdav_qr_failed, e.message ?: ""), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun handleWebDavQrPayload(payload: String) {
        when {
            WebDavConfigQrCodec.isEncrypted(payload) -> promptWebDavQrImportPassword(payload)
            else -> decodeAndPreviewWebDavQr(payload, transferPassword = null)
        }
    }

    private fun promptWebDavQrImportPassword(payload: String) {
        val input = TextInputEditText(requireContext()).apply {
            hint = getString(CoreR.string.webdav_qr_transfer_password)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(CoreR.string.webdav_qr_import_password_title)
            .setMessage(CoreR.string.webdav_qr_import_password_message)
            .setView(input)
            .setNegativeButton(CoreR.string.cancel, null)
            .setPositiveButton(CoreR.string.webdav_qr_continue) { _, _ ->
                decodeAndPreviewWebDavQr(payload, input.text?.toString().orEmpty())
            }
            .show()
    }

    private fun decodeAndPreviewWebDavQr(payload: String, transferPassword: String?) {
        viewLifecycleOwner.lifecycleScope.launch {
            val config = try {
                withContext(Dispatchers.Default) {
                    WebDavConfigQrCodec.decode(payload, transferPassword, SettingsManager.allWebDavSectionIds().toSet())
                }
            } catch (_: Exception) {
                Toast.makeText(requireContext(), CoreR.string.webdav_qr_invalid, Toast.LENGTH_LONG).show()
                return@launch
            }
        val details = buildString {
            append(getString(CoreR.string.webdav_qr_preview_url, config.url))
            append("\n")
            append(getString(CoreR.string.webdav_qr_preview_user, config.user.ifBlank { getString(CoreR.string.webdav_qr_not_set) }))
            append("\n")
            append(getString(CoreR.string.webdav_qr_preview_prefix, config.prefix.ifBlank { getString(CoreR.string.webdav_qr_not_set) }))
            append("\n")
            append(getString(CoreR.string.webdav_qr_preview_secrets,
                if (config.hasSecrets) getString(CoreR.string.webdav_qr_included) else getString(CoreR.string.webdav_qr_not_included)))
            append("\n")
            append(getString(CoreR.string.webdav_qr_preview_sections, config.sections.size))
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(CoreR.string.webdav_qr_import_preview_title)
            .setMessage(details)
            .setNegativeButton(CoreR.string.cancel, null)
            .setPositiveButton(CoreR.string.webdav_qr_import_apply) { _, _ -> applyWebDavQrConfig(config) }
            .show()
        }
    }

    private fun applyWebDavQrConfig(config: WebDavConfigQrCodec.Config) {
        val ctx = requireContext().applicationContext
        val pass = config.pass ?: SettingsManager.getWebDavPass(ctx)
        val pin = config.pin ?: SettingsManager.getWebDavPin(ctx)
        SettingsManager.saveWebDavConfig(ctx, config.url, config.user, pass, pin)
        SettingsManager.saveWebDavPrefix(ctx, config.prefix)
        SettingsManager.saveWebDavBackupIntervalHours(ctx, config.intervalHours)
        SettingsManager.saveWebDavSyncMode(ctx, app.fjj.stun.backup.WebDavSyncMode.fromId(config.syncMode))
        SettingsManager.setWebDavSyncBootstrapped(ctx, false)
        SettingsManager.saveWebDavSyncSections(ctx, config.sections)
        SettingsManager.setWebDavAutoBackup(ctx, config.autoBackup)

        isLoadingWebDavSections = true
        try {
            binding.etWebdavUrl.setText(config.url)
            binding.etWebdavUser.setText(config.user)
            binding.etWebdavPass.setText(pass)
            binding.etWebdavPin.setText(pin)
            binding.etWebdavPrefix.setText(config.prefix)
            binding.etWebdavInterval.setText(config.intervalHours.toString())
            binding.switchWebdavAuto.isChecked = config.autoBackup
            binding.cbWebdavSectionSettings.isChecked = SettingsBackupSection.id in config.sections
            binding.cbWebdavSectionSubscription.isChecked = SubscriptionBackupSection.id in config.sections
            binding.cbWebdavSectionSubscriptionUsage.isChecked = SubscriptionUsageBackupSection.id in config.sections
        } finally {
            isLoadingWebDavSections = false
        }
        renderWebDavSyncMode(webDavSyncModeValues(), app.fjj.stun.backup.WebDavSyncMode.fromId(config.syncMode))
        updateWebDavLastText(ctx)
        app.fjj.stun.worker.WebDavBackupWorker.schedule(ctx)
        Toast.makeText(requireContext(), CoreR.string.webdav_qr_import_success, Toast.LENGTH_LONG).show()
    }

    private fun openGeoTagPicker(kind: GeoTagsPickerBottomSheet.TagKind, target: com.google.android.material.textfield.TextInputEditText) {
        val current = target.text?.toString()?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() }.orEmpty()
        geoTagPickerTarget = target
        GeoTagsPickerBottomSheet.newInstance(kind, current).show(childFragmentManager, "GeoTagsPicker")
    }

    override fun onTagsConfirmed(kind: GeoTagsPickerBottomSheet.TagKind, selected: List<String>) {
        // 选择器旋转恢复后从 parentFragment 解析本接口回传
        val target = when (kind) {
            GeoTagsPickerBottomSheet.TagKind.SITE -> geoTagPickerTarget ?: binding.etGeositeDirect
            GeoTagsPickerBottomSheet.TagKind.IP -> geoTagPickerTarget ?: binding.etGeoipDirect
        }
        target.setText(selected.joinToString(","))
    }

    private fun confirmDiscardOrNavigateHome() {
        if (isSaving) return
        if (hasUnsavedChanges()) {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(CoreR.string.unsaved_changes_title)
                .setMessage(CoreR.string.unsaved_changes_msg)
                .setPositiveButton(CoreR.string.ok) { _, _ ->
                    (requireActivity() as MainActivity).navigateToHome()
                }
                .setNegativeButton(CoreR.string.cancel, null)
                .show()
        } else {
            (requireActivity() as MainActivity).navigateToHome()
        }
    }

    private fun hasUnsavedChanges(): Boolean {
        val initial = initialFormSnapshot ?: return false
        return captureFormState() != initial
    }

    private fun captureFormState(): String {
        val values = mutableListOf<String>()
        // 「同步内容」四个复选框与自动备份开关是**勾选即落盘**的即时持久化控件：
        // 不参与未保存判定 —— 否则用户勾完按返回就会被「有未保存的更改」误导
        // （勾选本身已经存进设备态库，退出并不丢弃任何东西）。
        val autoSavedIds = setOf(
            R.id.cb_webdav_section_profiles,
            R.id.cb_webdav_section_settings,
            R.id.cb_webdav_section_subscription,
            R.id.cb_webdav_section_subscription_usage,
            R.id.switch_webdav_auto,
        )
        fun collect(view: View) {
            when (view) {
                is android.widget.CompoundButton ->
                    if (view.id !in autoSavedIds) values += "${view.id}:checked=${view.isChecked}"
                is android.widget.EditText -> values += "${view.id}:text=${view.text}"
            }
            if (view is android.view.ViewGroup) {
                for (index in 0 until view.childCount) collect(view.getChildAt(index))
            }
        }
        collect(binding.root)
        return values.sorted().joinToString("\u0000")
    }

    private fun findTextInputLayout(view: View): com.google.android.material.textfield.TextInputLayout? {
        var parent = view.parent
        while (parent is View) {
            if (parent is com.google.android.material.textfield.TextInputLayout) return parent
            parent = parent.parent
        }
        return null
    }

    /**
     * 把焦点框滚到键盘之上。
     *
     * 不能再用 requestRectangleOnScreen：NestedScrollView 认为"可视底边"就是自己的高度
     * （不扣 getPaddingBottom()），而 targetSdk 35 起窗口不再随键盘 resize，ScrollView 的底边
     * 正压在键盘下面就 —— 焦点框落进被键盘盖住的那块会被判成"已可见"，于是不再滚动。
     * 改按真实可视底边界自算差值。post 一层等本次布局完成。
     *
     * @param animate false 供键盘动画逐帧调用，避免每帧启动一个新动画。
     */
    private fun scrollToFocusedView(view: View, animate: Boolean = true) {
        val scroll = _binding?.scrollView ?: return
        view.post {
            if (!isAdded || _binding == null) return@post
            if (scroll !== _binding?.scrollView) return@post
            if (!view.isFocused) return@post
            revealAboveBottomPadding(scroll, view, animate)
        }
    }

    private fun configureImeNavigation(input: TextInputEditText) {
        if (input.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0) return
        input.imeOptions = if (findNextVisibleInput(input) != null) {
            EditorInfo.IME_ACTION_NEXT
        } else {
            EditorInfo.IME_ACTION_DONE
        }
        input.setOnEditorActionListener { _, actionId, event ->
            val enterPressed = event?.let {
                it.keyCode == KeyEvent.KEYCODE_ENTER && it.action == KeyEvent.ACTION_DOWN
            } == true
            when {
                actionId == EditorInfo.IME_ACTION_NEXT || enterPressed -> {
                    val next = findNextVisibleInput(input)
                    if (next != null) {
                        next.requestFocus()
                        scrollToFocusedView(next)
                    } else {
                        finishImeEditing(input)
                    }
                    true
                }
                actionId == EditorInfo.IME_ACTION_DONE -> {
                    finishImeEditing(input)
                    true
                }
                else -> false
            }
        }
    }

    private fun findNextVisibleInput(current: TextInputEditText): TextInputEditText? {
        val b = _binding ?: return null
        val inputs = mutableListOf<TextInputEditText>()
        collectVisibleInputs(b.scrollView, inputs)
        val currentIndex = inputs.indexOf(current)
        return if (currentIndex >= 0) inputs.drop(currentIndex + 1).firstOrNull() else null
    }

    private fun collectVisibleInputs(view: View, result: MutableList<TextInputEditText>) {
        when (view) {
            is TextInputEditText -> if (
                view.isShown && view.isEnabled && view.isFocusable &&
                view.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE == 0
            ) {
                result += view
            }
            is ViewGroup -> for (index in 0 until view.childCount) {
                collectVisibleInputs(view.getChildAt(index), result)
            }
        }
    }

    private fun finishImeEditing(view: View) {
        (context?.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
            ?.hideSoftInputFromWindow(view.windowToken, 0)
    }

    private fun isDescendantOf(child: View, parent: View): Boolean {
        var p = child.parent
        while (p != null) {
            if (p === parent) return true
            p = p.parent
        }
        return false
    }

    override fun onDestroyView() {
        globalFocusChangeListener?.let {
            _binding?.scrollView?.viewTreeObserver?.removeOnGlobalFocusChangeListener(it)
        }
        globalFocusChangeListener = null
        iconThemeChoices = null
        imeVisible = false
        super.onDestroyView()
        _binding = null
    }
}
