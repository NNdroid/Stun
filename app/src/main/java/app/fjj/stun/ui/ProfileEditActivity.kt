package app.fjj.stun.ui

import android.os.Bundle
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.ArrayAdapter
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import app.fjj.stun.R
import app.fjj.stun.databinding.ActivityProfileEditBinding
import app.fjj.stun.databinding.ItemProfileBinding
import app.fjj.stun.databinding.ViewProfileKcpOptionsBinding
import app.fjj.stun.databinding.ViewProfileUdpCustomOptionsBinding
import app.fjj.stun.core.R as CoreR
import app.fjj.stun.repo.Profile
import app.fjj.stun.repo.ProfileIconManager
import app.fjj.stun.repo.ProfileBackgroundManager
import app.fjj.stun.repo.SubscriptionAppearanceManager
import app.fjj.stun.repo.ProfileBackgroundContrast
import app.fjj.stun.repo.ProfileValidation
import app.fjj.stun.ui.viewmodel.ProfileEditViewModel
import app.fjj.stun.ui.UserFeedback
import app.fjj.stun.util.ClipboardUtils
import app.fjj.stun.util.ProfileKeyValidator
import app.fjj.stun.util.UdpCustomPskGenerator
import app.fjj.stun.util.revealAboveBottomPadding
import androidx.activity.viewModels
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.slider.Slider
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

class ProfileEditActivity : BaseActivity(), GeoTagsPickerBottomSheet.OnTagsConfirmedListener {

    private lateinit var binding: ActivityProfileEditBinding
    private val viewModel: ProfileEditViewModel by viewModels()
    private var profileId: String? = null
    private var currentProfile: Profile = Profile()
    private lateinit var filterModes: Array<String>
    private var globalFocusChangeListener: android.view.ViewTreeObserver.OnGlobalFocusChangeListener? = null
    private var initialFormSnapshot: String? = null
    private var isSaveInProgress = false
    private var imeVisible = false
    private var geoTagPickerTarget: com.google.android.material.textfield.TextInputEditText? = null
    private var iconPickerSessionId = 0L
    private var iconEditorGeneration = 0L
    private var iconEditorActive = false
    private var iconImportInProgress = false
    private var iconApplyButton: android.widget.Button? = null
    private var iconImageStateUpdater: (() -> Unit)? = null
    private var iconDraft: Profile? = null
    private var iconPreviewUpdater: (() -> Unit)? = null
    private val profileIconPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) importProfileIcon(uri, iconPickerSessionId)
    }
    private var backgroundPickerSessionId = 0L
    private var backgroundEditorGeneration = 0L
    private var backgroundEditorActive = false
    private var backgroundImportInProgress = false
    private var backgroundSourceUri: Uri? = null
    private var backgroundFocusResetter: (() -> Unit)? = null
    private var backgroundApplyButton: android.widget.Button? = null
    private var backgroundImageStateUpdater: (() -> Unit)? = null
    private val profileBackgroundPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) importProfileBackground(uri, backgroundPickerSessionId)
    }
    private var backgroundDraft: Profile? = null
    private var backgroundPreviewUpdater: (() -> Unit)? = null
    private var kcpOptionsBinding: ViewProfileKcpOptionsBinding? = null
    private var udpCustomOptionsBinding: ViewProfileUdpCustomOptionsBinding? = null
    private val authTypes = arrayOf(Profile.AUTH_TYPE_PASSWORD, Profile.AUTH_TYPE_PRIVATEKEY)
    private val udpgwVersions = arrayOf("tun2proxy", "badvpn")
    // docs/transports.md §5：alpn 字段仅 xhttp 生效；raw 固定 Chrome ALPN、
    // websocket 固定 http/1.1、quic 固定 h3，均不可配。
    private val alpnOptionsXhttp = arrayOf("h3,h2,http/1.1", "h3,h2", "h2,h3", "h3", "h2", "http/1.1", "h2,http/1.1")
    private val icmpMtuModeOptions = arrayOf("probe", "auto", "fixed")
    private val dnsRecordTypes = arrayOf("txt", "null", "cname", "a", "aaaa", "mx", "srv", "ns")
    private val kcpCryptOptions = arrayOf("none", "aes", "aes-128", "aes-192", "aes-128-gcm", "sm4", "tea", "xtea", "salsa20", "blowfish", "twofish", "cast5", "3des", "xor")
    private val kcpModeOptions = arrayOf("fast", "normal", "fast2", "fast3")
    private val xhttpStreamModeOptions = arrayOf("auto", "stream", "poll")
    // masque 承载 ALPN：SDK 侧只有 ""(auto) / "h3" / "h2" 三个取值（client_api.go 按严格字符串
    // 相等校验，不做逗号拆分），故这里只提供这三项。选 "auto" 时由 myssh 的 normalizeMasqueALPN
    // 翻成 SDK 空串（h3 优先，grace 失败后 pin h2）。
    private val masqueAlpnOptions = arrayOf("auto", "h3", "h2")
    // docs/transports.md §4.9：路径 MTU 探测 auto(默认=开)/on(强制开)/off(固定 max_pkt)
    private val udpMtuProbeOptions = arrayOf("auto", "on", "off")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityProfileEditBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupThemeAndNavigation()
        setupListeners()
        observeViewModel()

        supportFragmentManager.setFragmentResultListener(
            AppFilterDialogFragment.REQUEST_KEY,
            this
        ) { _, result ->
            binding.etFilterApps.setText(result.getString(AppFilterDialogFragment.RESULT_PACKAGES).orEmpty())
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = confirmDiscardOrFinish()
        })
        
        viewModel.loadProfile(profileId)
    }

    private fun setupThemeAndNavigation() {
        filterModes = arrayOf(
            getString(CoreR.string.filter_disallow_mode),
            getString(CoreR.string.filter_allow_mode)
        )

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        profileId = intent.getStringExtra("EXTRA_PROFILE_ID")
        val isEdit = profileId != null
        supportActionBar?.title = if (isEdit) getString(CoreR.string.edit_profile) else getString(CoreR.string.add_profile)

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
            val padding = if (imeBottom > 0) imeBottom + bottomBreathingRoom else bottomBreathingRoom
            binding.scrollView.updatePadding(bottom = padding)
        }

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            imeVisible = insets.isVisible(WindowInsetsCompat.Type.ime()) && ime.bottom > 0
            
            v.updatePadding(left = systemBars.left, right = systemBars.right, top = systemBars.top)

            // Typing needs vertical context more than a persistent Save button. Hide the
            // bottom action while the IME is open and reserve only the actual IME inset.
            bottomBar.isVisible = !imeVisible
            bottomBar.updatePadding(bottom = initialBottomBarPaddingBottom + systemBars.bottom)
            // 打字时整块底栏让位给内容，只按键盘实际占用的高度留白。
            applyScrollBottomSpacing(if (imeVisible) ime.bottom else 0)
            if (imeVisible) {
                binding.root.postDelayed({
                    currentFocus?.let { scrollToFocusedView(it) }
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
                    // 收尾两个方向都要做：onProgress 在 imeNow <= 0 时会提前 return，
                    // 关键盘这一程它不会再写终值。少了这一步，paddingBottom 会停在半途的中间值上
                    // —— 这正是"关掉输入法后页面末尾被保存按钮压住"的直接成因。
                    val imeBottom = ViewCompat.getRootWindowInsets(binding.root)
                        ?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
                    applyScrollBottomSpacing(imeBottom)
                    if (imeBottom > 0) {
                        currentFocus?.let { scrollToFocusedView(it) }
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
                    val imeNow = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
                    if (imeNow <= 0) return insets
                    binding.scrollView.updatePadding(bottom = imeNow + bottomBreathingRoom)
                    currentFocus?.takeIf { isDescendantOf(it, binding.scrollView) }?.let {
                        revealAboveBottomPadding(binding.scrollView, it, animate = false)
                    }
                    return insets
                }
            }
        )

        globalFocusChangeListener = android.view.ViewTreeObserver.OnGlobalFocusChangeListener { _, newFocus ->
            if (newFocus != null && isDescendantOf(newFocus, binding.scrollView)) {
                if (newFocus is TextInputEditText) configureImeNavigation(newFocus)
                scrollToFocusedView(newFocus)
            }
        }
        binding.scrollView.viewTreeObserver.addOnGlobalFocusChangeListener(globalFocusChangeListener)

        // 输入法弹出时，若走的是"窗口 resize"而非 insets 上报，ScrollView 的高度会在获得焦点之后才变化，
        // 焦点监听那次滚动用的是旧高度 → 字段仍被键盘盖住。这里在高度变化时补滚一次。
        binding.scrollView.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            if ((b - t) != (ob - ot)) {
                currentFocus?.let { if (isDescendantOf(it, binding.scrollView)) scrollToFocusedView(it) }
            }
        }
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

        val bottomBar = binding.btnSave.parent as android.view.ViewGroup
        bottomBar.doOnLayout { bar ->
            val availableWidth = (bar.width - bar.paddingLeft - bar.paddingRight).coerceAtLeast(0)
            binding.btnSave.updateLayoutParams<FrameLayout.LayoutParams> {
                width = minOf(availableWidth, maxWidth)
                gravity = Gravity.CENTER_HORIZONTAL
            }
        }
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
        if (isFinishing || isDestroyed) return
        view.post {
            if (isFinishing || isDestroyed) return@post
            if (!view.isFocused) return@post
            revealAboveBottomPadding(binding.scrollView, view, animate)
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
        val inputs = mutableListOf<TextInputEditText>()
        collectVisibleInputs(binding.scrollView, inputs)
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
        (getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager)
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

    private fun setupListeners() {
        binding.btnProfileIcon.setOnClickListener { showProfileIconOptions() }
        binding.btnProfileBackground.setOnClickListener { showProfileBackgroundEditor() }
        // Dropdown changes
        binding.spinnerTunnelType.setOnItemClickListener { _, _, _, _ -> updateUIBasedOnSettings() }
        binding.switchTunnelTls.setOnCheckedChangeListener { _, _ -> updateUIBasedOnSettings() }
        binding.spinnerAuthType.setOnItemClickListener { _, _, position, _ -> updateAuthTypeVisibility(authTypes[position]) }
        binding.spinnerAlpn.setOnItemClickListener { _, _, _, _ -> /* Update logic if needed */ }

        // Switch changes
        binding.switchDnsOverride.setOnCheckedChangeListener { _, isChecked -> binding.layoutDnsOverride.isVisible = isChecked }
        binding.switchAuthRequired.setOnCheckedChangeListener { _, _ -> updateProxyAuthVisibility(); if (!bindingInProgress) applyLiveErrors(null) }
        binding.switchAppFilterOverride.setOnCheckedChangeListener { _, isChecked -> binding.layoutAppFilterOverride.isVisible = isChecked }
        binding.switchVerifySshFingerprint.setOnCheckedChangeListener { _, isChecked -> binding.layoutSshFingerprint.isVisible = isChecked; binding.layoutSshFpActions.isVisible = isChecked; if (!bindingInProgress) applyLiveErrors(setOf(FieldKey.SSH_FINGERPRINT)) }
        binding.switchVerifyCertFingerprint.setOnCheckedChangeListener { _, isChecked -> binding.layoutCertFingerprint.isVisible = isChecked; binding.layoutCertFpActions.isVisible = isChecked; if (!bindingInProgress) applyLiveErrors(setOf(FieldKey.CERT_FINGERPRINT)) }
        binding.spinnerDnsRecordType.setOnItemClickListener { _, _, _, _ -> if (!bindingInProgress) applyLiveErrors(setOf(FieldKey.DNS_RECORD_TYPE)) }
        binding.switchEnableCustomPath.setOnCheckedChangeListener { _, _ -> updateUIBasedOnSettings() }

        // Fetch Fingerprint Buttons
        binding.btnFetchSshFingerprint.setOnClickListener {
            val sshAddr = binding.etSshAddr.text.toString().trim()
            // 探测必须与隧道同出口，否则绑了网卡的节点会探到另一台机器（见 Go 侧 probeConfig）。
            val bindInterface = binding.etBindInterface.text.toString().trim()
            if (sshAddr.isBlank()) {
                binding.layoutSshAddr.error = getString(CoreR.string.error_missing_ssh_addr)
                binding.etSshAddr.requestFocus()
                return@setOnClickListener
            }

            binding.btnFetchSshFingerprint.isEnabled = false
            lifecycleScope.launch(Dispatchers.IO) {
                try {
                    val fp = myssh.Myssh.getSSHFingerprint(sshAddr, bindInterface)
                    withContext(Dispatchers.Main) {
                        binding.btnFetchSshFingerprint.isEnabled = true
                        binding.etSshFingerprint.setText(fp)
                        binding.switchVerifySshFingerprint.isChecked = true
                        binding.layoutSshFingerprint.isVisible = true
                        Toast.makeText(this@ProfileEditActivity, getString(CoreR.string.ssh_fingerprint_fetch_success), Toast.LENGTH_SHORT).show()
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        binding.btnFetchSshFingerprint.isEnabled = true
                        val msg = e.localizedMessage ?: e.message ?: "Unknown error"
                        UserFeedback.error(this@ProfileEditActivity, binding.root,
                    getString(CoreR.string.error_prefix, msg))
                    }
                }
            }
        }

        binding.btnFetchCertFingerprint.setOnClickListener {
            val target = binding.etProxyAddr.text.toString().trim().ifBlank {
                binding.etSshAddr.text.toString().trim()
            }
            val bindInterface = binding.etBindInterface.text.toString().trim()
            if (target.isBlank()) {
                binding.layoutProxyAddr.error = getString(CoreR.string.error_missing_proxy_or_ssh_addr)
                binding.etProxyAddr.requestFocus()
                return@setOnClickListener
            }
            // SNI 只取 server_name，刻意**不**回落 custom_host：custom_host 在 myssh 里只当
            // HTTP Host 头用（tunnel_h2/ws/http/xhttp），从不作为 SNI，拿它顶替会让探测握手
            // 到另一个虚拟主机。留空是合法配置（FieldRules 不要求非空），空即不发 SNI，与
            // 运行时握手一致——这正是 pin 写回后能校验通过的前提。
            val serverName = binding.etServerName.text.toString().trim()

            binding.btnFetchCertFingerprint.isEnabled = false
            lifecycleScope.launch(Dispatchers.IO) {
                try {
                    val fp = myssh.Myssh.getTLSCertFingerprint(target, serverName, bindInterface)
                    withContext(Dispatchers.Main) {
                        binding.btnFetchCertFingerprint.isEnabled = true
                        binding.etCertFingerprint.setText(fp)
                        binding.switchVerifyCertFingerprint.isChecked = true
                        binding.layoutCertFingerprint.isVisible = true
                        Toast.makeText(this@ProfileEditActivity, getString(CoreR.string.cert_fingerprint_fetch_success), Toast.LENGTH_SHORT).show()
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        binding.btnFetchCertFingerprint.isEnabled = true
                        val msg = e.localizedMessage ?: e.message ?: "Unknown error"
                        UserFeedback.error(this@ProfileEditActivity, binding.root,
                    getString(CoreR.string.error_prefix, msg))
                    }
                }
            }
        }

        // Details Buttons
        binding.btnDetailsSsh.setOnClickListener {
            val sshAddr = binding.etSshAddr.text.toString().trim()
            val bindInterface = binding.etBindInterface.text.toString().trim()
            if (sshAddr.isBlank()) {
                binding.layoutSshAddr.error = getString(CoreR.string.error_missing_ssh_addr)
                binding.etSshAddr.requestFocus()
                return@setOnClickListener
            }

            binding.btnDetailsSsh.isEnabled = false
            Toast.makeText(this, getString(CoreR.string.fetching_details), Toast.LENGTH_SHORT).show()
            lifecycleScope.launch(Dispatchers.IO) {
                try {
                    val jsonStr = myssh.Myssh.getSSHServerDetailsJSON(sshAddr, bindInterface)
                    withContext(Dispatchers.Main) {
                        binding.btnDetailsSsh.isEnabled = true
                        showSSHDetailsDialog(jsonStr)
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        binding.btnDetailsSsh.isEnabled = true
                        val msg = e.localizedMessage ?: e.message ?: "Unknown error"
                        UserFeedback.error(this@ProfileEditActivity, binding.root,
                    getString(CoreR.string.error_prefix, msg))
                    }
                }
            }
        }

        binding.btnDetailsCert.setOnClickListener {
            val target = binding.etProxyAddr.text.toString().trim().ifBlank {
                binding.etSshAddr.text.toString().trim()
            }
            val bindInterface = binding.etBindInterface.text.toString().trim()
            if (target.isBlank()) {
                binding.layoutProxyAddr.error = getString(CoreR.string.error_missing_proxy_or_ssh_addr)
                binding.etProxyAddr.requestFocus()
                return@setOnClickListener
            }
            // 同「获取指纹」：SNI 只取 server_name，不回落 custom_host。
            val serverName = binding.etServerName.text.toString().trim()

            binding.btnDetailsCert.isEnabled = false
            Toast.makeText(this, getString(CoreR.string.fetching_details), Toast.LENGTH_SHORT).show()
            lifecycleScope.launch(Dispatchers.IO) {
                try {
                    val jsonStr = myssh.Myssh.getTLSCertDetailsJSON(target, serverName, bindInterface)
                    withContext(Dispatchers.Main) {
                        binding.btnDetailsCert.isEnabled = true
                        showTLSDetailsDialog(jsonStr)
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        binding.btnDetailsCert.isEnabled = true
                        val msg = e.localizedMessage ?: e.message ?: "Unknown error"
                        UserFeedback.error(this@ProfileEditActivity, binding.root,
                    getString(CoreR.string.error_prefix, msg))
                    }
                }
            }
        }

        // 实时校验：与保存共用 FieldRules.compute（同一规则单一来源）。字段被编辑过
        // 才纳入展示（touchedKeys），避免边输边报红的打扰；SSH 凭据的私钥/口令校验
        // 涉及原生调用，保留在保存路径。
        liveWatch(binding.etSshAddr, FieldKey.SSH_ADDR)
        liveWatch(binding.etProxyAddr, FieldKey.PROXY_ADDR)
        liveWatch(binding.etServerName, FieldKey.SERVER_NAME)
        liveWatch(binding.etCustomPath, FieldKey.CUSTOM_PATH)
        liveWatch(binding.etDnsTunnelServers, FieldKey.DNS_SERVERS)
        liveWatch(binding.etDnsTunnelDomain, FieldKey.DNS_DOMAIN)
        liveWatch(binding.etDnsTunnelPsk, FieldKey.DNS_PSK)
        liveWatch(binding.etDnsTunnelMarker, FieldKey.DNS_MARKER)
        liveWatch(binding.etNoisePublicKey, FieldKey.NOISE_KEY)
        liveWatch(binding.etHttpPayload, FieldKey.HTTP_PAYLOAD)
        liveWatch(binding.etXhttpChunkSize, FieldKey.CHUNK_SIZE)
        // myssh 24195a2
        liveWatch(binding.etXhttpPadding, FieldKey.XHTTP_PADDING)
        liveWatch(binding.etXhttpWindowSizeMb, FieldKey.XHTTP_WINDOW_SIZE)
        liveWatch(binding.etXhttpMaxConns, FieldKey.XHTTP_MAX_CONNS)
        liveWatch(binding.etXhttpMaxConcurrentPollRequests, FieldKey.XHTTP_MAX_CONCURRENT_POLL_REQUESTS)
        liveWatch(binding.etHeartbeatInterval, FieldKey.HEARTBEAT)
        // myssh 152c556
        liveWatch(binding.etPaddingMinBytes, FieldKey.PADDING_MIN_BYTES)
        liveWatch(binding.spinnerMasqueAlpn, FieldKey.MASQUE_ALPN)
        liveWatch(binding.etAuthUser, FieldKey.AUTH_USER)
        liveWatch(binding.etAuthPass, FieldKey.AUTH_PASS)
        liveWatch(binding.etAuthToken, FieldKey.AUTH_TOKEN)
        liveWatch(binding.etSshFingerprint, FieldKey.SSH_FINGERPRINT)
        liveWatch(binding.etCertFingerprint, FieldKey.CERT_FINGERPRINT)
        liveWatch(binding.etIcmpPsk, FieldKey.ICMP_PSK)
        liveWatch(binding.etIcmpMagic, FieldKey.ICMP_MAGIC)
        binding.etPrivateKey.doAfterTextChanged { binding.layoutPrivateKey.error = null }
        binding.etPass.doAfterTextChanged { binding.layoutPass.error = null }
        // App Filter Dialog
        binding.etFilterApps.setOnClickListener {
            val fragment = AppFilterDialogFragment.newInstance(binding.etFilterApps.text.toString())
            fragment.show(supportFragmentManager, "AppFilterDialog")
        }

        binding.btnSave.setOnClickListener { validateAndSave() }
    }

    private fun observeViewModel() {
        viewModel.profile.observe(this) { profile ->
            currentProfile = profile
            bindProfileToUI(profile)
            binding.root.post {
                if (!isFinishing && !isDestroyed) {
                    initialFormSnapshot = captureFormState()
                }
            }
        }

        viewModel.saveResult.observe(this) { success ->
            isSaveInProgress = false
            binding.btnSave.isEnabled = true
            if (success) {
                initialFormSnapshot = captureFormState()
                Toast.makeText(this, getString(CoreR.string.profile_saved), Toast.LENGTH_SHORT).show()
                finish()
            } else {
                UserFeedback.error(this@ProfileEditActivity, binding.root,
                    getString(CoreR.string.error_unknown))
            }
        }
    }

    private fun bindProfileToUI(profile: Profile) {
        // 回填期间挂起实时校验（setText 会触发 watcher），并结束统一计算一次
        bindingInProgress = true
        renderProfileIcon(profile)
        binding.apply {
            etName.setText(profile.name)
            etSshAddr.setText(profile.sshAddr)
            etNote.setText(profile.note)
            etUser.setText(profile.user)
            
            spinnerAuthType.setText(if (profile.authType == Profile.AUTH_TYPE_PRIVATEKEY) 
                getString(CoreR.string.auth_key) else getString(CoreR.string.auth_password), false)
            updateAuthTypeVisibility(profile.authType)
            
            etPrivateKey.setText(profile.privateKey)
            etKeyPass.setText("") // Clear for security

            spinnerTunnelType.setText(profile.tunnelType, false)
            spinnerDnsRecordType.setText(profile.dnsTunnelType.ifBlank { "txt" }, false)
            switchDnsTunnelEdns0.isChecked = profile.dnsTunnelEDNS0
            etHttpPayload.setText(profile.httpPayload)
            switchDisableStatusCheck.isChecked = profile.disableStatusCheck
            
            if (profile.tunnelType == Profile.TUNNEL_TYPE_KCP) ensureKcpOptions()
            if (profile.tunnelType == Profile.TUNNEL_TYPE_UDP_CUSTOM) ensureUdpCustomOptions()

            etIcmpPsk.setText(profile.icmpCustomPsk)
            etIcmpMagic.setText(profile.icmpCustomMagic)
            // icmpCustomFamily 已从 myssh 152c556 ProxyConfig 删除，spinner 已移除
            spinnerIcmpMtu.setText(profile.icmpCustomMtuMode.ifBlank { "probe" }, false)
            etIcmpMaxPayload.setText(profile.icmpCustomMaxPayload.takeIf { it > 0 }?.toString().orEmpty())
            etIcmpPaceMs.setText(profile.icmpCustomPaceMS.takeIf { it > 0 }?.toString().orEmpty())
            etIcmpIdRange.setText(profile.icmpCustomIdRange)
            val protocolPublicKey = when (profile.tunnelType) {
                Profile.TUNNEL_TYPE_DNS -> profile.dnsTunnelPublicKey
                Profile.TUNNEL_TYPE_UDP_CUSTOM -> profile.udpCustomPublicKey
                Profile.TUNNEL_TYPE_ICMP_CUSTOM -> profile.icmpCustomPublicKey
                else -> ""
            }
            etNoisePublicKey.setText(protocolPublicKey.ifBlank { profile.noisePublicKey })
            etXhttpChunkSize.setText(if (profile.xhttpChunkSizeKB > 0) profile.xhttpChunkSizeKB.toString() else "")
            spinnerXhttpStreamMode.setText(profile.xhttpStreamMode.ifBlank { "auto" }, false)
            // myssh 24195a2：空串/0 都表示「SDK 默认」，编辑页留空比显示 0 更不容易误改
            etXhttpPadding.setText(profile.xhttpPadding)
            etXhttpWindowSizeMb.setText(if (profile.xhttpWindowSizeMB > 0) profile.xhttpWindowSizeMB.toString() else "")
            etXhttpMaxConns.setText(if (profile.xhttpMaxConns > 0) profile.xhttpMaxConns.toString() else "")
            etXhttpMaxConcurrentPollRequests.setText(
                if (profile.xhttpMaxConcurrentPollRequests > 0) profile.xhttpMaxConcurrentPollRequests.toString() else ""
            )
            etBindInterface.setText(profile.bindInterface)
            etHeartbeatInterval.setText(if (profile.heartbeatIntervalMs > 0) profile.heartbeatIntervalMs.toString() else "")
            // myssh 152c556
            etPaddingMinBytes.setText(if (profile.paddingMinBytes != 0) profile.paddingMinBytes.toString() else "")
            // 旧存档可能残留已废弃的 h3,h2 / h2,h3（曾是 auto 的别名），归一到 auto 再回填
            spinnerMasqueAlpn.setText(Profile.normalizeMasqueAlpn(profile.masqueAlpn), false)
            
            etProxyAddr.setText(profile.proxyAddr)
            etCustomHost.setText(profile.customHost)
            etDnsTunnelServers.setText(profile.dnsTunnelServers)
            etDnsTunnelDomain.setText(profile.dnsTunnelDomain)
            etDnsTunnelPsk.setText(profile.dnsTunnelPsk)
            etDnsTunnelMarker.setText(profile.dnsTunnelMarker)
            
            etServerName.setText(profile.serverName)
            switchEnableCustomPath.isChecked = profile.enableCustomPath
            etCustomPath.setText(profile.customPath)

            switchAuthRequired.isChecked = profile.proxyAuthRequired
            etAuthToken.setText(profile.proxyAuthToken)
            etAuthUser.setText(profile.proxyAuthUser)
            etAuthPass.setText(profile.proxyAuthPass)

            switchVerifySshFingerprint.isChecked = profile.verifyFingerprint
            layoutSshFingerprint.isVisible = profile.verifyFingerprint
            layoutSshFpActions.isVisible = profile.verifyFingerprint
            etSshFingerprint.setText(profile.serverFingerprint)

            switchVerifyCertFingerprint.isChecked = profile.verifyCertFingerprint
            layoutCertFingerprint.isVisible = profile.verifyCertFingerprint
            layoutCertFpActions.isVisible = profile.verifyCertFingerprint
            etCertFingerprint.setText(profile.serverCertFingerprint)

            binding.switchTunnelTls.isChecked = profile.tunnelTlsEnabled
            // alpn 仅 xhttp 消费（docs §5）；其他类型显示留空
            spinnerAlpn.setText(if (profile.tunnelType == Profile.TUNNEL_TYPE_XHTTP) profile.alpn else "", false)

            switchDnsOverride.isChecked = profile.dnsOverride
            layoutDnsOverride.isVisible = profile.dnsOverride
            etRemoteDns.setText(profile.remoteDns)
            etLocalDns.setText(profile.localDns)
            spinnerUdpgwVersion.setText(profile.udpgwVersion, false)
            etUdpgwAddr.setText(profile.udpgwAddr)
            etGeositeDirect.setText(profile.geositeDirect)
            etGeoipDirect.setText(profile.geoipDirect)

            switchAppFilterOverride.isChecked = profile.appFilterOverride
            layoutAppFilterOverride.isVisible = profile.appFilterOverride
            spinnerFilterMode.setText(if (profile.filterMode == 1) 
                getString(CoreR.string.filter_allow_mode) else getString(CoreR.string.filter_disallow_mode), false)
            etFilterApps.setText(profile.filterApps)

            updateUIBasedOnSettings()
            setupAdapters()
        }
        bindingInProgress = false
    }

    private fun setupAdapters() {
        binding.apply {
            // Geo direct tags：点击放大镜图标弹出搜索多选器，确认后回写逗号分隔串。
            // 输入框本身仍可手动编辑，两种方式互通。
            layoutGeositeDirect.setEndIconOnClickListener {
                openGeoTagPicker(GeoTagsPickerBottomSheet.TagKind.SITE, etGeositeDirect)
            }
            layoutGeoipDirect.setEndIconOnClickListener {
                openGeoTagPicker(GeoTagsPickerBottomSheet.TagKind.IP, etGeoipDirect)
            }
            spinnerTunnelType.setAdapter(ArrayAdapter(this@ProfileEditActivity, android.R.layout.simple_dropdown_item_1line, Profile.getAllTunnelTypes()))
            spinnerDnsRecordType.setAdapter(ArrayAdapter(this@ProfileEditActivity, android.R.layout.simple_dropdown_item_1line, dnsRecordTypes))
            spinnerXhttpStreamMode.setAdapter(ArrayAdapter(this@ProfileEditActivity, android.R.layout.simple_dropdown_item_1line, xhttpStreamModeOptions))
            spinnerMasqueAlpn.setAdapter(ArrayAdapter(this@ProfileEditActivity, android.R.layout.simple_dropdown_item_1line, masqueAlpnOptions))
            spinnerIcmpMtu.setAdapter(ArrayAdapter(this@ProfileEditActivity, android.R.layout.simple_dropdown_item_1line, icmpMtuModeOptions))
            spinnerAuthType.setAdapter(ArrayAdapter(this@ProfileEditActivity, android.R.layout.simple_dropdown_item_1line, authTypes.map {
                if (it == Profile.AUTH_TYPE_PASSWORD) getString(CoreR.string.auth_password) else getString(CoreR.string.auth_key)
            }))
            spinnerFilterMode.setAdapter(ArrayAdapter(this@ProfileEditActivity, android.R.layout.simple_dropdown_item_1line, filterModes))
            spinnerUdpgwVersion.setAdapter(ArrayAdapter(this@ProfileEditActivity, android.R.layout.simple_dropdown_item_1line, udpgwVersions))
            
            spinnerAlpn.setAdapter(ArrayAdapter(this@ProfileEditActivity, android.R.layout.simple_dropdown_item_1line, alpnOptionsXhttp))
        }
    }

    private fun ensureKcpOptions(): ViewProfileKcpOptionsBinding {
        kcpOptionsBinding?.let { return it }
        return ViewProfileKcpOptionsBinding.bind(binding.stubKcpContainer.inflate()).also { options ->
            kcpOptionsBinding = options
            options.spinnerKcpCrypt.setAdapter(
                ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, kcpCryptOptions)
            )
            options.spinnerKcpMode.setAdapter(
                ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, kcpModeOptions)
            )
            options.etKcpPassword.setText(currentProfile.kcpPassword)
            options.spinnerKcpCrypt.setText(currentProfile.kcpCrypt.ifBlank { "none" }, false)
            options.etKcpDataShards.setText(currentProfile.kcpDataShards.takeIf { it > 0 }?.toString().orEmpty())
            options.etKcpParityShards.setText(currentProfile.kcpParityShards.takeIf { it > 0 }?.toString().orEmpty())
            options.spinnerKcpMode.setText(currentProfile.kcpMode.ifBlank { "fast" }, false)
            options.etKcpSndwnd.setText(currentProfile.kcpSndWnd.takeIf { it > 0 }?.toString().orEmpty())
            options.etKcpRcvwnd.setText(currentProfile.kcpRcvWnd.takeIf { it > 0 }?.toString().orEmpty())
            options.etKcpMtu.setText(currentProfile.kcpMtu.takeIf { it > 0 }?.toString().orEmpty())
            options.switchKcpNocomp.isChecked = currentProfile.kcpNoComp
            options.etKcpSmuxver.setText(currentProfile.kcpSmuxVer.takeIf { it > 0 }?.toString().orEmpty())
            options.etKcpKeepalive.setText(currentProfile.kcpKeepAlive.takeIf { it > 0 }?.toString().orEmpty())
            liveWatch(options.etKcpPassword, FieldKey.KCP_PASSWORD)
            liveWatch(options.etKcpSndwnd, FieldKey.KCP_SNDWND)
            liveWatch(options.etKcpRcvwnd, FieldKey.KCP_RCVWND)
            liveWatch(options.etKcpMtu, FieldKey.KCP_MTU)
            liveWatch(options.etKcpSmuxver, FieldKey.KCP_SMUXVER)
            liveWatch(options.etKcpKeepalive, FieldKey.KCP_KEEPALIVE)
            liveWatch(options.etKcpDataShards, FieldKey.KCP_DATA_SHARDS)
            liveWatch(options.etKcpParityShards, FieldKey.KCP_PARITY_SHARDS)
        }
    }

    private fun ensureUdpCustomOptions(): ViewProfileUdpCustomOptionsBinding {
        udpCustomOptionsBinding?.let { return it }
        return ViewProfileUdpCustomOptionsBinding.bind(binding.stubUdpCustomContainer.inflate()).also { options ->
            udpCustomOptionsBinding = options
            options.etUdpCustomPsk.setText(currentProfile.udpCustomPsk)
            options.layoutUdpCustomPsk.helperText = getString(CoreR.string.udp_custom_psk_security_hint)
            options.btnGenerateUdpCustomPsk.setOnClickListener {
                val generated = UdpCustomPskGenerator.generate()
                options.etUdpCustomPsk.setText(generated)
                options.etUdpCustomPsk.setSelection(generated.length)
                Toast.makeText(
                    this,
                    CoreR.string.udp_custom_psk_generated,
                    Toast.LENGTH_LONG,
                ).show()
            }
            options.etUdpCustomMagic.setText(currentProfile.udpCustomMagic.ifBlank { "UDPC" })
            options.etUdpCustomPaths.setText(currentProfile.udpCustomPaths.takeIf { it > 0 }?.toString().orEmpty())
            options.etUdpCustomSockets.setText(currentProfile.udpCustomSockets.takeIf { it > 0 }?.toString().orEmpty())
            options.etUdpCustomSendWindow.setText(currentProfile.udpCustomSendWindow.takeIf { it > 0 }?.toString().orEmpty())
            // myssh 152c556：路径 MTU 探测
            options.etUdpCustomMaxPkt.setText(currentProfile.udpCustomMaxPkt.takeIf { it > 0 }?.toString().orEmpty())
            options.spinnerUdpCustomMtuProbe.setAdapter(
                ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, udpMtuProbeOptions)
            )
            options.spinnerUdpCustomMtuProbe.setText(currentProfile.udpCustomMtuProbe.ifBlank { "auto" }, false)
            liveWatch(options.etUdpCustomPsk, FieldKey.UDP_PSK)
            liveWatch(options.etUdpCustomMagic, FieldKey.UDP_MAGIC)
            liveWatch(options.etUdpCustomMaxPkt, FieldKey.UDP_MAX_PKT)
            liveWatch(options.spinnerUdpCustomMtuProbe, FieldKey.UDP_MTU_PROBE)
        }
    }

    private fun openGeoTagPicker(kind: GeoTagsPickerBottomSheet.TagKind, target: com.google.android.material.textfield.TextInputEditText) {
        val current = target.text?.toString()?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() }.orEmpty()
        geoTagPickerTarget = target
        GeoTagsPickerBottomSheet.newInstance(kind, current).show(supportFragmentManager, "GeoTagsPicker")
    }

    override fun onTagsConfirmed(kind: GeoTagsPickerBottomSheet.TagKind, selected: List<String>) {
        // Fragment 旋转恢复后从 parentFragment/activity 解析本接口回传
        val target = when (kind) {
            GeoTagsPickerBottomSheet.TagKind.SITE -> geoTagPickerTarget ?: binding.etGeositeDirect
            GeoTagsPickerBottomSheet.TagKind.IP -> geoTagPickerTarget ?: binding.etGeoipDirect
        }
        target.setText(selected.joinToString(","))
    }

    private fun updateUIBasedOnSettings() {
        val selected = binding.spinnerTunnelType.text.toString()
        // 字段显隐的唯一来源：TunnelFieldSpecs（myssh docs/transports.md 的字段消费矩阵）。
        // 过去各处手写 when 导致"字段该显示没显示"的漂移，勿再新增散落的类型判断。
        val spec = TunnelFieldSpecs.forType(selected)
        val isMasque = selected == Profile.TUNNEL_TYPE_MASQUE
        val tlsActive = spec.tlsActive(binding.switchTunnelTls.isChecked)

        kcpOptionsBinding?.root?.isVisible = false
        udpCustomOptionsBinding?.root?.isVisible = false
        if (spec.kcpOptions) ensureKcpOptions().root.isVisible = true
        if (spec.udpOptions) ensureUdpCustomOptions().root.isVisible = true

        binding.apply {
            switchTunnelTls.isVisible = spec.tlsCapable
            layoutHttpPayload.isVisible = spec.httpPayload
            // raw 关 TLS → myssh 直连 ssh_addr（纯 SSH，无隧道），proxy_addr 不再使用 → 隐藏
            layoutProxyAddr.isVisible = spec.proxyAddr != ProxyAddrMode.HIDDEN &&
                (!spec.proxyAddrWhenTlsOnly || tlsActive)
            layoutCustomHost.isVisible = spec.customHost
            layoutServerName.isVisible = tlsActive

            layoutDnsTunnelServers.isVisible = spec.dnsOptions
            layoutDnsTunnelDomain.isVisible = spec.dnsOptions
            layoutDnsRecordType.isVisible = spec.dnsOptions
            switchDnsTunnelEdns0.isVisible = spec.dnsOptions
            layoutDnsTunnelPsk.isVisible = spec.dnsOptions
            layoutDnsTunnelMarker.isVisible = spec.dnsOptions

            layoutNoisePublicKey.isVisible = spec.noisePublicKey
            layoutXhttpChunkSize.isVisible = spec.xhttpOptions
            layoutXhttpStreamMode.isVisible = spec.xhttpOptions
            // myssh 24195a2
            layoutXhttpPadding.isVisible = spec.xhttpOptions
            layoutXhttpWindowSizeMb.isVisible = spec.xhttpOptions
            layoutXhttpMaxConns.isVisible = spec.xhttpOptions
            layoutXhttpMaxConcurrentPollRequests.isVisible = spec.xhttpOptions
            layoutIcmpCustomContainer.isVisible = spec.icmpOptions
            layoutHeartbeatInterval.isVisible = spec.heartbeat
            // h2tunnel 出站帧最小填充（流量混淆）：h2 家族 + masque 才消费
            layoutPaddingMinBytes.isVisible = spec.paddingOptions
            // masque 独有 ALPN 选择
            layoutMasqueAlpn.isVisible = spec.masqueAlpnOptions

            // udp_custom 支持目标端口范围；icmp_custom 对端是纯 IP（ICMP 无端口概念，docs §4.11）
            layoutProxyAddr.hint = when (spec.proxyAddr) {
                ProxyAddrMode.BARE_HOST -> getString(CoreR.string.proxy_addr_icmp_hint)
                else -> getString(CoreR.string.proxy_address)
            }
            layoutProxyAddr.helperText = when (spec.proxyAddr) {
                ProxyAddrMode.HOST_PORT_RANGE -> getString(CoreR.string.proxy_addr_udp_custom_hint)
                else -> null
            }

            switchEnableCustomPath.isVisible = isMasque
            layoutCustomPath.isVisible = spec.customPath && (!isMasque || switchEnableCustomPath.isChecked)

            // ALPN：仅 xhttp 消费该字段（docs §5）；raw/ws/quic 的 ALPN 均固定不可配
            layoutAlpn.isVisible = spec.alpn

            switchDisableStatusCheck.isVisible = spec.disableStatusCheck
            // 代理鉴权与 TLS 无关：tunnel_ws.go / tunnel_h2.go 的凭据注入在公共路径上
            // xhttp 的鉴权是 SDK 无条件读取的 PSK，开关已被忽略 ⇒ 隐藏，避免误导
            switchAuthRequired.isVisible = spec.proxyAuth != ProxyAuthMode.NONE && !spec.proxyAuthAlwaysRequired

            updateProxyAuthVisibility()

            layoutRowVerifyCertFingerprint.isVisible = tlsActive
            layoutCertFingerprint.isVisible = tlsActive && switchVerifyCertFingerprint.isChecked
            // 详情/获取按钮行与指纹输入框同一开关、同一 TLS 门控，显隐保持一致
            layoutCertFpActions.isVisible = tlsActive && switchVerifyCertFingerprint.isChecked
        }
        if (!bindingInProgress) applyLiveErrors(null)
    }

    private fun updateProxyAuthVisibility() {
        val spec = TunnelFieldSpecs.forType(binding.spinnerTunnelType.text.toString())
        // myssh 24195a2：xhttp 忽略开关，token 恒为必填 PSK，输入框必须始终可见
        val always = spec.proxyAuthAlwaysRequired
        val isEnabled = always || (binding.switchAuthRequired.isVisible && binding.switchAuthRequired.isChecked)

        binding.layoutAuthToken.isVisible = isEnabled && spec.proxyAuth == ProxyAuthMode.BEARER
        binding.layoutAuthUser.isVisible = !always && isEnabled && spec.proxyAuth == ProxyAuthMode.USER_PASS
        binding.layoutAuthPass.isVisible = !always && isEnabled && spec.proxyAuth == ProxyAuthMode.USER_PASS
        binding.layoutAuthToken.helperText =
            if (always) getString(CoreR.string.xhttp_psk_required) else null
    }

    private fun updateAuthTypeVisibility(authType: String) {
        val isKey = authType == Profile.AUTH_TYPE_PRIVATEKEY
        binding.apply {
            layoutPass.isVisible = !isKey
            layoutPrivateKey.isVisible = isKey
            layoutKeyPass.isVisible = isKey
        }
    }

    // ── 实时校验管线（与保存共用 FieldRules.compute，规则只写一遍） ──────────
    private var bindingInProgress = true
    private val touchedKeys = mutableSetOf<FieldKey>()

    private fun liveWatch(editText: android.widget.EditText?, key: FieldKey) {
        editText?.doAfterTextChanged {
            if (bindingInProgress) return@doAfterTextChanged
            touchedKeys += key
            applyLiveErrors(setOf(key))
        }
    }

    /** 规则字段 → TextInputLayout（选项组未 inflate 时返回 null，跳过该字段） */
    private fun layoutFor(key: FieldKey): com.google.android.material.textfield.TextInputLayout? = when (key) {
        FieldKey.SSH_ADDR -> binding.layoutSshAddr
        FieldKey.PROXY_ADDR -> binding.layoutProxyAddr
        FieldKey.SERVER_NAME -> binding.layoutServerName
        FieldKey.CUSTOM_PATH -> binding.layoutCustomPath
        FieldKey.DNS_SERVERS -> binding.layoutDnsTunnelServers
        FieldKey.DNS_DOMAIN -> binding.layoutDnsTunnelDomain
        FieldKey.DNS_RECORD_TYPE -> binding.layoutDnsRecordType
        FieldKey.DNS_PSK -> binding.layoutDnsTunnelPsk
        FieldKey.DNS_MARKER -> binding.layoutDnsTunnelMarker
        FieldKey.NOISE_KEY -> binding.layoutNoisePublicKey
        FieldKey.HTTP_PAYLOAD -> binding.layoutHttpPayload
        FieldKey.CHUNK_SIZE -> binding.layoutXhttpChunkSize
        FieldKey.XHTTP_PADDING -> binding.layoutXhttpPadding
        FieldKey.XHTTP_WINDOW_SIZE -> binding.layoutXhttpWindowSizeMb
        FieldKey.XHTTP_MAX_CONNS -> binding.layoutXhttpMaxConns
        FieldKey.XHTTP_MAX_CONCURRENT_POLL_REQUESTS -> binding.layoutXhttpMaxConcurrentPollRequests
        FieldKey.HEARTBEAT -> binding.layoutHeartbeatInterval
        FieldKey.AUTH_USER -> binding.layoutAuthUser
        FieldKey.AUTH_PASS -> binding.layoutAuthPass
        FieldKey.AUTH_TOKEN -> binding.layoutAuthToken
        FieldKey.SSH_FINGERPRINT -> binding.layoutSshFingerprint
        FieldKey.CERT_FINGERPRINT -> binding.layoutCertFingerprint
        FieldKey.PADDING_MIN_BYTES -> binding.layoutPaddingMinBytes
        FieldKey.MASQUE_ALPN -> binding.layoutMasqueAlpn
        FieldKey.ICMP_PSK -> binding.layoutIcmpPsk
        FieldKey.ICMP_MAGIC -> binding.layoutIcmpMagic
        FieldKey.UDP_PSK -> udpCustomOptionsBinding?.layoutUdpCustomPsk
        FieldKey.UDP_MAGIC -> udpCustomOptionsBinding?.layoutUdpCustomMagic
        FieldKey.UDP_MAX_PKT -> udpCustomOptionsBinding?.layoutUdpCustomMaxPkt
        FieldKey.UDP_MTU_PROBE -> udpCustomOptionsBinding?.layoutUdpCustomMtuProbe
        FieldKey.KCP_PASSWORD -> kcpOptionsBinding?.layoutKcpPassword
        FieldKey.KCP_SNDWND -> kcpOptionsBinding?.layoutKcpSndwnd
        FieldKey.KCP_RCVWND -> kcpOptionsBinding?.layoutKcpRcvwnd
        FieldKey.KCP_MTU -> kcpOptionsBinding?.layoutKcpMtu
        FieldKey.KCP_SMUXVER -> kcpOptionsBinding?.layoutKcpSmuxver
        FieldKey.KCP_KEEPALIVE -> kcpOptionsBinding?.layoutKcpKeepalive
        FieldKey.KCP_DATA_SHARDS -> kcpOptionsBinding?.layoutKcpDataShards
        FieldKey.KCP_PARITY_SHARDS -> kcpOptionsBinding?.layoutKcpParityShards
    }

    /** keys=null → 刷新全部已 touched 字段；否则只刷新交集（隐藏字段顺带清错误）。 */
    private fun applyLiveErrors(keys: Set<FieldKey>?) {
        val verdict = FieldRules.compute(buildInputs())
        val targets = (keys ?: touchedKeys) + FieldKey.values().filter { layoutFor(it)?.error != null }.toSet()
        for (key in targets) {
            val layout = layoutFor(key) ?: continue
            if (key !in touchedKeys && verdict.errors[key] == null) continue
            layout.error = if (layout.isVisible) verdict.errors[key]?.let { getString(it) } else null
        }
    }

    private fun buildInputs(): FieldInputs {
        val b = binding
        val spec = TunnelFieldSpecs.forType(b.spinnerTunnelType.text.toString())
        val kcp = kcpOptionsBinding
        val udp = udpCustomOptionsBinding
        return FieldInputs(
            spec = spec,
            tlsActive = spec.tlsActive(b.switchTunnelTls.isChecked),
            sshAddr = b.etSshAddr.text.toString().trim(),
            proxyAddr = b.etProxyAddr.text.toString().trim(),
            serverName = b.etServerName.text.toString().trim(),
            customPath = b.etCustomPath.text.toString().trim(),
            // 直接取控件自身的可见性，让「校验」与「显示」由同一个表达式驱动
            customPathVisible = b.layoutCustomPath.isVisible,
            dnsServers = b.etDnsTunnelServers.text.toString().trim(),
            dnsDomain = b.etDnsTunnelDomain.text.toString().trim(),
            dnsRecordType = b.spinnerDnsRecordType.text.toString(),
            dnsPsk = b.etDnsTunnelPsk.text.toString().trim(),
            dnsMarker = b.etDnsTunnelMarker.text.toString().trim(),
            noisePublicKey = b.etNoisePublicKey.text.toString().trim(),
            udpPsk = udp?.etUdpCustomPsk?.text?.toString()?.trim() ?: currentProfile.udpCustomPsk,
            udpMagic = udp?.etUdpCustomMagic?.text?.toString()?.trim() ?: currentProfile.udpCustomMagic,
            udpMaxPkt = udp?.etUdpCustomMaxPkt?.text?.toString()?.trim().orEmpty(),
            udpMtuProbe = udp?.spinnerUdpCustomMtuProbe?.text?.toString()?.trim().orEmpty(),
            icmpPsk = b.etIcmpPsk.text.toString().trim(),
            icmpMagic = b.etIcmpMagic.text.toString().trim(),
            kcpPassword = kcp?.etKcpPassword?.text?.toString()?.trim() ?: currentProfile.kcpPassword,
            kcpSndwnd = kcp?.etKcpSndwnd?.text?.toString()?.trim().orEmpty(),
            kcpRcvwnd = kcp?.etKcpRcvwnd?.text?.toString()?.trim().orEmpty(),
            kcpMtu = kcp?.etKcpMtu?.text?.toString()?.trim().orEmpty(),
            kcpSmuxver = kcp?.etKcpSmuxver?.text?.toString()?.trim().orEmpty(),
            kcpKeepalive = kcp?.etKcpKeepalive?.text?.toString()?.trim().orEmpty(),
            kcpDataShards = kcp?.etKcpDataShards?.text?.toString()?.trim().orEmpty(),
            kcpParityShards = kcp?.etKcpParityShards?.text?.toString()?.trim().orEmpty(),
            httpPayload = b.etHttpPayload.text.toString().trim(),
            authEnabled = b.switchAuthRequired.isChecked,
            authUser = b.etAuthUser.text.toString().trim(),
            authPass = b.etAuthPass.text.toString().trim(),
            authToken = b.etAuthToken.text.toString().trim(),
            verifySshFp = b.switchVerifySshFingerprint.isChecked,
            sshFingerprint = b.etSshFingerprint.text.toString().trim(),
            verifyCertFp = b.switchVerifyCertFingerprint.isChecked,
            certFingerprint = b.etCertFingerprint.text.toString().trim(),
            chunkSize = b.etXhttpChunkSize.text.toString().trim(),
            heartbeat = b.etHeartbeatInterval.text.toString().trim(),
            paddingMinBytes = b.etPaddingMinBytes.text.toString().trim(),
            masqueAlpn = b.spinnerMasqueAlpn.text.toString().trim(),
            xhttpPadding = b.etXhttpPadding.text.toString().trim(),
            xhttpWindowSizeMB = b.etXhttpWindowSizeMb.text.toString().trim(),
            xhttpMaxConns = b.etXhttpMaxConns.text.toString().trim(),
            xhttpMaxConcurrentPollRequests = b.etXhttpMaxConcurrentPollRequests.text.toString().trim(),
            sshPassFallbackAvailable = b.etPass.text.toString().isNotEmpty() || currentProfile.pass.isNotEmpty()
        )
    }

    private fun validateAndSave() {
        // 保存校验 = 实时校验同一份 FieldRules（全量应用，不筛 touched）
        val inputs = buildInputs()
        val verdict = FieldRules.compute(inputs)
        val selectedTunnel = binding.spinnerTunnelType.text.toString()
        val isDns = inputs.spec.dnsOptions
        val isUdpCustom = inputs.spec.udpOptions
        val isMasque = selectedTunnel == Profile.TUNNEL_TYPE_MASQUE
        val publicKey = binding.etNoisePublicKey.text.toString().trim()

        var firstErrorView: View? = null

        fun setError(layout: com.google.android.material.textfield.TextInputLayout, errorRes: Int) {
            layout.error = getString(errorRes)
            if (firstErrorView == null) firstErrorView = layout.editText ?: layout
        }

        for (key in FieldKey.values()) {
            val layout = layoutFor(key) ?: continue
            val res = verdict.errors[key]
            if (res != null) setError(layout, res) else layout.error = null
        }

        // SSH 凭据校验涉及原生调用（checkIfKeyEncrypted/validatePassphrase），在规则层之外
        val isKeyAuth = binding.spinnerAuthType.text.toString() == getString(CoreR.string.auth_key)
        if (isKeyAuth) {
            val privateKey = binding.etPrivateKey.text.toString()
            when {
                privateKey.isBlank() -> setError(binding.layoutPrivateKey, CoreR.string.error_field_required)
                !privateKey.contains("BEGIN") || !privateKey.contains("PRIVATE KEY") ->
                    setError(binding.layoutPrivateKey, CoreR.string.error_invalid_private_key)
                else -> {
                    // 三态判定收口 [ProfileKeyValidator]（与 Home / 快捷动作共用一份）。
                    // 这里与另两处的差别只在**提示挂在哪个输入框**，判定逻辑必须一致 ——
                    // 旧代码三处各写一遍，其中一处让 JNI 异常直接放行。
                    val checkResult = ProfileKeyValidator.validate(
                        privateKey = privateKey,
                        // 口令优先取用户刚输入的，编辑既有节点时回落到已存的密文
                        keyPass = binding.etKeyPass.text.toString().ifEmpty { currentProfile.keyPass },
                    )
                    when (checkResult) {
                        ProfileKeyValidator.Result.PassphraseInvalid ->
                            setError(binding.layoutKeyPass, CoreR.string.error_invalid_key_password)
                        ProfileKeyValidator.Result.PrivateKeyUnusable ->
                            setError(binding.layoutPrivateKey, CoreR.string.error_invalid_private_key)
                        else -> Unit
                    }
                }
            }
        } else if (binding.etPass.text.toString().isBlank() && currentProfile.pass.isEmpty()) {
            setError(binding.layoutPass, CoreR.string.error_field_required)
        }

        firstErrorView?.let { errorView ->
            errorView.requestFocus()
            scrollToFocusedView(errorView)
            return
        }

        // myssh 仅告警不阻断的项（短 PSK、xhttp 无指纹）：保存放行后以 Toast 呈现
        val warningMsg = verdict.warnings.values.firstOrNull()?.let { getString(it) }

        if (isSaveInProgress) return

        // 4. Save
        val isEdit = profileId != null
        val kcpOptions = kcpOptionsBinding
        val udpOptions = udpCustomOptionsBinding
        val updatedProfile = currentProfile.copy(
            name = binding.etName.text.toString().trim().ifBlank { getString(CoreR.string.node_new_name) },
            sshAddr = binding.etSshAddr.text.toString().trim(),
            note = binding.etNote.text.toString().trim(),
            user = binding.etUser.text.toString().trim(),
            authType = if (isKeyAuth) Profile.AUTH_TYPE_PRIVATEKEY else Profile.AUTH_TYPE_PASSWORD,
            pass = binding.etPass.text.toString().ifEmpty { currentProfile.pass },
            privateKey = binding.etPrivateKey.text.toString(),
            keyPass = if (binding.etKeyPass.text.toString().isNotEmpty()) binding.etKeyPass.text.toString() else currentProfile.keyPass,
            tunnelType = binding.spinnerTunnelType.text.toString(),
            tunnelTlsEnabled = binding.switchTunnelTls.isVisible && binding.switchTunnelTls.isChecked,
            httpPayload = binding.etHttpPayload.text.toString(),
            disableStatusCheck = binding.switchDisableStatusCheck.isChecked,
            proxyAddr = binding.etProxyAddr.text.toString().trim(),
            customHost = binding.etCustomHost.text.toString().trim(),
            dnsTunnelDomain = binding.etDnsTunnelDomain.text.toString().trim(),
            dnsTunnelServers = binding.etDnsTunnelServers.text.toString().trim(),
            dnsTunnelType = if (isDns) binding.spinnerDnsRecordType.text.toString().ifBlank { "txt" } else currentProfile.dnsTunnelType,
            dnsTunnelPublicKey = if (isDns) publicKey else currentProfile.dnsTunnelPublicKey,
            dnsTunnelEDNS0 = if (isDns) binding.switchDnsTunnelEdns0.isChecked else currentProfile.dnsTunnelEDNS0,
            // ⚠️ 凭据**不 trim**：与本块其余凭据（pass / privateKey / keyPass / kcpPassword /
            // udpCustomPsk / icmpCustomPsk / proxyAuthToken / proxyAuthPass）以及 WebUI 保存路径保持一致。
            // 首尾空白是 PSK 语义的一部分；trim 还会把"只输入空格"变成空串 ⇒ 静默清空该凭据。
            // （`dnsTunnelMarker` 不是凭据，保持 trim。）
            dnsTunnelPsk = if (isDns) binding.etDnsTunnelPsk.text.toString() else currentProfile.dnsTunnelPsk,
            dnsTunnelMarker = if (isDns) binding.etDnsTunnelMarker.text.toString().trim() else currentProfile.dnsTunnelMarker,
            kcpPassword = kcpOptions?.etKcpPassword?.text?.toString() ?: currentProfile.kcpPassword,
            kcpCrypt = kcpOptions?.spinnerKcpCrypt?.text?.toString()?.ifBlank { "none" } ?: currentProfile.kcpCrypt,
            kcpMode = kcpOptions?.spinnerKcpMode?.text?.toString() ?: currentProfile.kcpMode,
            kcpSndWnd = kcpOptions?.etKcpSndwnd?.text?.toString()?.toIntOrNull()?.coerceAtLeast(0) ?: currentProfile.kcpSndWnd,
            kcpRcvWnd = kcpOptions?.etKcpRcvwnd?.text?.toString()?.toIntOrNull()?.coerceAtLeast(0) ?: currentProfile.kcpRcvWnd,
            kcpMtu = kcpOptions?.etKcpMtu?.text?.toString()?.toIntOrNull()?.coerceAtLeast(0) ?: currentProfile.kcpMtu,
            kcpNoComp = kcpOptions?.switchKcpNocomp?.isChecked ?: currentProfile.kcpNoComp,
            kcpSmuxVer = kcpOptions?.etKcpSmuxver?.text?.toString()?.toIntOrNull() ?: currentProfile.kcpSmuxVer,
            kcpKeepAlive = kcpOptions?.etKcpKeepalive?.text?.toString()?.toIntOrNull()?.coerceAtLeast(0) ?: currentProfile.kcpKeepAlive,
            kcpDataShards = kcpOptions?.let {
                it.etKcpDataShards.text.toString().toIntOrNull()?.coerceAtLeast(0) ?: 0
            } ?: currentProfile.kcpDataShards,
            kcpParityShards = kcpOptions?.let {
                it.etKcpParityShards.text.toString().toIntOrNull()?.coerceAtLeast(0) ?: 0
            } ?: currentProfile.kcpParityShards,
            udpCustomPsk = udpOptions?.etUdpCustomPsk?.text?.toString() ?: currentProfile.udpCustomPsk,
            udpCustomMagic = udpOptions?.etUdpCustomMagic?.text?.toString()?.ifBlank { "UDPC" }
                ?: currentProfile.udpCustomMagic,
            udpCustomPublicKey = if (isUdpCustom) publicKey else currentProfile.udpCustomPublicKey,
            icmpCustomPublicKey = if (selectedTunnel == Profile.TUNNEL_TYPE_ICMP_CUSTOM) publicKey else currentProfile.icmpCustomPublicKey,
            udpCustomPaths = udpOptions?.let {
                it.etUdpCustomPaths.text.toString().toIntOrNull()?.coerceAtLeast(0) ?: 0
            } ?: currentProfile.udpCustomPaths,
            udpCustomSockets = udpOptions?.let {
                it.etUdpCustomSockets.text.toString().toIntOrNull()?.coerceAtLeast(0) ?: 0
            } ?: currentProfile.udpCustomSockets,
            udpCustomSendWindow = udpOptions?.let {
                it.etUdpCustomSendWindow.text.toString().toIntOrNull()?.coerceAtLeast(0) ?: 0
            } ?: currentProfile.udpCustomSendWindow,
            udpCustomMaxPkt = udpOptions?.let {
                it.etUdpCustomMaxPkt.text.toString().toIntOrNull()?.coerceAtLeast(0) ?: 0
            } ?: currentProfile.udpCustomMaxPkt,
            udpCustomMtuProbe = udpOptions?.let {
                it.spinnerUdpCustomMtuProbe.text.toString().takeIf { it.isNotBlank() } ?: ""
            } ?: currentProfile.udpCustomMtuProbe,
            icmpCustomPsk = binding.etIcmpPsk.text.toString(),
            icmpCustomMagic = binding.etIcmpMagic.text.toString().trim(),
            // icmpCustomFamily 已从 myssh 152c556 删除（handler 不再读取），默认空串
            icmpCustomMtuMode = binding.spinnerIcmpMtu.text.toString(),
            icmpCustomMaxPayload = binding.etIcmpMaxPayload.text.toString().toIntOrNull()?.coerceAtLeast(0) ?: 0,
            icmpCustomPaceMS = binding.etIcmpPaceMs.text.toString().toIntOrNull()?.coerceAtLeast(0) ?: 0,
            icmpCustomIdRange = binding.etIcmpIdRange.text.toString().trim(),
            xhttpChunkSizeKB = binding.etXhttpChunkSize.text.toString().toIntOrNull()?.let { if (it > 0) it else 0 } ?: 0,
            // Dropdown carries the raw values ("auto"/"stream"/"poll"); unknown text falls back to auto
            xhttpStreamMode = binding.spinnerXhttpStreamMode.text.toString().takeIf { it in xhttpStreamModeOptions } ?: "auto",
            // myssh 24195a2：空串/0 = SDK 默认。padding 保留用户输入的大小写原样，
            // SDK 自身大小写不敏感；空白串归一到空串。
            xhttpPadding = binding.etXhttpPadding.text.toString().trim(),
            xhttpWindowSizeMB = binding.etXhttpWindowSizeMb.text.toString().toIntOrNull()?.coerceAtLeast(0) ?: 0,
            xhttpMaxConns = binding.etXhttpMaxConns.text.toString().toIntOrNull()?.coerceAtLeast(0) ?: 0,
            xhttpMaxConcurrentPollRequests = binding.etXhttpMaxConcurrentPollRequests.text.toString().toIntOrNull()?.coerceAtLeast(0) ?: 0,
            // Hidden on Android because the unprivileged myssh process cannot
            // use SO_BINDTODEVICE. Preserve imported/remote values verbatim.
            bindInterface = currentProfile.bindInterface,
            heartbeatIntervalMs = binding.etHeartbeatInterval.text.toString().toIntOrNull()?.coerceAtLeast(0) ?: 0,
            // myssh 152c556：h2tunnel 出站帧最小填充（负数=关闭，0=默认1420）
            paddingMinBytes = binding.etPaddingMinBytes.text.toString().toIntOrNull() ?: 0,
            // myssh 152c556：masque 独有 ALPN（"" = SDK 默认自动）
            masqueAlpn = binding.spinnerMasqueAlpn.text.toString().takeIf { it.isNotBlank() }.orEmpty(),
            serverName = binding.etServerName.text.toString().trim(),
            // Only MASQUE has an SDK default path that can optionally be overridden.
            // All other path-based tunnels always consume customPath directly.
            enableCustomPath = isMasque && binding.switchEnableCustomPath.isChecked,
            customPath = binding.etCustomPath.text.toString(),
            dnsOverride = binding.switchDnsOverride.isChecked,
            remoteDns = binding.etRemoteDns.text.toString(),
            localDns = binding.etLocalDns.text.toString(),
            udpgwVersion = binding.spinnerUdpgwVersion.text.toString(),
            udpgwAddr = binding.etUdpgwAddr.text.toString(),
            geositeDirect = binding.etGeositeDirect.text.toString(),
            geoipDirect = binding.etGeoipDirect.text.toString(),
            appFilterOverride = binding.switchAppFilterOverride.isChecked,
            filterMode = if (binding.spinnerFilterMode.text.toString() == getString(CoreR.string.filter_allow_mode)) 1 else 0,
            filterApps = binding.etFilterApps.text.toString(),
            verifyFingerprint = binding.switchVerifySshFingerprint.isChecked,
            serverFingerprint = binding.etSshFingerprint.text.toString(),
            verifyCertFingerprint = binding.switchVerifyCertFingerprint.isChecked,
            serverCertFingerprint = binding.etCertFingerprint.text.toString(),
            // ALPN 仅 xhttp 消费（docs §5）；其他类型恒清空，避免残留误导值
            alpn = if (selectedTunnel == Profile.TUNNEL_TYPE_XHTTP) binding.spinnerAlpn.text.toString().trim() else "",
            proxyAuthRequired = binding.switchAuthRequired.isChecked,
            proxyAuthToken = binding.etAuthToken.text.toString(),
            proxyAuthUser = binding.etAuthUser.text.toString(),
            proxyAuthPass = binding.etAuthPass.text.toString()
        )

        isSaveInProgress = true
        binding.btnSave.isEnabled = false
        viewModel.saveProfile(updatedProfile, isEdit)
        warningMsg?.let { Toast.makeText(this, "\u26A0 $it", Toast.LENGTH_LONG).show() }
    }

    override fun onDestroy() {
        globalFocusChangeListener?.let {
            binding.scrollView.viewTreeObserver.removeOnGlobalFocusChangeListener(it)
        }
        globalFocusChangeListener = null
        super.onDestroy()
    }

    override fun onSupportNavigateUp(): Boolean {
        confirmDiscardOrFinish()
        return true
    }

    private fun confirmDiscardOrFinish() {
        if (isSaveInProgress) return
        if (hasUnsavedChanges()) {
            MaterialAlertDialogBuilder(this)
                .setTitle(CoreR.string.unsaved_changes_title)
                .setMessage(CoreR.string.unsaved_changes_msg)
                .setPositiveButton(CoreR.string.ok) { _, _ -> finish() }
                .setNegativeButton(CoreR.string.cancel, null)
                .show()
        } else {
            finish()
        }
    }

    private fun hasUnsavedChanges(): Boolean {
        val initial = initialFormSnapshot ?: return false
        return captureFormState() != initial
    }

    private fun captureFormState(): String {
        val values = mutableListOf<String>()
        fun collect(view: View) {
            when (view) {
                is android.widget.CompoundButton -> values += "${view.id}:checked=${view.isChecked}"
                is android.widget.EditText -> values += "${view.id}:text=${view.text}"
            }
            if (view is android.view.ViewGroup) {
                for (index in 0 until view.childCount) collect(view.getChildAt(index))
            }
        }
        collect(binding.root)
        values += "profileIcon:${currentProfile.iconType}:${currentProfile.iconValue}:${currentProfile.iconValue}"
        values += "profileBackground:${currentProfile.backgroundType}:${currentProfile.backgroundColor}:${currentProfile.backgroundColorEnd}:${currentProfile.backgroundGradientAngle}:${currentProfile.backgroundImageHash}:${currentProfile.backgroundImageHash}:${currentProfile.backgroundFocusX}:${currentProfile.backgroundFocusY}"
        return values.sorted().joinToString("\\u0000")
    }

    private fun themedEditorColor(attr: Int, fallback: Int): Int {
        val value = android.util.TypedValue()
        if (!theme.resolveAttribute(attr, value, true)) return fallback
        return if (value.resourceId != 0) androidx.core.content.ContextCompat.getColor(this, value.resourceId)
            else value.data
    }

    private fun createRealNodeCardPreview(parent: ViewGroup): ItemProfileBinding {
        val cardBinding = ItemProfileBinding.inflate(layoutInflater, parent, false)
        cardBinding.root.apply {
            layoutParams = (layoutParams as? ViewGroup.MarginLayoutParams)?.apply {
                marginStart = 0
                marginEnd = 0
                topMargin = 0
                bottomMargin = 0
            } ?: ViewGroup.MarginLayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }
        return cardBinding
    }

    private fun snapshotProfileForPreview(draft: Profile): Profile {
        val liveName = binding.etName.text?.toString().orEmpty().trim()
            .ifBlank { getString(CoreR.string.profile_background_preview) }
        val liveSsh = binding.etSshAddr.text?.toString().orEmpty().trim()
            .ifBlank { "198.51.100.1:443" }
        val liveProxy = binding.etProxyAddr.text?.toString().orEmpty().trim()
            .ifBlank { liveSsh }
        val liveUser = binding.etUser.text?.toString().orEmpty().trim()
            .ifBlank { "root" }
        val selectedTunnel = binding.spinnerTunnelType.text?.toString().orEmpty().trim().lowercase()
            .takeIf { it.isNotEmpty() } ?: draft.tunnelType
        val selectedAuth = if (binding.spinnerAuthType.text?.toString() == getString(CoreR.string.auth_key)) {
            Profile.AUTH_TYPE_PRIVATEKEY
        } else if (binding.spinnerAuthType.text?.toString() == getString(CoreR.string.auth_password)) {
            Profile.AUTH_TYPE_PASSWORD
        } else {
            draft.authType
        }
        return draft.copy(
            name = liveName,
            sshAddr = liveSsh,
            proxyAddr = liveProxy,
            user = liveUser,
            tunnelType = selectedTunnel,
            tunnelTlsEnabled = binding.switchTunnelTls.isChecked,
            authType = selectedAuth,
            totalTx = if (draft.totalTx > 0 || draft.totalRx > 0) draft.totalTx else 1_500_000L,
            totalRx = if (draft.totalTx > 0 || draft.totalRx > 0) draft.totalRx else 5_400_000L,
        )
    }

    private fun styleModeButton(
        button: com.google.android.material.button.MaterialButton,
        selected: Boolean,
    ) {
        val dp1 = resources.displayMetrics.density
        button.isChecked = selected
        button.alpha = 1f
        button.strokeWidth = ((if (selected) 1.5f else 1f) * dp1).toInt()
        button.backgroundTintList = android.content.res.ColorStateList.valueOf(
            themedEditorColor(
                if (selected) com.google.android.material.R.attr.colorPrimaryContainer
                else com.google.android.material.R.attr.colorSurface,
                if (selected) Color.DKGRAY else Color.TRANSPARENT,
            )
        )
        val fg = themedEditorColor(
            if (selected) com.google.android.material.R.attr.colorOnPrimaryContainer
            else com.google.android.material.R.attr.colorOnSurface,
            Color.WHITE,
        )
        button.setTextColor(fg)
        button.iconTint = android.content.res.ColorStateList.valueOf(fg)
        button.strokeColor = android.content.res.ColorStateList.valueOf(
            themedEditorColor(
                if (selected) androidx.appcompat.R.attr.colorPrimary
                else com.google.android.material.R.attr.colorOutlineVariant,
                Color.GRAY,
            )
        )
    }

    private fun createEditorSectionCard(): com.google.android.material.card.MaterialCardView {
        val density = resources.displayMetrics.density
        return com.google.android.material.card.MaterialCardView(this).apply {
            radius = 16f * density
            cardElevation = 0f
            strokeWidth = (1f * density).toInt()
            strokeColor = themedEditorColor(com.google.android.material.R.attr.colorOutlineVariant, Color.GRAY)
            setCardBackgroundColor(
                themedEditorColor(com.google.android.material.R.attr.colorSurfaceContainerLow, Color.TRANSPARENT)
            )
        }
    }

    private fun createValueBadge(dp: (Int) -> Int): android.widget.TextView =
        android.widget.TextView(this).apply {
            textSize = 12f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(themedEditorColor(com.google.android.material.R.attr.colorOnSecondaryContainer, Color.WHITE))
            setPadding(dp(10), dp(3), dp(10), dp(3))
            background = GradientDrawable().apply {
                cornerRadius = dp(99).toFloat()
                setColor(themedEditorColor(com.google.android.material.R.attr.colorSecondaryContainer, Color.DKGRAY))
            }
        }

    private fun styleEditorDialogButtons(
        dialog: androidx.appcompat.app.AlertDialog,
        positiveButton: android.widget.Button?,
        cancelButton: android.widget.Button?,
        dp: (Int) -> Int,
    ) {
        listOfNotNull(positiveButton, cancelButton).forEach { button ->
            button.isAllCaps = false
            button.minHeight = dp(42)
            button.setPadding(dp(18), dp(6), dp(18), dp(6))
        }
        positiveButton?.apply {
            backgroundTintList = android.content.res.ColorStateList.valueOf(
                themedEditorColor(androidx.appcompat.R.attr.colorPrimary, Color.DKGRAY)
            )
            setTextColor(
                themedEditorColor(com.google.android.material.R.attr.colorOnPrimary, Color.WHITE)
            )
        }
        cancelButton?.setTextColor(
            themedEditorColor(com.google.android.material.R.attr.colorOnSurfaceVariant, Color.GRAY)
        )
    }

    private fun showProfileIconOptions() {
        iconEditorGeneration++
        iconEditorActive = true
        iconPickerSessionId = iconEditorGeneration
        iconDraft = currentProfile.copy()

        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val content = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            clipToPadding = false
            setPadding(dp(20), dp(12), dp(20), dp(12))
        }

        val previewHeading = android.widget.TextView(this).apply {
            text = getString(CoreR.string.profile_background_preview)
            textSize = 12f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(themedEditorColor(androidx.appcompat.R.attr.colorPrimary, Color.WHITE))
            setPadding(dp(2), 0, 0, dp(8))
        }
        content.addView(previewHeading)

        // 使用真实节点卡片布局（WRAP_CONTENT），高度与当前设备节点列表完全一致
        val previewCardBinding = createRealNodeCardPreview(content)
        content.addView(
            previewCardBinding.root,
            android.widget.LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(16) },
        )

        val modeHeading = android.widget.TextView(this).apply {
            text = getString(CoreR.string.profile_icon)
            textSize = 12f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(themedEditorColor(com.google.android.material.R.attr.colorOnSurfaceVariant, Color.GRAY))
            setPadding(dp(2), 0, 0, dp(8))
        }
        content.addView(modeHeading)

        val modeSection = createEditorSectionCard().apply {
            layoutParams = android.widget.LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) }
        }
        val modeGrid = android.widget.GridLayout(this).apply {
            columnCount = 2
            rowCount = 2
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        val modes = listOf(
            Triple(Profile.ICON_TYPE_DEFAULT, getString(CoreR.string.profile_icon_use_default), R.drawable.ic_person),
            Triple(Profile.ICON_TYPE_EMOJI, getString(CoreR.string.profile_icon_emoji), R.drawable.ic_star),
            Triple(Profile.ICON_TYPE_IMAGE, getString(CoreR.string.profile_icon_image), android.R.drawable.ic_menu_gallery),
            Triple(Profile.ICON_TYPE_URL, "图片 URL", R.drawable.ic_link),
        )
        val modeButtons = mutableMapOf<String, com.google.android.material.button.MaterialButton>()

        // 上下文编辑区（同一弹窗内切换，不再二次弹窗打断预览）
        val detailCard = createEditorSectionCard().apply {
            layoutParams = android.widget.LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) }
        }
        val detailContent = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }
        detailCard.addView(detailContent)

        val defaultHint = android.widget.TextView(this).apply {
            text = getString(CoreR.string.profile_icon_default)
            textSize = 13f
            setTextColor(themedEditorColor(com.google.android.material.R.attr.colorOnSurfaceVariant, Color.GRAY))
        }
        detailContent.addView(defaultHint)

        // Emoji 内嵌区
        val emojiPanel = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            visibility = View.GONE
        }
        val emojiInput = TextInputEditText(this).apply {
            hint = getString(CoreR.string.profile_icon_emoji_hint)
            textSize = 20f
            setSingleLine(true)
            setText(if (currentProfile.iconType == Profile.ICON_TYPE_EMOJI) currentProfile.iconValue else "")
        }
        val emojiField = com.google.android.material.textfield.TextInputLayout(this).apply {
            hint = getString(CoreR.string.profile_icon_emoji_title)
            boxBackgroundMode = com.google.android.material.textfield.TextInputLayout.BOX_BACKGROUND_OUTLINE
            layoutParams = android.widget.LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
            addView(emojiInput)
        }
        emojiPanel.addView(emojiField)
        val emojiPresets = android.widget.GridLayout(this).apply {
            columnCount = 5
            rowCount = 2
        }
        val emojiChipViews = mutableListOf<Pair<String, android.widget.TextView>>()
        listOf("🌐", "🇭🇰", "🇯🇵", "🇺🇸", "🇸🇬", "🇹🇼", "🇩🇪", "🇬🇧", "🚀", "⭐").forEachIndexed { index, emoji ->
            val item = android.widget.TextView(this).apply {
                text = emoji
                textSize = 22f
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    emojiInput.setText(emoji)
                    emojiInput.setSelection(emojiInput.text?.length ?: 0)
                }
                layoutParams = android.widget.GridLayout.LayoutParams(
                    android.widget.GridLayout.spec(index / 5),
                    android.widget.GridLayout.spec(index % 5, 1f),
                ).apply {
                    width = 0
                    height = dp(44)
                    setMargins(dp(3), dp(3), dp(3), dp(3))
                }
            }
            emojiChipViews += emoji to item
            emojiPresets.addView(item)
        }
        emojiPanel.addView(emojiPresets)
        detailContent.addView(emojiPanel)

        // 图片 / URL 内嵌区
        val iconImagePanel = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            visibility = View.GONE
        }
        val iconStatusRow = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = android.widget.LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
        }
        val iconProgress = android.widget.ProgressBar(this).apply {
            isIndeterminate = true
            visibility = View.GONE
            layoutParams = android.widget.LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(8) }
        }
        val iconStatusText = android.widget.TextView(this).apply {
            textSize = 13f
            setTextColor(themedEditorColor(com.google.android.material.R.attr.colorOnSurface, Color.WHITE))
            layoutParams = android.widget.LinearLayout.LayoutParams(0, -2, 1f)
        }
        iconStatusRow.addView(iconProgress)
        iconStatusRow.addView(iconStatusText)
        iconImagePanel.addView(iconStatusRow)

        val chooseLocalIcon = com.google.android.material.button.MaterialButton(
            this, null, com.google.android.material.R.attr.materialButtonTonalStyle,
        ).apply {
            text = getString(CoreR.string.profile_icon_image)
            isAllCaps = false
            cornerRadius = dp(12)
            icon = androidx.core.content.ContextCompat.getDrawable(this@ProfileEditActivity, android.R.drawable.ic_menu_gallery)
            iconPadding = dp(8)
            minHeight = dp(44)
            layoutParams = android.widget.LinearLayout.LayoutParams(-1, dp(44))
            setOnClickListener {
                iconPickerSessionId = iconEditorGeneration
                profileIconPicker.launch("image/*")
            }
        }
        iconImagePanel.addView(chooseLocalIcon)

        val iconUrlInput = TextInputEditText(this).apply {
            hint = "https://example.com/avatar.webp"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_DONE
            setSingleLine(true)
            setText(if (currentProfile.iconType == Profile.ICON_TYPE_URL) currentProfile.iconValue else "")
        }
        val iconUrlField = com.google.android.material.textfield.TextInputLayout(this).apply {
            hint = "HTTPS 图片地址"
            boxBackgroundMode = com.google.android.material.textfield.TextInputLayout.BOX_BACKGROUND_OUTLINE
            endIconMode = com.google.android.material.textfield.TextInputLayout.END_ICON_CLEAR_TEXT
            layoutParams = android.widget.LinearLayout.LayoutParams(-1, -2)
            addView(iconUrlInput)
        }
        iconImagePanel.addView(iconUrlField)
        detailContent.addView(iconImagePanel)

        var iconBitmapJob: Job? = null
        var iconBitmapGeneration = 0L
        var requestedIconSource: String? = null
        var loadedIconSource: String? = null
        var loadedIconBitmap: Bitmap? = null
        var iconLoadingRemote = false
        var iconLoadFailed = false

        lateinit var updateIconPreview: () -> Unit

        fun requestIconBitmap(source: String, remote: Boolean) {
            if (source.isBlank()) {
                iconBitmapGeneration++
                iconBitmapJob?.cancel()
                iconBitmapJob = null
                requestedIconSource = null
                loadedIconSource = null
                loadedIconBitmap = null
                iconLoadingRemote = false
                iconLoadFailed = false
                return
            }
            if (loadedIconSource == source || requestedIconSource == source) return
            val cached = if (remote) {
                SubscriptionAppearanceManager.peekProfileIconBitmap(source)
            } else {
                ProfileIconManager.peekCachedBitmap(source)
            }
            if (cached != null) {
                iconBitmapGeneration++
                iconBitmapJob?.cancel()
                iconBitmapJob = null
                requestedIconSource = null
                loadedIconSource = source
                loadedIconBitmap = cached
                iconLoadingRemote = false
                iconLoadFailed = false
                return
            }
            iconBitmapGeneration++
            val generation = iconBitmapGeneration
            iconBitmapJob?.cancel()
            requestedIconSource = source
            iconLoadingRemote = remote
            iconLoadFailed = false
            iconBitmapJob = lifecycleScope.launch {
                val bitmap = withContext(Dispatchers.IO) {
                    (if (remote) SubscriptionAppearanceManager.loadProfileIconBitmap(this@ProfileEditActivity, source)
                    else ProfileIconManager.loadBitmap(this@ProfileEditActivity, source))
                        ?.also { ProfileIconManager.shouldFitCenter(it) }
                }
                val draft = iconDraft ?: currentProfile
                val stillSelected = if (remote) {
                    draft.iconType == Profile.ICON_TYPE_URL && draft.iconValue == source
                } else {
                    draft.iconType == Profile.ICON_TYPE_IMAGE && draft.iconValue == source
                }
                if (generation == iconBitmapGeneration && iconEditorActive && stillSelected) {
                    iconLoadingRemote = false
                    if (bitmap != null) {
                        loadedIconSource = source
                        loadedIconBitmap = bitmap
                        iconLoadFailed = false
                    } else {
                        loadedIconSource = null
                        loadedIconBitmap = null
                        iconLoadFailed = remote
                    }
                    requestedIconSource = null
                    updateIconPreview()
                }
            }
        }

        val updateIconImageState: () -> Unit = {
            val draft = iconDraft ?: currentProfile
            val remote = draft.iconType == Profile.ICON_TYPE_URL
            val source = draft.iconValue
            val bitmap = loadedIconBitmap.takeIf { loadedIconSource == source }
            iconUrlField.visibility = if (remote) View.VISIBLE else View.GONE
            chooseLocalIcon.visibility = if (remote) View.GONE else View.VISIBLE
            iconProgress.visibility = if (iconImportInProgress || iconLoadingRemote) View.VISIBLE else View.GONE
            iconStatusText.text = when {
                iconImportInProgress || iconLoadingRemote -> "正在加载图片…"
                remote && iconLoadFailed -> "图片加载失败，请检查地址或网络"
                bitmap != null -> getString(CoreR.string.profile_icon_image_selected)
                remote -> "请输入公网 HTTPS 图片地址"
                else -> getString(CoreR.string.profile_icon_image)
            }
            chooseLocalIcon.isEnabled = !iconImportInProgress
            modeButtons.values.forEach { it.isEnabled = !iconImportInProgress }
            iconApplyButton?.isEnabled = !iconImportInProgress
        }

        updateIconPreview = {
            val draft = iconDraft ?: currentProfile
            val isImg = draft.iconType in setOf(Profile.ICON_TYPE_IMAGE, Profile.ICON_TYPE_URL)
            if (isImg) {
                requestIconBitmap(draft.iconValue, draft.iconType == Profile.ICON_TYPE_URL)
            } else {
                requestIconBitmap("", false)
            }
            modeButtons.forEach { (type, button) -> styleModeButton(button, type == draft.iconType) }

            defaultHint.visibility = if (draft.iconType == Profile.ICON_TYPE_DEFAULT) View.VISIBLE else View.GONE
            emojiPanel.visibility = if (draft.iconType == Profile.ICON_TYPE_EMOJI) View.VISIBLE else View.GONE
            iconImagePanel.visibility = if (isImg) View.VISIBLE else View.GONE
            if (isImg) updateIconImageState()

            val selectedBg = themedEditorColor(com.google.android.material.R.attr.colorPrimaryContainer, Color.DKGRAY)
            val normalBg = themedEditorColor(com.google.android.material.R.attr.colorSurfaceContainerHigh, Color.argb(18, 127, 127, 127))
            val selectedStroke = themedEditorColor(androidx.appcompat.R.attr.colorPrimary, Color.GRAY)
            emojiChipViews.forEach { (emoji, chip) ->
                val active = draft.iconType == Profile.ICON_TYPE_EMOJI && draft.iconValue == emoji
                chip.background = GradientDrawable().apply {
                    cornerRadius = dp(10).toFloat()
                    setColor(if (active) selectedBg else normalBg)
                    if (active) setStroke((1.5f * density).toInt().coerceAtLeast(2), selectedStroke)
                }
            }

            val iconBmp = if (isImg) loadedIconBitmap.takeIf { loadedIconSource == draft.iconValue } else null
            val previewProfile = snapshotProfileForPreview(draft)
            ProfileAdapter.bindPreviewCard(
                binding = previewCardBinding,
                profile = previewProfile,
                delayDisplay = getString(CoreR.string.latency_format, 42),
                backgroundBitmap = null,
                iconBitmap = iconBmp,
            )
        }

        modes.forEachIndexed { index, (type, label, iconRes) ->
            val button = com.google.android.material.button.MaterialButton(
                this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle,
            ).apply {
                text = label
                textSize = 13f
                isAllCaps = false
                cornerRadius = dp(12)
                isCheckable = true
                minWidth = 0
                minHeight = dp(42)
                icon = androidx.core.content.ContextCompat.getDrawable(this@ProfileEditActivity, iconRes)
                iconSize = dp(16)
                iconPadding = dp(6)
                setPadding(dp(10), 0, dp(10), 0)
                layoutParams = android.widget.GridLayout.LayoutParams(
                    android.widget.GridLayout.spec(index / 2),
                    android.widget.GridLayout.spec(index % 2, 1f),
                ).apply {
                    width = 0
                    height = dp(42)
                    setMargins(dp(4), dp(4), dp(4), dp(4))
                }
                setOnClickListener {
                    val prev = iconDraft ?: currentProfile
                    val value = when (type) {
                        Profile.ICON_TYPE_EMOJI -> emojiInput.text?.toString()?.takeIf { it.isNotBlank() }
                            ?: prev.iconValue.takeIf { prev.iconType == Profile.ICON_TYPE_EMOJI }
                            ?: "🌐"
                        Profile.ICON_TYPE_IMAGE -> prev.iconValue.takeUnless {
                            prev.iconType == Profile.ICON_TYPE_URL || prev.iconType == Profile.ICON_TYPE_EMOJI
                        }.orEmpty()
                        Profile.ICON_TYPE_URL -> iconUrlInput.text?.toString()?.trim()?.takeIf { it.isNotBlank() }
                            ?: prev.iconValue.takeIf { prev.iconType == Profile.ICON_TYPE_URL }.orEmpty()
                        else -> ""
                    }
                    if (type == Profile.ICON_TYPE_EMOJI && emojiInput.text.isNullOrBlank()) {
                        emojiInput.setText(value)
                    }
                    iconDraft = prev.copy(iconType = type, iconValue = value)
                    updateIconPreview()
                    if (type == Profile.ICON_TYPE_IMAGE && value.isBlank()) {
                        iconPickerSessionId = iconEditorGeneration
                        profileIconPicker.launch("image/*")
                    }
                }
            }
            modeButtons[type] = button
            modeGrid.addView(button)
        }
        modeSection.addView(modeGrid)
        content.addView(modeSection)
        content.addView(detailCard)

        emojiInput.doAfterTextChanged {
            val draft = iconDraft ?: currentProfile
            if (draft.iconType == Profile.ICON_TYPE_EMOJI) {
                iconDraft = draft.copy(iconValue = it?.toString().orEmpty())
                updateIconPreview()
            }
        }
        iconUrlInput.doAfterTextChanged {
            val draft = iconDraft ?: currentProfile
            if (draft.iconType == Profile.ICON_TYPE_URL) {
                iconDraft = draft.copy(iconValue = it?.toString()?.trim().orEmpty())
                loadedIconSource = null
                requestedIconSource = null
            }
        }
        iconUrlInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                updateIconPreview()
                true
            } else false
        }
        iconUrlInput.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) updateIconPreview()
        }

        iconPreviewUpdater = { updateIconPreview() }
        iconImageStateUpdater = { updateIconImageState() }
        updateIconPreview()

        val scrollContent = android.widget.ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            scrollBarStyle = View.SCROLLBARS_INSIDE_INSET
            addView(content)
        }
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(CoreR.string.profile_icon)
            .setView(scrollContent)
            .setPositiveButton(android.R.string.ok, null)
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        dialog.setOnShowListener {
            iconApplyButton = dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE)
            val cancelButton = dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_NEGATIVE)
            styleEditorDialogButtons(dialog, iconApplyButton, cancelButton, ::dp)
            iconApplyButton?.setOnClickListener {
                if (iconImportInProgress) return@setOnClickListener
                val base = iconDraft ?: currentProfile
                val draft = when (base.iconType) {
                    Profile.ICON_TYPE_EMOJI -> base.copy(iconValue = emojiInput.text?.toString().orEmpty())
                    Profile.ICON_TYPE_URL -> base.copy(iconValue = iconUrlInput.text?.toString()?.trim().orEmpty())
                    else -> base
                }
                when (draft.iconType) {
                    Profile.ICON_TYPE_EMOJI -> {
                        if (!ProfileValidation.isValidEmoji(draft.iconValue)) {
                            Toast.makeText(this, CoreR.string.profile_icon_invalid_emoji, Toast.LENGTH_SHORT).show()
                            return@setOnClickListener
                        }
                    }
                    Profile.ICON_TYPE_IMAGE -> {
                        if (draft.iconValue.isBlank()) {
                            Toast.makeText(this, CoreR.string.profile_icon_image, Toast.LENGTH_SHORT).show()
                            return@setOnClickListener
                        }
                    }
                    Profile.ICON_TYPE_URL -> {
                        if (!ProfileValidation.isSafeAppearanceUrl(draft.iconValue)) {
                            Toast.makeText(this, "只接受公网 HTTPS 图片 URL", Toast.LENGTH_LONG).show()
                            return@setOnClickListener
                        }
                    }
                }
                applyProfileIcon(draft.iconType, draft.iconValue)
                dialog.dismiss()
            }
        }
        dialog.setOnDismissListener {
            iconEditorActive = false
            iconEditorGeneration++
            iconBitmapGeneration++
            iconBitmapJob?.cancel()
            iconBitmapJob = null
            iconApplyButton = null
            iconImageStateUpdater = null
            iconPreviewUpdater = null
            iconDraft = null
        }
        dialog.show()
        dialog.window?.let { window ->
            window.setLayout(
                (resources.displayMetrics.widthPixels * 0.94f).toInt(),
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }
    }

    private fun applyProfileIcon(type: String, value: String) {
        currentProfile = currentProfile.copy(
            iconType = type,
            iconValue = value
        )
        renderProfileIcon(currentProfile)
    }

    private fun importProfileIcon(uri: Uri, sessionId: Long) {
        if (iconImportInProgress) return
        iconImportInProgress = true
        binding.btnProfileIcon.isEnabled = false
        iconImageStateUpdater?.invoke()
        lifecycleScope.launch {
            try {
                val digest = withContext(Dispatchers.IO) {
                    ProfileIconManager.importImage(this@ProfileEditActivity, uri)
                }
                if (iconEditorActive && sessionId == iconEditorGeneration) {
                    iconDraft = (iconDraft ?: currentProfile).copy(
                        iconType = Profile.ICON_TYPE_IMAGE,
                        iconValue = digest,
                    )
                    iconPreviewUpdater?.invoke()
                } else {
                    applyProfileIcon(Profile.ICON_TYPE_IMAGE, digest)
                }
            } catch (error: Exception) {
                Toast.makeText(
                    this@ProfileEditActivity,
                    getString(CoreR.string.profile_icon_import_failed, error.localizedMessage ?: ""),
                    Toast.LENGTH_LONG
                ).show()
            } finally {
                iconImportInProgress = false
                binding.btnProfileIcon.isEnabled = true
                iconImageStateUpdater?.invoke()
            }
        }
    }

    private fun renderProfileIcon(profile: Profile) {
        val fallbackInitial = binding.etName.text?.toString()?.trim()?.firstOrNull()?.uppercaseChar()?.toString()
            ?: profile.name.trim().firstOrNull()?.uppercaseChar()?.toString()
            ?: "🌐"
        fun showAvatarBitmap(bitmap: Bitmap) {
            binding.ivProfileIconPreview.scaleType = if (ProfileIconManager.shouldFitCenter(bitmap)) {
                android.widget.ImageView.ScaleType.FIT_CENTER
            } else {
                android.widget.ImageView.ScaleType.CENTER_CROP
            }
            binding.tvProfileIconPreview.isVisible = false
            binding.ivProfileIconPreview.setImageBitmap(bitmap)
            binding.ivProfileIconPreview.isVisible = true
        }
        binding.ivProfileIconPreview.setImageDrawable(null)
        binding.ivProfileIconPreview.isVisible = false
        binding.tvProfileIconPreview.isVisible = true
        when (profile.iconType) {
            Profile.ICON_TYPE_EMOJI -> {
                binding.tvProfileIconPreview.text = profile.iconValue
                binding.tvProfileIconSummary.text = getString(
                    CoreR.string.profile_icon_emoji_selected, profile.iconValue
                )
            }
            Profile.ICON_TYPE_URL -> {
                val url = profile.iconValue
                binding.tvProfileIconPreview.text = fallbackInitial
                binding.tvProfileIconSummary.text = "远程图片：$url"
                val cached = SubscriptionAppearanceManager.peekProfileIconBitmap(url)
                if (cached != null) {
                    showAvatarBitmap(cached)
                } else {
                    lifecycleScope.launch {
                        val bitmap = withContext(Dispatchers.IO) {
                            SubscriptionAppearanceManager.loadProfileIconBitmap(this@ProfileEditActivity, url)
                                ?.also { ProfileIconManager.shouldFitCenter(it) }
                        }
                        if (currentProfile.iconType == Profile.ICON_TYPE_URL && currentProfile.iconValue == url && bitmap != null) {
                            showAvatarBitmap(bitmap)
                        }
                    }
                }
            }
            Profile.ICON_TYPE_IMAGE -> {
                val digest = profile.iconValue
                binding.tvProfileIconPreview.text = fallbackInitial
                binding.tvProfileIconSummary.text = getString(CoreR.string.profile_icon_image_selected)
                val cached = ProfileIconManager.peekCachedBitmap(digest)
                if (cached != null) {
                    showAvatarBitmap(cached)
                } else {
                    lifecycleScope.launch {
                        val bitmap = withContext(Dispatchers.IO) {
                            ProfileIconManager.loadBitmap(this@ProfileEditActivity, digest)
                                ?.also { ProfileIconManager.shouldFitCenter(it) }
                        }
                        if (currentProfile.iconType == Profile.ICON_TYPE_IMAGE &&
                            currentProfile.iconValue == digest && bitmap != null
                        ) {
                            showAvatarBitmap(bitmap)
                        }
                    }
                }
            }
            else -> {
                binding.tvProfileIconPreview.text = fallbackInitial
                binding.tvProfileIconSummary.text = getString(CoreR.string.profile_icon_default)
            }
        }
    }

    private fun launchProfileBackgroundPicker() {
        backgroundPickerSessionId = backgroundEditorGeneration
        profileBackgroundPicker.launch("image/*")
    }

    private fun showProfileBackgroundEditor() {
        backgroundEditorGeneration++
        backgroundEditorActive = true
        backgroundDraft = currentProfile.copy()
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val content = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            clipToPadding = false
            setPadding(dp(20), dp(12), dp(20), dp(12))
        }
        fun themedColor(attr: Int, fallback: Int): Int = themedEditorColor(attr, fallback)

        val previewHeading = android.widget.TextView(this).apply {
            text = getString(CoreR.string.profile_background_preview)
            textSize = 12f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(themedColor(androidx.appcompat.R.attr.colorPrimary, Color.WHITE))
            setPadding(dp(2), 0, 0, dp(8))
        }
        content.addView(previewHeading)

        // 使用真实节点卡片布局（WRAP_CONTENT），高度与当前设备节点列表完全一致
        val previewCardBinding = createRealNodeCardPreview(content)
        content.addView(
            previewCardBinding.root,
            android.widget.LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(16) },
        )

        lateinit var updatePreview: () -> Unit
        val modeHeading = android.widget.TextView(this).apply {
            text = getString(CoreR.string.profile_background_customize)
            textSize = 12f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(themedColor(com.google.android.material.R.attr.colorOnSurfaceVariant, Color.GRAY))
            setPadding(dp(2), 0, 0, dp(8))
        }
        content.addView(modeHeading)

        val modeSection = createEditorSectionCard().apply {
            layoutParams = android.widget.LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) }
        }
        val modeRows = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        val modeRow1 = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            layoutParams = android.widget.LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) }
        }
        val modeRow2 = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
        }
        val row1Modes = listOf(
            Triple(Profile.BACKGROUND_TYPE_DEFAULT, getString(CoreR.string.profile_background_default), null),
            Triple(Profile.BACKGROUND_TYPE_SOLID, getString(CoreR.string.profile_background_solid), R.drawable.ic_palette),
            Triple(Profile.BACKGROUND_TYPE_GRADIENT, getString(CoreR.string.profile_background_gradient), R.drawable.ic_palette),
        )
        val row2Modes = listOf(
            Triple(Profile.BACKGROUND_TYPE_IMAGE, getString(CoreR.string.profile_background_image), android.R.drawable.ic_menu_gallery),
            Triple(Profile.BACKGROUND_TYPE_URL, "网络图片 URL", R.drawable.ic_link),
        )
        val modeButtons = mutableMapOf<String, com.google.android.material.button.MaterialButton>()

        fun addModeButtonsToRow(
            row: android.widget.LinearLayout,
            items: List<Triple<String, String, Int?>>,
        ) {
            items.forEachIndexed { idx, (type, label, iconRes) ->
                val button = com.google.android.material.button.MaterialButton(
                    this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle,
                ).apply {
                    text = label
                    textSize = 12.5f
                    isAllCaps = false
                    cornerRadius = dp(12)
                    isCheckable = true
                    minWidth = 0
                    minHeight = dp(40)
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    if (iconRes != null) {
                        icon = androidx.core.content.ContextCompat.getDrawable(this@ProfileEditActivity, iconRes)
                        iconSize = dp(15)
                        iconPadding = dp(5)
                    }
                    setPadding(dp(8), 0, dp(8), 0)
                    layoutParams = android.widget.LinearLayout.LayoutParams(0, dp(40), 1f).apply {
                        if (idx < items.lastIndex) marginEnd = dp(6)
                    }
                    setOnClickListener {
                        val previous = backgroundDraft ?: currentProfile
                        val source = when (type) {
                            Profile.BACKGROUND_TYPE_IMAGE ->
                                previous.backgroundImageHash.takeUnless { previous.backgroundType == Profile.BACKGROUND_TYPE_URL }.orEmpty()
                            Profile.BACKGROUND_TYPE_URL ->
                                previous.backgroundImageHash.takeUnless { previous.backgroundType == Profile.BACKGROUND_TYPE_IMAGE }.orEmpty()
                            else -> previous.backgroundImageHash
                        }
                        backgroundDraft = previous.copy(
                            backgroundType = type,
                            backgroundImageHash = source,
                            backgroundFocusX = if (type == Profile.BACKGROUND_TYPE_URL) 0.5f else previous.backgroundFocusX,
                            backgroundFocusY = if (type == Profile.BACKGROUND_TYPE_URL) 0.5f else previous.backgroundFocusY,
                        )
                        updatePreview()
                        if (type == Profile.BACKGROUND_TYPE_IMAGE && source.isBlank()) {
                            launchProfileBackgroundPicker()
                        }
                    }
                }
                modeButtons[type] = button
                row.addView(button)
            }
        }
        addModeButtonsToRow(modeRow1, row1Modes)
        addModeButtonsToRow(modeRow2, row2Modes)
        modeRows.addView(modeRow1)
        modeRows.addView(modeRow2)
        modeSection.addView(modeRows)
        content.addView(modeSection)

        fun colorInput(initial: String) = TextInputEditText(this).apply {
            setText(initial)
            textSize = 14f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            setSingleLine(true)
        }
        val startColor = colorInput(backgroundDraft?.backgroundColor ?: "#263449")
        val endColor = colorInput(backgroundDraft?.backgroundColorEnd ?: "#111827")
        val startColorField = com.google.android.material.textfield.TextInputLayout(this).apply {
            hint = getString(CoreR.string.profile_background_color_start)
            boxBackgroundMode = com.google.android.material.textfield.TextInputLayout.BOX_BACKGROUND_OUTLINE
            addView(startColor)
        }
        val endColorField = com.google.android.material.textfield.TextInputLayout(this).apply {
            hint = getString(CoreR.string.profile_background_color_end)
            boxBackgroundMode = com.google.android.material.textfield.TextInputLayout.BOX_BACKGROUND_OUTLINE
            addView(endColor)
        }
        // Keep color-only controls together so image mode can hide the whole palette.
        val colorControlsPanel = createEditorSectionCard().apply {
            layoutParams = android.widget.LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(12)
            }
        }
        val colorControlsContent = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        val colorRow = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = android.widget.LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
        }
        colorRow.addView(startColorField, android.widget.LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) })
        colorRow.addView(endColorField, android.widget.LinearLayout.LayoutParams(0, -2, 1f))
        colorControlsContent.addView(colorRow)

        var paletteTarget = 0
        val paletteTargetRow = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(4))
        }
        lateinit var endTarget: com.google.android.material.button.MaterialButton
        lateinit var startTarget: com.google.android.material.button.MaterialButton
        startTarget = com.google.android.material.button.MaterialButton(
            this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle,
        ).apply {
            text = getString(CoreR.string.profile_background_color_start)
            isAllCaps = false
            textSize = 12f
            cornerRadius = dp(10)
            minHeight = dp(36)
            isCheckable = true
            isChecked = true
            layoutParams = android.widget.LinearLayout.LayoutParams(0, dp(36), 1f).apply { marginEnd = dp(8) }
            setOnClickListener {
                paletteTarget = 0
                styleModeButton(startTarget, true)
                styleModeButton(endTarget, false)
                updatePreview()
            }
        }
        endTarget = com.google.android.material.button.MaterialButton(
            this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle,
        ).apply {
            text = getString(CoreR.string.profile_background_color_end)
            isAllCaps = false
            textSize = 12f
            cornerRadius = dp(10)
            minHeight = dp(36)
            isCheckable = true
            layoutParams = android.widget.LinearLayout.LayoutParams(0, dp(36), 1f)
            setOnClickListener {
                paletteTarget = 1
                styleModeButton(endTarget, true)
                styleModeButton(startTarget, false)
                updatePreview()
            }
        }
        paletteTargetRow.addView(startTarget)
        paletteTargetRow.addView(endTarget)
        colorControlsContent.addView(paletteTargetRow)

        val paletteScroll = android.widget.HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
        }
        val paletteRow = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(8), dp(2), dp(6))
        }
        val swatchViews = mutableListOf<Pair<String, View>>()
        listOf(
            "#2563EB", "#0F766E", "#7C3AED", "#BE123C", "#B45309",
            "#1E293B", "#0F172A", "#312E81", "#065F46", "#831843",
            "#334155", "#64748B", "#0891B2", "#65A30D",
        ).forEach { hex ->
            val swatch = View(this).apply {
                contentDescription = hex
                isClickable = true
                isFocusable = true
                setOnClickListener { if (paletteTarget == 0) startColor.setText(hex) else endColor.setText(hex) }
                layoutParams = android.widget.LinearLayout.LayoutParams(dp(34), dp(34)).apply {
                    marginEnd = dp(10)
                }
            }
            swatchViews += hex to swatch
            paletteRow.addView(swatch)
        }
        paletteScroll.addView(paletteRow)
        colorControlsContent.addView(paletteScroll)

        val angleHeaderRow = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, 0)
        }
        val angleLabel = android.widget.TextView(this).apply {
            textSize = 12f
            setTextColor(themedColor(com.google.android.material.R.attr.colorOnSurfaceVariant, Color.GRAY))
            layoutParams = android.widget.LinearLayout.LayoutParams(0, -2, 1f)
        }
        val angleValueBadge = createValueBadge(::dp)
        angleHeaderRow.addView(angleLabel)
        angleHeaderRow.addView(angleValueBadge)
        val angle = Slider(this).apply {
            valueFrom = 0f
            valueTo = 360f
            value = (backgroundDraft?.backgroundGradientAngle ?: 135).coerceIn(0, 360).toFloat()
            labelBehavior = com.google.android.material.slider.LabelFormatter.LABEL_GONE
        }
        colorControlsContent.addView(angleHeaderRow)
        colorControlsContent.addView(angle)
        colorControlsPanel.addView(colorControlsContent)
        content.addView(colorControlsPanel)

        val imagePanel = createEditorSectionCard().apply {
            layoutParams = android.widget.LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(12)
            }
        }
        val imagePanelContent = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }
        val imageHeaderRow = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = android.widget.LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
        }
        val imageThumb = android.widget.ImageView(this).apply {
            scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(themedColor(com.google.android.material.R.attr.colorSurfaceVariant, Color.DKGRAY))
            }
            clipToOutline = true
            visibility = View.GONE
            layoutParams = android.widget.LinearLayout.LayoutParams(dp(56), dp(42)).apply { marginEnd = dp(12) }
        }
        val imageProgress = android.widget.ProgressBar(this).apply {
            isIndeterminate = true
            visibility = View.GONE
            layoutParams = android.widget.LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(8) }
        }
        val imageStatus = android.widget.TextView(this).apply {
            textSize = 13f
            setTextColor(themedColor(com.google.android.material.R.attr.colorOnSurface, Color.WHITE))
            maxLines = 2
            layoutParams = android.widget.LinearLayout.LayoutParams(0, -2, 1f)
        }
        imageHeaderRow.addView(imageThumb)
        imageHeaderRow.addView(imageProgress)
        imageHeaderRow.addView(imageStatus)
        imagePanelContent.addView(imageHeaderRow)

        val backgroundUrlInput = TextInputEditText(this).apply {
            hint = "https://example.com/background.webp"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_DONE
            setSingleLine(true)
            setText(if (backgroundDraft?.backgroundType == Profile.BACKGROUND_TYPE_URL) backgroundDraft?.backgroundImageHash.orEmpty() else "")
        }
        val backgroundUrlField = com.google.android.material.textfield.TextInputLayout(this).apply {
            hint = "HTTPS 背景图片地址"
            boxBackgroundMode = com.google.android.material.textfield.TextInputLayout.BOX_BACKGROUND_OUTLINE
            endIconMode = com.google.android.material.textfield.TextInputLayout.END_ICON_CLEAR_TEXT
            layoutParams = android.widget.LinearLayout.LayoutParams(-1, -2)
            addView(backgroundUrlInput)
        }
        imagePanelContent.addView(backgroundUrlField)

        val imageActionsRow = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val chooseImage = com.google.android.material.button.MaterialButton(
            this, null, com.google.android.material.R.attr.materialButtonTonalStyle,
        ).apply {
            text = getString(CoreR.string.profile_background_choose_image)
            isAllCaps = false
            cornerRadius = dp(12)
            icon = androidx.core.content.ContextCompat.getDrawable(this@ProfileEditActivity, android.R.drawable.ic_menu_gallery)
            iconPadding = dp(8)
            minHeight = dp(42)
            layoutParams = android.widget.LinearLayout.LayoutParams(0, dp(42), 1f)
            setOnClickListener { launchProfileBackgroundPicker() }
        }
        val clearImage = com.google.android.material.button.MaterialButton(
            this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle,
        ).apply {
            text = getString(CoreR.string.profile_background_default)
            isAllCaps = false
            cornerRadius = dp(12)
            minHeight = dp(42)
            layoutParams = android.widget.LinearLayout.LayoutParams(-2, dp(42)).apply { marginStart = dp(8) }
            setOnClickListener {
                backgroundDraft = (backgroundDraft ?: currentProfile).copy(
                    backgroundType = Profile.BACKGROUND_TYPE_DEFAULT,
                    backgroundImageHash = "",
                )
                updatePreview()
            }
        }
        imageActionsRow.addView(chooseImage)
        imageActionsRow.addView(clearImage)
        imagePanelContent.addView(imageActionsRow)
        imagePanel.addView(imagePanelContent)
        content.addView(imagePanel)

        val focusControls = createEditorSectionCard().apply {
            layoutParams = android.widget.LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(4)
            }
        }
        val focusControlsContent = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(10))
        }
        fun createFocusHeaderRow(labelView: android.widget.TextView, badge: android.widget.TextView) =
            android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(labelView, android.widget.LinearLayout.LayoutParams(0, -2, 1f))
                addView(badge)
            }
        val focusXLabel = android.widget.TextView(this).apply {
            textSize = 12f
            setTextColor(themedColor(com.google.android.material.R.attr.colorOnSurfaceVariant, Color.GRAY))
        }
        val focusXBadge = createValueBadge(::dp)
        val focusX = Slider(this).apply {
            valueFrom = 0f
            valueTo = 100f
            value = ((backgroundDraft?.backgroundFocusX ?: 0.5f) * 100f).coerceIn(0f, 100f)
            labelBehavior = com.google.android.material.slider.LabelFormatter.LABEL_GONE
        }
        val focusYLabel = android.widget.TextView(this).apply {
            textSize = 12f
            setTextColor(themedColor(com.google.android.material.R.attr.colorOnSurfaceVariant, Color.GRAY))
        }
        val focusYBadge = createValueBadge(::dp)
        val focusY = Slider(this).apply {
            valueFrom = 0f
            valueTo = 100f
            value = ((backgroundDraft?.backgroundFocusY ?: 0.5f) * 100f).coerceIn(0f, 100f)
            labelBehavior = com.google.android.material.slider.LabelFormatter.LABEL_GONE
        }
        focusControlsContent.addView(createFocusHeaderRow(focusXLabel, focusXBadge))
        focusControlsContent.addView(focusX)
        focusControlsContent.addView(createFocusHeaderRow(focusYLabel, focusYBadge).apply {
            layoutParams = android.widget.LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) }
        })
        focusControlsContent.addView(focusY)
        focusControls.addView(focusControlsContent)
        content.addView(focusControls)

        fun parseColor(value: String, fallback: Int): Int =
            if (Regex("^#[0-9a-fA-F]{6}$").matches(value.trim())) runCatching { Color.parseColor(value.trim()) }.getOrDefault(fallback) else fallback

        var backgroundBitmapJob: Job? = null
        var backgroundBitmapGeneration = 0L
        var requestedBackgroundHash: String? = null
        var loadedBackgroundHash: String? = null
        var loadedBackgroundBitmap: Bitmap? = null
        var backgroundLoadingRemote = false
        var backgroundLoadFailed = false

        fun requestBackgroundBitmap(hash: String, remote: Boolean) {
            if (hash.isBlank()) {
                backgroundBitmapGeneration++
                backgroundBitmapJob?.cancel()
                backgroundBitmapJob = null
                requestedBackgroundHash = null
                loadedBackgroundHash = null
                loadedBackgroundBitmap = null
                backgroundLoadingRemote = false
                backgroundLoadFailed = false
                return
            }
            if (loadedBackgroundHash == hash || requestedBackgroundHash == hash) return
            val cached = if (remote) {
                SubscriptionAppearanceManager.peekProfileBackgroundBitmap(hash)
            } else {
                ProfileBackgroundManager.peekCachedBitmap(hash)
            }
            if (cached != null) {
                backgroundBitmapGeneration++
                backgroundBitmapJob?.cancel()
                backgroundBitmapJob = null
                requestedBackgroundHash = null
                loadedBackgroundHash = hash
                loadedBackgroundBitmap = cached
                backgroundLoadingRemote = false
                backgroundLoadFailed = false
                return
            }
            backgroundBitmapGeneration++
            val generation = backgroundBitmapGeneration
            backgroundBitmapJob?.cancel()
            requestedBackgroundHash = hash
            backgroundLoadingRemote = remote
            backgroundLoadFailed = false
            backgroundBitmapJob = lifecycleScope.launch {
                val bitmap = withContext(Dispatchers.IO) {
                    if (remote) SubscriptionAppearanceManager.loadProfileBackgroundBitmap(this@ProfileEditActivity, hash)
                    else ProfileBackgroundManager.loadBitmap(this@ProfileEditActivity, hash)
                }
                val draft = backgroundDraft ?: currentProfile
                val stillSelected = if (remote) draft.backgroundType == Profile.BACKGROUND_TYPE_URL && draft.backgroundImageHash == hash
                    else draft.backgroundType == Profile.BACKGROUND_TYPE_IMAGE && draft.backgroundImageHash == hash
                if (generation == backgroundBitmapGeneration &&
                    backgroundEditorActive && stillSelected
                ) {
                    backgroundLoadingRemote = false
                    if (bitmap != null) {
                        loadedBackgroundHash = hash
                        loadedBackgroundBitmap = bitmap
                        backgroundLoadFailed = false
                    } else {
                        loadedBackgroundHash = null
                        loadedBackgroundBitmap = null
                        backgroundLoadFailed = remote
                    }
                    requestedBackgroundHash = null
                    updatePreview()
                }
            }
        }

        lateinit var updateImagePanel: () -> Unit
        updateImagePanel = {
            val draft = backgroundDraft ?: currentProfile
            val remote = draft.backgroundType == Profile.BACKGROUND_TYPE_URL
            val hash = draft.backgroundImageHash
            val bitmap = loadedBackgroundBitmap.takeIf { loadedBackgroundHash == hash }
            imagePanel.visibility = if (draft.backgroundType in setOf(Profile.BACKGROUND_TYPE_IMAGE, Profile.BACKGROUND_TYPE_URL)) View.VISIBLE else View.GONE
            backgroundUrlField.visibility = if (remote) View.VISIBLE else View.GONE
            imageActionsRow.visibility = if (remote) View.GONE else View.VISIBLE
            chooseImage.visibility = if (remote) View.GONE else View.VISIBLE
            imageThumb.setImageBitmap(bitmap)
            imageThumb.visibility = if (!remote && bitmap != null) View.VISIBLE else View.GONE
            imageStatus.text = when {
                backgroundImportInProgress || backgroundLoadingRemote -> "正在加载图片…"
                remote && backgroundLoadFailed -> "图片加载失败，请检查地址或网络"
                bitmap != null -> getString(CoreR.string.profile_background_image)
                remote -> "请输入公网 HTTPS 图片地址"
                else -> getString(CoreR.string.profile_background_choose_image)
            }
            imageProgress.visibility = if (backgroundImportInProgress || backgroundLoadingRemote) View.VISIBLE else View.GONE
            chooseImage.isEnabled = !backgroundImportInProgress
            modeButtons.values.forEach { it.isEnabled = !backgroundImportInProgress }
            clearImage.visibility = if (!remote && bitmap != null) View.VISIBLE else View.GONE
            backgroundApplyButton?.isEnabled = !backgroundImportInProgress
        }

        var loadedCardAvatarBitmap: Bitmap? = null
        if (currentProfile.iconType in setOf(Profile.ICON_TYPE_IMAGE, Profile.ICON_TYPE_URL) &&
            currentProfile.iconValue.isNotBlank()
        ) {
            val remoteIcon = currentProfile.iconType == Profile.ICON_TYPE_URL
            val iconSource = currentProfile.iconValue
            val cachedIcon = if (remoteIcon) {
                SubscriptionAppearanceManager.peekProfileIconBitmap(iconSource)
            } else {
                ProfileIconManager.peekCachedBitmap(iconSource)
            }
            if (cachedIcon != null) {
                loadedCardAvatarBitmap = cachedIcon
            } else {
                lifecycleScope.launch {
                    val bitmap = withContext(Dispatchers.IO) {
                        (if (remoteIcon) SubscriptionAppearanceManager.loadProfileIconBitmap(this@ProfileEditActivity, iconSource)
                        else ProfileIconManager.loadBitmap(this@ProfileEditActivity, iconSource))
                            ?.also { ProfileIconManager.shouldFitCenter(it) }
                    }
                    if (bitmap != null && backgroundEditorActive) {
                        loadedCardAvatarBitmap = bitmap
                        updatePreview()
                    }
                }
            }
        }

        updatePreview = {
            val draft = backgroundDraft ?: currentProfile
            requestBackgroundBitmap(
                if (draft.backgroundType == Profile.BACKGROUND_TYPE_URL) draft.backgroundImageHash
                else draft.backgroundImageHash.takeIf { draft.backgroundType == Profile.BACKGROUND_TYPE_IMAGE }.orEmpty(),
                draft.backgroundType == Profile.BACKGROUND_TYPE_URL,
            )
            updateImagePanel()
            val showColorControls = draft.backgroundType == Profile.BACKGROUND_TYPE_SOLID ||
                draft.backgroundType == Profile.BACKGROUND_TYPE_GRADIENT
            colorControlsPanel.visibility = if (showColorControls) View.VISIBLE else View.GONE
            paletteTargetRow.visibility = if (showColorControls) View.VISIBLE else View.GONE
            modeButtons.forEach { (type, button) -> styleModeButton(button, type == draft.backgroundType) }

            val gradient = draft.backgroundType == Profile.BACKGROUND_TYPE_GRADIENT
            if (!gradient) {
                paletteTarget = 0
            }
            styleModeButton(startTarget, paletteTarget == 0)
            styleModeButton(endTarget, paletteTarget == 1)
            endTarget.isEnabled = gradient
            endTarget.visibility = if (gradient) View.VISIBLE else View.GONE
            (startTarget.layoutParams as android.widget.LinearLayout.LayoutParams).apply {
                width = if (gradient) 0 else -1
                weight = if (gradient) 1f else 0f
                marginEnd = if (gradient) dp(8) else 0
            }.also { startTarget.layoutParams = it }
            colorRow.visibility = if (draft.backgroundType == Profile.BACKGROUND_TYPE_SOLID || gradient) View.VISIBLE else View.GONE
            endColorField.visibility = if (gradient) View.VISIBLE else View.GONE
            (startColorField.layoutParams as android.widget.LinearLayout.LayoutParams).apply {
                width = if (gradient) 0 else -1
                weight = if (gradient) 1f else 0f
                marginEnd = if (gradient) dp(8) else 0
            }.also { startColorField.layoutParams = it }
            angleHeaderRow.visibility = if (gradient) View.VISIBLE else View.GONE
            angle.visibility = if (gradient) View.VISIBLE else View.GONE
            val angleDeg = angle.value.toInt()
            angleLabel.text = getString(CoreR.string.profile_background_angle, angleDeg).substringBefore("：").substringBefore(":")
            angleValueBadge.text = "$angleDeg°"

            val activeHex = (if (paletteTarget == 0) startColor.text?.toString() else endColor.text?.toString())
                ?.trim()?.uppercase().orEmpty()
            val primaryRing = themedColor(androidx.appcompat.R.attr.colorPrimary, Color.WHITE)
            val outlineIdle = themedColor(com.google.android.material.R.attr.colorOutlineVariant, Color.GRAY)
            swatchViews.forEach { (hex, view) ->
                val active = hex.equals(activeHex, ignoreCase = true)
                view.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor(hex))
                    setStroke(dp(if (active) 3 else 1), if (active) primaryRing else outlineIdle)
                }
                view.scaleX = if (active) 1.12f else 1f
                view.scaleY = if (active) 1.12f else 1f
            }

            focusControls.visibility = if (draft.backgroundType == Profile.BACKGROUND_TYPE_IMAGE) View.VISIBLE else View.GONE
            val fxPct = focusX.value.toInt()
            val fyPct = focusY.value.toInt()
            focusXLabel.text = getString(CoreR.string.profile_background_focus_horizontal, fxPct).substringBefore("：").substringBefore(":")
            focusXBadge.text = "$fxPct%"
            focusYLabel.text = getString(CoreR.string.profile_background_focus_vertical, fyPct).substringBefore("：").substringBefore(":")
            focusYBadge.text = "$fyPct%"

            val fallback = themedColor(com.google.android.material.R.attr.colorSurfaceContainerLow, Color.DKGRAY)
            val start = parseColor(startColor.text?.toString().orEmpty(), parseColor(draft.backgroundColor, fallback))
            val end = parseColor(endColor.text?.toString().orEmpty(), parseColor(draft.backgroundColorEnd, fallback))
            val normalizedDraft = draft.copy(
                backgroundColor = String.format("#%06X", 0xFFFFFF and start),
                backgroundColorEnd = String.format("#%06X", 0xFFFFFF and end),
                backgroundGradientAngle = angleDeg,
            )
            val bgBmp = if (draft.backgroundType in setOf(Profile.BACKGROUND_TYPE_IMAGE, Profile.BACKGROUND_TYPE_URL)) {
                loadedBackgroundBitmap.takeIf { loadedBackgroundHash == draft.backgroundImageHash }
            } else null

            ProfileAdapter.bindPreviewCard(
                binding = previewCardBinding,
                profile = snapshotProfileForPreview(normalizedDraft),
                delayDisplay = getString(CoreR.string.latency_format, 42),
                backgroundBitmap = bgBmp,
                iconBitmap = loadedCardAvatarBitmap,
            )
        }
        backgroundPreviewUpdater = { updatePreview() }
        backgroundImageStateUpdater = { updateImagePanel() }
        startColor.doAfterTextChanged {
            backgroundDraft = (backgroundDraft ?: currentProfile).copy(backgroundColor = it?.toString()?.trim().orEmpty())
            updatePreview()
        }
        endColor.doAfterTextChanged {
            backgroundDraft = (backgroundDraft ?: currentProfile).copy(backgroundColorEnd = it?.toString()?.trim().orEmpty())
            updatePreview()
        }
        focusX.addOnChangeListener { _, value, _ ->
            backgroundDraft = (backgroundDraft ?: currentProfile).copy(backgroundFocusX = value / 100f)
            updatePreview()
        }
        focusX.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: Slider) = Unit
            override fun onStopTrackingTouch(slider: Slider) {
                val uri = backgroundSourceUri ?: return
                if (!backgroundEditorActive || backgroundImportInProgress ||
                    backgroundDraft?.backgroundType != Profile.BACKGROUND_TYPE_IMAGE
                ) return
                importProfileBackground(uri, backgroundEditorGeneration)
                focusX.value = 50f
                focusY.value = 50f
            }
        })
        focusY.addOnChangeListener { _, value, _ ->
            backgroundDraft = (backgroundDraft ?: currentProfile).copy(backgroundFocusY = value / 100f)
            updatePreview()
        }
        focusY.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: Slider) = Unit
            override fun onStopTrackingTouch(slider: Slider) {
                val uri = backgroundSourceUri ?: return
                if (!backgroundEditorActive || backgroundImportInProgress ||
                    backgroundDraft?.backgroundType != Profile.BACKGROUND_TYPE_IMAGE
                ) return
                importProfileBackground(uri, backgroundEditorGeneration)
                focusX.value = 50f
                focusY.value = 50f
            }
        })
        backgroundFocusResetter = {
            focusX.value = 50f
            focusY.value = 50f
        }
        backgroundUrlInput.doAfterTextChanged {
            val draft = backgroundDraft ?: currentProfile
            if (draft.backgroundType == Profile.BACKGROUND_TYPE_URL) {
                backgroundDraft = draft.copy(backgroundImageHash = it?.toString()?.trim().orEmpty())
                loadedBackgroundHash = null
                requestedBackgroundHash = null
            }
        }
        backgroundUrlInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                updatePreview()
                true
            } else false
        }
        backgroundUrlInput.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) updatePreview()
        }
        angle.addOnChangeListener { _, value, _ ->
            backgroundDraft = (backgroundDraft ?: currentProfile).copy(backgroundGradientAngle = value.toInt())
            updatePreview()
        }
        updatePreview()

        val scrollContent = android.widget.ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            scrollBarStyle = View.SCROLLBARS_INSIDE_INSET
            addView(content)
        }
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(CoreR.string.profile_background_editor_title)
            .setView(scrollContent)
            .setPositiveButton(android.R.string.ok, null)
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        dialog.setOnShowListener {
            backgroundApplyButton = dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE)
            val cancelButton = dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_NEGATIVE)
            styleEditorDialogButtons(dialog, backgroundApplyButton, cancelButton, ::dp)
            backgroundApplyButton?.setOnClickListener {
                if (backgroundImportInProgress) {
                    Toast.makeText(this, CoreR.string.profile_background_choose_image, Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                val baseDraft = backgroundDraft ?: currentProfile
                val draft = if (baseDraft.backgroundType == Profile.BACKGROUND_TYPE_URL) {
                    baseDraft.copy(backgroundImageHash = backgroundUrlInput.text?.toString()?.trim().orEmpty())
                } else baseDraft
                if (draft.backgroundType == Profile.BACKGROUND_TYPE_IMAGE && draft.backgroundImageHash.isBlank()) {
                    Toast.makeText(this, CoreR.string.profile_background_choose_image, Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                if (draft.backgroundType == Profile.BACKGROUND_TYPE_URL && !ProfileValidation.isSafeAppearanceUrl(draft.backgroundImageHash)) {
                    Toast.makeText(this, "请输入有效的公网 HTTPS 图片 URL", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                val start = startColor.text?.toString()?.trim().orEmpty()
                val end = endColor.text?.toString()?.trim().orEmpty()
                if (draft.backgroundType in listOf(Profile.BACKGROUND_TYPE_SOLID, Profile.BACKGROUND_TYPE_GRADIENT) &&
                    (!Regex("^#[0-9a-fA-F]{6}$").matches(start) ||
                        (draft.backgroundType == Profile.BACKGROUND_TYPE_GRADIENT && !Regex("^#[0-9a-fA-F]{6}$").matches(end)))
                ) {
                    Toast.makeText(this, CoreR.string.profile_background_invalid_color, Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                currentProfile = currentProfile.copy(
                    backgroundType = draft.backgroundType,
                    backgroundColor = start.ifBlank { draft.backgroundColor },
                    backgroundColorEnd = end.ifBlank { draft.backgroundColorEnd },
                    backgroundGradientAngle = angle.value.toInt(),
                    backgroundImageHash = if (draft.backgroundType in setOf(Profile.BACKGROUND_TYPE_IMAGE, Profile.BACKGROUND_TYPE_URL)) draft.backgroundImageHash else "",
                    backgroundFocusX = draft.backgroundFocusX.coerceIn(0f, 1f),
                    backgroundFocusY = draft.backgroundFocusY.coerceIn(0f, 1f),
                )
                dialog.dismiss()
            }
        }
        val namePreviewWatcher = binding.etName.doAfterTextChanged {
            backgroundPreviewUpdater?.invoke()
        }
        val addressPreviewWatcher = binding.etSshAddr.doAfterTextChanged {
            backgroundPreviewUpdater?.invoke()
        }
        dialog.setOnDismissListener {
            backgroundEditorActive = false
            backgroundEditorGeneration++
            backgroundBitmapGeneration++
            backgroundBitmapJob?.cancel()
            backgroundBitmapJob = null
            requestedBackgroundHash = null
            loadedBackgroundHash = null
            loadedBackgroundBitmap = null
            backgroundApplyButton = null
            backgroundImageStateUpdater = null
            backgroundPreviewUpdater = null
            backgroundDraft = null
            backgroundSourceUri = null
            backgroundFocusResetter = null
            binding.etName.removeTextChangedListener(namePreviewWatcher)
            binding.etSshAddr.removeTextChangedListener(addressPreviewWatcher)
        }
        dialog.show()
        dialog.window?.let { window ->
            window.setLayout(
                (resources.displayMetrics.widthPixels * 0.94f).toInt(),
                (resources.displayMetrics.heightPixels * 0.84f).toInt(),
            )
        }
    }

    private fun importProfileBackground(uri: Uri, sessionId: Long) {
        if (!backgroundEditorActive || sessionId != backgroundEditorGeneration || backgroundImportInProgress) return
        backgroundSourceUri = uri
        backgroundImportInProgress = true
        binding.btnProfileBackground.isEnabled = false
        backgroundImageStateUpdater?.invoke()
        // Bake the selected focal point into the canonical 16:9 asset before discarding
        // source pixels outside the card viewport.
        val cropFocus = backgroundDraft ?: currentProfile
        val cropFocusX = cropFocus.backgroundFocusX
        val cropFocusY = cropFocus.backgroundFocusY
        lifecycleScope.launch {
            try {
                val digest = withContext(Dispatchers.IO) {
                    ProfileBackgroundManager.importImage(
                        this@ProfileEditActivity, uri, cropFocusX, cropFocusY
                    )
                }
                if (backgroundEditorActive && sessionId == backgroundEditorGeneration) {
                    backgroundDraft = (backgroundDraft ?: currentProfile).copy(
                        backgroundType = Profile.BACKGROUND_TYPE_IMAGE,
                        backgroundImageHash = digest,
                        backgroundFocusX = 0.5f,
                        backgroundFocusY = 0.5f
                    )
                    backgroundFocusResetter?.invoke()
                    backgroundPreviewUpdater?.invoke()
                }
            } catch (error: Exception) {
                if (backgroundEditorActive && sessionId == backgroundEditorGeneration) {
                    Toast.makeText(
                        this@ProfileEditActivity,
                        getString(CoreR.string.profile_background_import_failed, error.localizedMessage ?: ""),
                        Toast.LENGTH_LONG
                    ).show()
                }
            } finally {
                backgroundImportInProgress = false
                binding.btnProfileBackground.isEnabled = true
                backgroundImageStateUpdater?.invoke()
            }
        }
    }

    private fun showSSHDetailsDialog(jsonStr: String) {
        val json = JSONObject(jsonStr)
        val addr = json.optString("address")
        val banner = json.optString("banner").ifBlank { getString(CoreR.string.not_available) }
        val keyType = json.optString("key_type")
        val fpSha256 = json.optString("fingerprint_sha256")
        val fpMd5 = json.optString("fingerprint_md5")
        val latencyMs = json.optLong("latency_ms")

        val sb = StringBuilder().apply {
            append("🌐 ${getString(CoreR.string.info_target_address)}: $addr\n")
            append("🏷️ ${getString(CoreR.string.info_server_banner)}: $banner\n")
            append("🔑 ${getString(CoreR.string.info_public_key_type)}: $keyType\n")
            append("⚡ ${getString(CoreR.string.info_handshake_latency)}: ${getString(CoreR.string.latency_format, latencyMs.toInt())}\n\n")
            append("🛡️ ${getString(CoreR.string.info_sha256_fingerprint)}:\n$fpSha256\n\n")
            append("🔒 ${getString(CoreR.string.info_md5_fingerprint)}:\n$fpMd5")
        }

        MaterialAlertDialogBuilder(this)
            .setTitle(getString(CoreR.string.ssh_server_details_title))
            .setMessage(sb.toString())
            .setPositiveButton(getString(CoreR.string.apply_fingerprint)) { _, _ ->
                binding.etSshFingerprint.setText(fpSha256)
                binding.switchVerifySshFingerprint.isChecked = true
                binding.layoutSshFingerprint.isVisible = true
                Toast.makeText(this, getString(CoreR.string.ssh_fingerprint_fetch_success), Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(getString(CoreR.string.copy_details)) { _, _ ->
                copyToClipboard(getString(CoreR.string.ssh_server_details_title), sb.toString())
            }
            .setNeutralButton(android.R.string.cancel, null)
            .show()
    }

    private fun showTLSDetailsDialog(jsonStr: String) {
        val json = JSONObject(jsonStr)
        val target = json.optString("target")
        val sni = json.optString("sni")
        val subject = json.optString("subject").ifBlank { getString(CoreR.string.not_available) }
        val issuer = json.optString("issuer").ifBlank { getString(CoreR.string.not_available) }
        val daysRemaining = json.optInt("days_remaining")
        val isExpired = json.optBoolean("is_expired")
        val sigAlg = json.optString("signature_algorithm")
        val pubKeyAlg = json.optString("public_key_algorithm")
        val fpSha256 = json.optString("fingerprint_sha256")
        val tlsVer = json.optString("tls_version")
        val proto = json.optString("negotiated_protocol").ifBlank { getString(CoreR.string.not_available) }
        val latencyMs = json.optLong("latency_ms")

        val dnsNamesArray = json.optJSONArray("dns_names")
        val sans = if (dnsNamesArray != null && dnsNamesArray.length() > 0) {
            val list = mutableListOf<String>()
            for (i in 0 until dnsNamesArray.length()) list.add(dnsNamesArray.getString(i))
            list.joinToString(", ")
        } else getString(CoreR.string.not_available)

        val expireStatus = if (isExpired) getString(CoreR.string.info_cert_expired) else getString(CoreR.string.info_days_remaining, daysRemaining)

        val sb = StringBuilder().apply {
            append("🌐 ${getString(CoreR.string.info_target_endpoint)}: $target\n")
            append("🏷️ ${getString(CoreR.string.info_sni_domain)}: $sni\n")
            append("🔒 ${getString(CoreR.string.info_protocol_negotiation)}: ${getString(CoreR.string.info_protocol_negotiation_format, tlsVer, proto)}\n")
            append("⚡ ${getString(CoreR.string.info_handshake_latency)}: ${getString(CoreR.string.latency_format, latencyMs.toInt())}\n\n")
            append("📜 ${getString(CoreR.string.info_subject)}:\n$subject\n\n")
            append("🏢 ${getString(CoreR.string.info_issuer)}:\n$issuer\n\n")
            append("📅 ${getString(CoreR.string.info_validity_status)}: $expireStatus\n")
            append("🌐 ${getString(CoreR.string.info_sans)}: $sans\n")
            append("🔐 ${getString(CoreR.string.info_algorithm)}: $pubKeyAlg / $sigAlg\n\n")
            append("🛡️ ${getString(CoreR.string.info_cert_sha256_fingerprint)}:\n$fpSha256")
        }

        MaterialAlertDialogBuilder(this)
            .setTitle(getString(CoreR.string.tls_cert_details_title))
            .setMessage(sb.toString())
            .setPositiveButton(getString(CoreR.string.apply_fingerprint)) { _, _ ->
                binding.etCertFingerprint.setText(fpSha256)
                binding.switchVerifyCertFingerprint.isChecked = true
                binding.layoutCertFingerprint.isVisible = true
                Toast.makeText(this, getString(CoreR.string.cert_fingerprint_fetch_success), Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(getString(CoreR.string.copy_details)) { _, _ ->
                copyToClipboard(getString(CoreR.string.tls_cert_details_title), sb.toString())
            }
            .setNeutralButton(android.R.string.cancel, null)
            .show()
    }

    /** 复制收口 [ClipboardUtils]：原先这里自己写一遍 CM + ClipData + Toast。 */
    private fun copyToClipboard(label: String, text: String) {
        ClipboardUtils.copy(this, label, text)
    }

    override fun dispatchTouchEvent(ev: android.view.MotionEvent?): Boolean {
        if (ev?.action == android.view.MotionEvent.ACTION_DOWN) {
            val v = currentFocus
            if (v is android.widget.EditText) {
                val outRect = android.graphics.Rect()
                v.getGlobalVisibleRect(outRect)
                if (!outRect.contains(ev.rawX.toInt(), ev.rawY.toInt())) {
                    val imm = getSystemService(INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
                    imm?.hideSoftInputFromWindow(v.windowToken, 0)
                    v.clearFocus()
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }
}
