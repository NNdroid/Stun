package app.fjj.stun.service

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.IpPrefix
import android.net.Network
import android.net.VpnService
import android.net.wifi.WifiManager
import java.net.InetAddress
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import app.fjj.stun.core.R
import app.fjj.stun.core.BuildConfig
import kotlinx.coroutines.*
import hev.htp.TTunnelService
import app.fjj.stun.repo.*
import app.fjj.stun.util.AppBootstrap
import app.fjj.stun.util.BackgroundExemptions
import myssh.SysInfoCallback
import myssh.TrafficCallback
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import org.json.JSONObject

@SuppressLint("VpnServicePolicy")
class MyVpnService : VpnService() {

    @Volatile private var vpnInterface: ParcelFileDescriptor? = null

    private var currentTxRate = 0L
    private var currentRxRate = 0L
    private var currentTxTotal = 0L
    private var currentRxTotal = 0L
    private var currentCpu = 0.0
    private var currentMem = 0.0
    private var currentActiveConns = 0L
    private var currentTotalConns = 0L
    private var currentMemSys = 0.0
    private var currentGoroutines = 0L
    
    private val statsSink = TrafficStatsSink(this)

    private var currentProfileName: String = ""
    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    @Volatile private var userRequestedStop = false
    @Volatile private var isForegroundStarted = false

    /**
     * 会话循环的**唯一权威存活信号**。`vpnState` 是异步 postValue 的 LiveData，
     * 比循环的实际启停滞后 —— 拿它当"有没有会话在跑"的闸门，会在旧循环收尾期间放进
     * 第二个循环，两个循环共享 vpnInterface、Go proxy 与状态流，产生
     * "UI 显示未连接但 VPN 图标还亮着"的僵尸态。只在主线程读写。
     */
    private var loopJob: Job? = null

    /** 旧会话正在收尾时收到的启动意图，等循环退出后自动补发。只在主线程读写。 */
    private var pendingStart = false

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var reconnectTrigger: CompletableDeferred<Unit>? = null
    @Volatile private var networkCallbackGeneration: Long = -1L
    private val tunUpdateLock = Any()
    @Volatile private var establishedTunMetered: Boolean? = null
    @Volatile private var lastBoundPhysicalNetwork: Network? = null
    @Volatile private var pendingReconnectAfterOutage = false

    private val physicalNetworkMonitor: PhysicalNetworkMonitor by lazy {
        PhysicalNetworkMonitor(
            context = this,
            logTag = TAG,
            onNetworkChanged = ::handlePhysicalNetworkChanged,
        )
    }

    @Suppress("UNUSED_PARAMETER")
    private fun handlePhysicalNetworkChanged(
        previous: Network?,
        selected: Network?,
        isMetered: Boolean,
        candidates: List<Network>,
    ) {
        // Keep the callback outside the lazy initializer: the handler can safely
        // consult the initialized monitor to reject stale selection notifications.
        if (physicalNetworkMonitor.currentNetwork != selected) return
        updateUnderlyingNetworks()
        val callbackGeneration = networkCallbackGeneration
        if (callbackGeneration > 0L &&
            callbackGeneration == vpnSessionGeneration.get()
        ) {
            syncPhysicalDnsServers(callbackGeneration)
        }
        if (selected != null) {
            reconnectTrigger?.complete(Unit)
            if (vpnInterface != null) {
                StunLogger.d(
                    TAG,
                    "Network change: previous=${previous ?: "none"} selected=$selected " +
                        "metered=$isMetered tunMetered=${establishedTunMetered ?: "unset"} " +
                        "lastBound=${lastBoundPhysicalNetwork ?: "none"} " +
                        "pendingReconnect=$pendingReconnectAfterOutage"
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                    establishedTunMetered != null &&
                    establishedTunMetered != isMetered &&
                    !userRequestedStop
                ) {
                    StunLogger.i(TAG, "Network metered changed: ${establishedTunMetered} -> $isMetered; scheduling TUN refresh")
                    serviceScope.launch {
                        refreshTunMeteredIfNeeded()
                    }
                }
                val shouldNotifyEngine = VpnNetworkSwitchPolicy.shouldNotifyEngine(
                    vpnActive = true,
                    previousNetwork = previous,
                    selectedNetwork = selected,
                    lastBoundNetwork = lastBoundPhysicalNetwork,
                    pendingReconnectAfterOutage = pendingReconnectAfterOutage,
                )
                StunLogger.d(TAG, "Network switch policy: notify=$shouldNotifyEngine selected=$selected")
                if (shouldNotifyEngine) {
                    pendingReconnectAfterOutage = false
                    runCatching { StunRepository.proxy.notifyNetworkChanged() }
                        .onFailure { StunLogger.w(TAG, "Failed to notify Go engine about physical network change: ${it.message}") }
                }
            }
        }
    }

    private val socketProtection by lazy {
        VpnSocketProtection(
            apiLevel = Build.VERSION.SDK_INT,
            underlyingNetwork = {
                physicalNetworkMonitor.snapshotState()?.let { state ->
                    "network=${state.network} interface_name=${state.interfaceName} network_generation=${state.generation} dns_server_count=${state.dnsServers.size} available=${state.available}"
                } ?: "unavailable"
            },
            protectSocket = { fd -> protect(fd) },
            bindSocket = { fd -> bindPhysicalSocket(fd) },
            log = { message, error ->
                if (error == null) StunLogger.i(TAG, message)
                else StunLogger.e(TAG, message, error)
            }
        )
    }

    companion object {
        // Process-wide: onDestroy teardown from an old Service instance must not
        // race a newly created Service instance that owns the same Go globals.
        private val nativeResourceLock = Any()
        private val vpnSessionGeneration = AtomicLong(0L)

        const val TAG = "StunVpnService"
        const val ACTION_START = "app.fjj.stun.START"
        const val ACTION_STOP = "app.fjj.stun.STOP"
        const val EXTRA_BOOT_AUTO_START = "app.fjj.stun.extra.BOOT_AUTO_START"

        /**
         * 端口取自 [TProxyPorts]（单一事实来源），这里保留别名只为内部可读性。
         *
         * 此前 `LatencyProber` / `SpeedTestManager` 各自私藏了一份 `1080` / `53`
         * 的副本，与这里的真值长期不一致 —— 详见 [TProxyPorts] 的 KDoc。
         */
        const val SOCKS_PORT = TProxyPorts.VPN.SOCKS
        const val DNS_PORT = TProxyPorts.VPN.DNS
        const val INITIAL_RECONNECT_DELAY = 2000L
        const val MAX_RECONNECT_DELAY = 30000L
        const val HANDOVER_BIND_WAIT_MS = 2500L
        const val CHANNEL_ID = "StunVpnChannel"
        const val NOTIFICATION_ID = 1001
        const val VPN_MTU = 1500

        /** `hev-socks5-tunnel` 的 YAML 配置（见 startHevTunnelEngine）。 */
        private const val FILE_HEV_TUNNEL_CONF = "hev-socks5-tunnel.conf"

        /** 断开后等待循环自行退出的上限，超时才强制停服务（见 stopVpnService 的看门狗）。 */
        const val STOP_WATCHDOG_MS = 5000L
    }

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(app.fjj.stun.util.LocaleHelper.wrapContext(newBase))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // startForegroundService 启动的服务必须在系统时限内进入前台，否则超时抛
        // ForegroundServiceDidNotStartInTimeException。必须同步调用：会话守卫
        // （loopJob 还活着时跳过/排队启动）和 ACTION_STOP 路径都不能例外。
        if (intent?.action != ACTION_STOP && !VpnDisclosureManager.hasAccepted(this)) {
            StunLogger.w(TAG, "VPN service start rejected until the in-app VPN data disclosure is accepted")
            StunRepository.vpnState.postValue(VpnState.ERROR)
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if (!startForegroundNow(getString(R.string.main_connecting))) {
            if (intent?.getBooleanExtra(EXTRA_BOOT_AUTO_START, false) == true) {
                SettingsManager.saveProxyBootAutoStartResult(this, "foreground_failed")
            }
            StunLogger.e(TAG, "Unable to enter foreground; refusing to start VPN session")
            StunRepository.vpnState.postValue(VpnState.ERROR)
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if (intent?.getBooleanExtra(EXTRA_BOOT_AUTO_START, false) == true) {
            SettingsManager.saveProxyBootAutoStartResult(this, "foreground_started")
        }
        when (intent?.action) {
            ACTION_STOP -> handleStopRequest()
            else -> handleStartRequest()
        }
        return START_STICKY
    }

    private fun handleStopRequest() {
        userRequestedStop = true
        // 显式断开要作废排队中的重连意图（断开后用户又快速点过连接的情况）
        pendingStart = false
        reconnectTrigger?.complete(Unit)
        StunRepository.vpnState.postValue(VpnState.DISCONNECTED)
        serviceScope.launch {
            stopVpnService()
        }
    }

    private fun handleStartRequest() {
        if (!app.fjj.stun.util.UserUnlockState.isUserUnlocked(this)) {
            android.util.Log.w(TAG, "Direct Boot: refusing VPN startup until credential-encrypted storage is unlocked")
            StunRepository.vpnState.postValue(VpnState.ERROR)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        // 闸门只认循环协程的存活，不认滞后的 vpnState：循环还活着（含收尾）时，
        // 若已在停止流程则记下意图、循环退出后自动重连；否则视为重复点击，忽略。
        if (loopJob?.isActive == true) {
            if (userRequestedStop) pendingStart = true
            return
        }
        pendingStart = false
        userRequestedStop = false
        StunRepository.vpnState.postValue(VpnState.CONNECTING)
        acquireLocks()
        val generation = vpnSessionGeneration.incrementAndGet()
        registerNetworkCallback(generation)
        StunLogger.i(TAG, "Starting VPN session: vpn_session_generation=$generation")
        loopJob = serviceScope.launch {
            startVpnServiceLoop(generation)
            onSessionLoopExited(generation)
        }
    }

    /**
     * 循环退出后的统一收尾（跑在循环协程自己的尾部，此时旧会话的资源已全部释放）：
     * 有排队意图就原地重开，没有才真正停服务。stopForeground/stopSelf 放在这里而不是
     * ACTION_STOP 路径里，是为了让排队重连不被上一会话的 stopSelf 打断。
     */
    private suspend fun onSessionLoopExited(generation: Long) {
        withContext(Dispatchers.Main) {
            if (vpnSessionGeneration.get() != generation) {
                StunLogger.d(TAG, "Ignoring stale VPN loop exit: vpn_session_generation=$generation current_generation=${vpnSessionGeneration.get()}")
                return@withContext
            }
            loopJob = null // 腾位置：handleStartRequest 的闸门此刻必须放行
            if (pendingStart) {
                pendingStart = false
                handleStartRequest()
                return@withContext
            }
            isForegroundStarted = false
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun acquireLocks() {
        try {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Stun::VpnWakeLock")
                wakeLock?.acquire(24 * 60 * 60 * 1000L) // 24h safety timeout
            }
            if (wifiLock == null) {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                @Suppress("DEPRECATION")
                wifiLock = wm?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "Stun::VpnWifiLock")
                wifiLock?.acquire()
            }
            StunLogger.d(TAG, "Acquired WakeLock and WifiLock for background stability")
        } catch (e: Exception) {
            StunLogger.w(TAG, "Failed to acquire locks: ${e.message}")
        }
    }

    private fun releaseLocks() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
            wakeLock = null
            if (wifiLock?.isHeld == true) {
                wifiLock?.release()
            }
            wifiLock = null
            StunLogger.d(TAG, "Released WakeLock and WifiLock")
        } catch (e: Exception) {
            StunLogger.w(TAG, "Failed to release locks: ${e.message}")
        }
    }

    private fun registerNetworkCallback(generation: Long) {
        networkCallbackGeneration = generation
        physicalNetworkMonitor.start()
        syncPhysicalDnsServers(generation)
    }

    private fun syncPhysicalDnsServers(generation: Long) {
        if (vpnSessionGeneration.get() != generation || networkCallbackGeneration != generation) return
        val state = physicalNetworkMonitor.snapshotState()
        val servers = state?.dnsServers.orEmpty()
        try {
            myssh.Myssh.setPhysicalDnsServers(servers.joinToString(","))
            StunLogger.i(
                TAG,
                "Physical DNS synchronized: vpn_session_generation=$generation network_generation=${state?.generation ?: -1L} dns_server_count=${servers.size}"
            )
        } catch (error: Exception) {
            StunLogger.e(TAG, "Failed to update physical DNS servers: vpn_session_generation=$generation", error)
        }
    }

    private class StalePhysicalNetworkSnapshotException(message: String) : IllegalStateException(message)

    private fun bindPhysicalSocket(fd: Int): String? {
        fun tryBindLiveCandidates(): Pair<String?, Exception?> {
            val snapshot = physicalNetworkMonitor.snapshotBindState()
            val previous = snapshot.previous
            val best = snapshot.selected
            val ordered = snapshot.candidates
            val generation = snapshot.generation
            StunLogger.d(
                TAG,
                "bindPhysicalSocket: fd=$fd mode=${physicalNetworkMonitor.requiredMode} " +
                    "previous=${previous ?: "none"} best=${best ?: "none"} candidates=${ordered.size} " +
                    "network_generation=$generation"
            )
            if (best != null && best != previous) {
                StunLogger.i(
                    TAG,
                    "Physical network refreshed during socket bind: previous=${previous ?: "none"} current=$best"
                )
                updateUnderlyingNetworks()
            }
            if (ordered.isEmpty()) {
                StunLogger.w(
                    TAG,
                    "bindPhysicalSocket: fd=$fd no eligible network for mode=${physicalNetworkMonitor.requiredMode}"
                )
                return null to null
            }
            var lastError: Exception? = null
            for (candidate in ordered) {
                try {
                    if (!physicalNetworkMonitor.isGenerationCurrent(generation)) {
                        throw StalePhysicalNetworkSnapshotException("physical network changed before bind: generation=$generation")
                    }
                    val connectStartedAt = System.nanoTime()
                    // Android Network.bindSocket is performed on the unconnected fd.
                    // VpnSocketProtection invokes protect(fd) before this callback;
                    // Go's Dialer calls connect only after this callback returns.
                    ParcelFileDescriptor.fromFd(fd).use { duplicate ->
                        candidate.bindSocket(duplicate.fileDescriptor)
                    }
                    // Ensure VPN exemption remains active after bindSocket on OEM netd stacks.
                    val reProtected = protect(fd)
                    StunLogger.d(
                        TAG,
                        "Socket bind stage: fd=$fd network_id=$candidate interface_name=${physicalNetworkMonitor.snapshotState()?.interfaceName ?: "unknown"} " +
                            "network_generation=$generation protect_result=$reProtected bind_result=true elapsed_ms=${(System.nanoTime() - connectStartedAt) / 1_000_000}"
                    )
                    if (!reProtected) {
                        throw IllegalStateException("VpnService.protect returned false after bindSocket on $candidate")
                    }
                    if (!physicalNetworkMonitor.markBindSuccess(candidate, generation)) {
                        throw StalePhysicalNetworkSnapshotException("physical network changed while binding fd=$fd candidate=$candidate generation=$generation")
                    }
                    lastBoundPhysicalNetwork = candidate
                    pendingReconnectAfterOutage = false
                    updateUnderlyingNetworks()
                    val boundState = physicalNetworkMonitor.snapshotState()
                    val sessionGeneration = vpnSessionGeneration.get()
                    serviceScope.launch(Dispatchers.IO) { syncPhysicalDnsServers(sessionGeneration) }
                    val boundDescription = "$candidate network_id=$candidate interface_name=${boundState?.interfaceName ?: "unknown"} network_generation=${boundState?.generation ?: generation}"
                    return boundDescription to null
                } catch (error: Exception) {
                    lastError = error
                    if (error is StalePhysicalNetworkSnapshotException) {
                        StunLogger.w(TAG, "Socket bind rejected due to stale network snapshot: fd=$fd candidate=$candidate generation=$generation")
                        return null to error
                    }
                    StunLogger.w(TAG, "Network.bindSocket failed: fd=$fd network_id=$candidate network_generation=$generation protect_result=true bind_result=false error=${error.message}")
                    physicalNetworkMonitor.invalidateNetwork(candidate)
                }
            }
            return null to lastError
        }

        val (bound, firstError) = tryBindLiveCandidates()
        if (bound != null) return bound

        if (!userRequestedStop) {
            val arrived = physicalNetworkMonitor.waitForNetwork(HANDOVER_BIND_WAIT_MS) { userRequestedStop }
            if (arrived) {
                val (retryBound, retryError) = tryBindLiveCandidates()
                if (retryBound != null) return retryBound
                if (retryError != null) {
                    lastBoundPhysicalNetwork = null
                    pendingReconnectAfterOutage = true
                    if (!physicalNetworkMonitor.hasLiveCandidates()) {
                        throw NoPhysicalNetworkException("Physical network unavailable during handover", retryError)
                    }
                    throw retryError
                }
            }
        }

        lastBoundPhysicalNetwork = null
        pendingReconnectAfterOutage = true
        if (firstError != null) {
            if (!physicalNetworkMonitor.hasLiveCandidates()) {
                throw NoPhysicalNetworkException("Physical network unavailable after handover bind failure", firstError)
            }
            throw firstError
        }
        throw NoPhysicalNetworkException("No eligible physical network is available")
    }

    private fun signalPhysicalNetworkWaiters() {
        physicalNetworkMonitor.signalWaiters()
    }

    private fun updateUnderlyingNetworks() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (vpnInterface == null) {
                StunLogger.d(TAG, "Underlying network update deferred until the VPN TUN is established")
                return
            }
            try {
                val selected = physicalNetworkMonitor.currentNetwork
                val applied = setUnderlyingNetworks(selected?.let { arrayOf(it) })
                StunLogger.i(
                    TAG,
                    "Underlying network association: network=${selected ?: "none"} applied=$applied api=${Build.VERSION.SDK_INT}"
                )
            } catch (error: Exception) {
                StunLogger.e(TAG, "Failed to set underlying physical network", error)
            }
        }
    }

    private fun unregisterNetworkCallback() {
        networkCallbackGeneration = -1L
        physicalNetworkMonitor.setRequiredMode(Profile.OUTBOUND_NETWORK_AUTO)
        physicalNetworkMonitor.stop()
    }

    private suspend fun startVpnServiceLoop(generation: Long) {
        // 规则库（geosite/geoip）路径要交给 Go 侧，而这几份资产已随启动优化挪到 IO 上部署 ——
        // 进循环前等就绪，别把还不存在的路径下发下去（Go 侧会静默按无规则启动）。
        AppBootstrap.awaitAssets(this)

        var currentBackoff = INITIAL_RECONNECT_DELAY
        var fatalFailure = false
        while (!userRequestedStop && !fatalFailure && vpnSessionGeneration.get() == generation) {
            try {
                val profile = ProfileManager.getSelectedProfile(this)
                currentProfileName = profile.name
                val normalizedOutboundMode = Profile.normalizeOutboundNetworkMode(profile.outboundNetworkMode)
                physicalNetworkMonitor.setRequiredMode(normalizedOutboundMode)
                try { StunRepository.proxy.setSocketBindInterface(false, "") } catch (_: Exception) {}
                StunLogger.i(
                    TAG,
                    "VPN outbound mode: mode=$normalizedOutboundMode strict=" +
                        "${Profile.isStrictOutboundNetworkMode(normalizedOutboundMode)} " +
                        "currentNetwork=${physicalNetworkMonitor.currentNetwork ?: "none"} " +
                        "iface=${physicalNetworkMonitor.currentInterfaceName ?: "none"}"
                )
                if (Profile.isStrictOutboundNetworkMode(normalizedOutboundMode) && physicalNetworkMonitor.currentNetwork == null) {
                    StunLogger.i(TAG, "Waiting for strictly locked outbound network ($normalizedOutboundMode)...")
                    physicalNetworkMonitor.waitForNetwork(HANDOVER_BIND_WAIT_MS) { userRequestedStop }
                }

                updateNotification()
                
                StunRepository.registerEngineCallback(this)
                val cfgStatus = StunRepository.proxy.loadGlobalConfig(VpnConfigBuilder.buildGlobalConfig(this, profile))
                // -2：配置 JSON 本身坏了，中止；-3：Geo 规则文件损坏，Go 侧已保留上一份
                // 分流表、全部流量照走代理——继续启动但必须留痕，否则用户只看到「直连分流
                // 消失了」却找不到原因（Go 侧只有日志，UI 上没有对应提示）。
                if (cfgStatus == -2L) {
                    fatalFailure = true
                    val message = "Global config parse failed: $cfgStatus"
                    StunRepository.engineError.postValue(message)
                    throw RuntimeException(message)
                }
                if (cfgStatus != 0L) {
                    StunLogger.w(TAG, "Geo rule files failed to load (status=$cfgStatus); continuing with the previous rule set — direct routing may be reduced")
                }

                // Setup and teardown share one lock. A stale session cannot install a
                // protector/TUN after a newer session has begun, and old cleanup cannot
                // unregister the new session's protector.
                synchronized(nativeResourceLock) {
                    if (vpnSessionGeneration.get() != generation) {
                        throw CancellationException("stale VPN session generation=$generation")
                    }
                    // Refresh DNS endpoints on every reconnect iteration: cleanup clears
                    // the previous generation's list before this loop starts a new engine.
                    syncPhysicalDnsServers(generation)
                    // Install the fail-closed protector before any VPN-owned component can dial.
                    myssh.Myssh.setProtectorRequired(true)
                    myssh.Myssh.registerProtector { fd: Int -> socketProtection.protect(fd) }
                    StunLogger.i(
                        TAG,
                        "Socket protector ready: vpn_session_generation=$generation api=${Build.VERSION.SDK_INT}, underlying=${physicalNetworkMonitor.currentNetwork ?: "unavailable"}"
                    )

                    // Establish TUN before Go: every outer socket is protected before connect.
                    VpnStartupSequence.run(
                    establishTun = {
                        synchronized(tunUpdateLock) {
                            val established = createVpnInterface(profile)
                                ?: throw RuntimeException("TUN establish failed")
                            vpnInterface = established
                            StunLogger.i(TAG, "VPN TUN established: fd=${established.fd}, api=${Build.VERSION.SDK_INT}")
                            updateUnderlyingNetworks()
                            established
                        }
                    },
                    startEngine = {
                        StunLogger.i(TAG, "Starting Go engine after TUN establishment")
                        val sshStatus = StunRepository.proxy.start(
                            VpnConfigBuilder.buildMySshConfig(this, profile, SOCKS_PORT, DNS_PORT)
                        )
                        if (sshStatus != 0L) {
                            fatalFailure = true
                            val message = readEngineFailureMessage("SSH Core start failed (status=$sshStatus)")
                            StunRepository.engineError.postValue(message)
                            throw RuntimeException(message)
                        }
                        StunLogger.i(TAG, "Go engine started successfully")
                    },
                    startForwarder = { tun ->
                        StunLogger.i(TAG, "Starting HEV forwarder with TUN fd=${tun.fd}")
                        startHevTunnelEngine(tun.fd)
                    }
                    )
                }

                ProfileManager.markConnected(this, profile.id)
                StunRepository.vpnState.postValue(VpnState.CONNECTED)
                currentBackoff = INITIAL_RECONNECT_DELAY // Reset backoff on success
                updateUnderlyingNetworks()
                startTrafficMonitor()

                BackgroundExemptions.applyViaShizuku(packageName)

                StunRepository.proxy.wgWait()
                if (isEngineInErrorState()) {
                    val failureReason = socketProtection.lastFailureReason
                    val isRecoverableHandoverBindFailure =
                        !userRequestedStop && (
                            failureReason == VpnSocketProtection.FailureReason.BIND_NO_NETWORK ||
                                failureReason == VpnSocketProtection.FailureReason.BIND_FAILED
                            )
                    if (isRecoverableHandoverBindFailure) {
                        val message = readEngineFailureMessage("No eligible physical network available during handover")
                        StunLogger.w(TAG, "$message (reason=$failureReason); waiting to reconnect once a physical network stabilizes")
                    } else {
                        fatalFailure = true
                        val message = readEngineFailureMessage("Go engine stopped after a terminal error")
                        StunRepository.engineError.postValue(message)
                        StunLogger.e(TAG, "Go engine entered terminal error state: $message")
                    }
                }

            } catch (e: Exception) {
                StunLogger.e(TAG, "Main Loop Interrupted", e)
            } finally {
                cleanupNativeResources(generation)
                val nextState = when {
                    userRequestedStop -> VpnState.DISCONNECTED
                    fatalFailure -> VpnState.ERROR
                    else -> VpnState.RECONNECTING
                }
                if (vpnSessionGeneration.get() == generation) {
                    StunRepository.vpnState.postValue(nextState)
                }
            }

            if (!userRequestedStop && !fatalFailure && vpnSessionGeneration.get() == generation) {
                val trigger = CompletableDeferred<Unit>()
                reconnectTrigger = trigger
                if (physicalNetworkMonitor.currentNetwork != null) {
                    trigger.complete(Unit)
                }
                withTimeoutOrNull(currentBackoff) {
                    trigger.await()
                }
                currentBackoff = if (physicalNetworkMonitor.currentNetwork != null) {
                    INITIAL_RECONNECT_DELAY
                } else {
                    (currentBackoff * 2).coerceAtMost(MAX_RECONNECT_DELAY)
                }
            }
        }
        if (!fatalFailure && vpnSessionGeneration.get() == generation) {
            StunRepository.vpnState.postValue(VpnState.DISCONNECTED)
        }
    }

    private fun isEngineInErrorState(): Boolean =
        runCatching { JSONObject(StunRepository.proxy.getState()).optString("state") == "error" }
            .getOrDefault(false)

    private fun readEngineFailureMessage(fallback: String): String {
        val errorJson = runCatching { StunRepository.proxy.getLastError() }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: return fallback
        return runCatching { JSONObject(errorJson).optString("message").takeIf { it.isNotBlank() } }
            .getOrNull() ?: fallback
    }

    private fun refreshTunMeteredIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        synchronized(tunUpdateLock) {
            if (userRequestedStop || vpnInterface == null) return
            val targetMetered = physicalNetworkMonitor.currentNetworkMetered
            if (establishedTunMetered == targetMetered) return
            val previousFd = vpnInterface?.fd
            StunLogger.i(
                TAG,
                "TUN metered refresh start: fd=$previousFd from=${establishedTunMetered ?: "unset"} " +
                    "to=$targetMetered (closing this TUN interrupts all in-flight sockets)"
            )
            try {
                val profile = ProfileManager.getSelectedProfile(this)
                val replacementTun = createVpnInterface(profile, meteredOverride = targetMetered) ?: return
                try { TTunnelService.TTunnelStopService() } catch (_: Exception) {}
                try { vpnInterface?.close() } catch (_: Exception) {}
                StunLogger.i(TAG, "TUN metered refresh: old fd=$previousFd closed, installing fd=${replacementTun.fd}")
                vpnInterface = replacementTun
                updateUnderlyingNetworks()
                startHevTunnelEngine(replacementTun.fd)
                StunLogger.i(
                    TAG,
                    "Updated VPN TUN metered policy after default-network switch: metered=$targetMetered fd=${replacementTun.fd}"
                )
            } catch (error: Exception) {
                StunLogger.w(TAG, "Failed to refresh VPN TUN metered policy: ${error.message}")
            }
        }
    }

    private fun createVpnInterface(
        profile: Profile,
        meteredOverride: Boolean? = null,
    ): ParcelFileDescriptor? {
        val isMetered = meteredOverride ?: if (
            Profile.normalizeOutboundNetworkMode(profile.outboundNetworkMode) == Profile.OUTBOUND_NETWORK_CELLULAR
        ) {
            true
        } else {
            physicalNetworkMonitor.currentNetworkMetered
        }
        val builder = Builder()
            .setSession("StunSshTunnel")
            .setMtu(VPN_MTU)
            .addAddress("10.0.0.2", 24)
            .addAddress("fd00:1::2", 64)
            .addDnsServer("8.8.8.8")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setMetered(isMetered)
        }
        establishedTunMetered = isMetered
        StunLogger.i(
            TAG,
            "VPN TUN metered policy: metered=$isMetered network=${physicalNetworkMonitor.currentNetwork ?: "none"} api=${Build.VERSION.SDK_INT}"
        )

        // 组播/多播与保留段不进隧道（与 tproxy.sh 的 DEFAULT_BYPASS_* 对齐 —— 那边默认就
        // bypass 224/4 + 240/4 + 255.255.255.255 与 ff00::/8）：UDP 组播不能被 socks5 转发
        // （connect() 直接 invalid argument），吸进隧道只会让 mDNS / SSDP / DLNA / Chromecast
        // 这类本地发现全部失效并刷连接报错。LAN 私网段刻意**不**排除 —— 与 tproxy 模式同一
        // 取舍：应用需要能代理到局域网。
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // API 33+ 有 excludeRoute，精确排除
            builder.addRoute("0.0.0.0", 0)
            builder.excludeRoute(IpPrefix(InetAddress.getByName("224.0.0.0"), 4))
            builder.excludeRoute(IpPrefix(InetAddress.getByName("240.0.0.0"), 4))
            builder.addRoute("::", 0)
            builder.excludeRoute(IpPrefix(InetAddress.getByName("ff00::"), 8))
        } else {
            // API < 33 没有 excludeRoute：用对齐的拆分路由覆盖「全量减去 224/4+240/4」。
            // v4：0-127 / 128-191 / 192-223（224-255 = 多播+保留，整体不进隧道）
            builder.addRoute("0.0.0.0", 1)
            builder.addRoute("128.0.0.0", 2)
            builder.addRoute("192.0.0.0", 3)
            // v6：0000:: – fdff::（ff00::/8 = 组播，不进隧道）
            builder.addRoute("::", 1)
            builder.addRoute("8000::", 3)
            builder.addRoute("a000::", 3)
            builder.addRoute("c000::", 3)
            builder.addRoute("e000::", 4)
            builder.addRoute("f000::", 5)
            builder.addRoute("f800::", 6)
            builder.addRoute("fc00::", 7)
        }

        applyAppFiltering(builder, profile)
        return builder.establish()
    }

    private fun applyAppFiltering(builder: Builder, profile: Profile) {
        // App 自身始终绕过 TUN，避免 protect(fd) 失效或 Go 侧漏保护时形成 VPN 回环。
        // 白名单与黑名单互斥：黑名单模式直接追加自身；白名单模式则绝不把自身加入允许列表。
        val filter = AppFilterResolver.resolve(
            overrideEnabled = profile.appFilterOverride,
            profileFilterApps = profile.filterApps,
            profileFilterMode = profile.filterMode,
            globalFilterApps = SettingsManager.getFilterApps(this),
            globalFilterMode = SettingsManager.getFilterMode(this),
        )

        if (filter.isAllowList && !filter.isEmpty) {
            val allowed = filter.packages.filterNot { it == packageName }
            if (allowed.isEmpty()) {
                // Android Builder 不允许同时配置 allowed 与 disallowed 列表，也没有“空白名单”
                // API。系统包 android 是设备上必然存在的包；仅允许它可保持“白名单中只有自身”
                // 的语义（没有任何普通 App 被送入 VPN），同时确保 Stun 自身不会进入 TUN。
                builder.addAllowedApplication("android")
                StunLogger.w(TAG, "App allow-list contained only this app; keeping VPN closed to third-party apps")
                StunLogger.i(TAG, "VPN owner package is excluded by allow-list semantics: $packageName")
            } else {
                var added = 0
                allowed.forEach { app ->
                    try {
                        builder.addAllowedApplication(app)
                        added++
                    } catch (e: Exception) {
                        StunLogger.w(TAG, "Failed to allow app $app: ${e.message}")
                    }
                }
                if (added == 0) {
                    // 所有白名单项都无效时也不能让 Builder 回到“默认全允许”。
                    builder.addAllowedApplication("android")
                    StunLogger.w(TAG, "No valid app allow-list entries; keeping VPN closed to third-party apps")
                }
                StunLogger.i(TAG, "VPN owner package is excluded by allow-list semantics: $packageName")
            }
            return
        }

        // Empty filtering still means "include all other apps", but the VPN owner
        // must never be routed into its own TUN. If Android rejects this exclusion,
        // fail TUN establishment instead of silently risking an outer-socket loop.
        try {
            builder.addDisallowedApplication(packageName)
            StunLogger.i(TAG, "VPN explicitly excludes its own package from TUN routing: $packageName")
        } catch (e: Exception) {
            StunLogger.e(TAG, "Cannot exclude VPN owner from TUN routing; refusing to establish VPN", e)
            throw IllegalStateException("Failed to exclude VPN owner package from VPN routing: $packageName", e)
        }

        if (!filter.isEmpty) {
            filter.packages.filterNot { it == packageName }.forEach { app ->
                try {
                    builder.addDisallowedApplication(app)
                } catch (e: Exception) {
                    StunLogger.w(TAG, "Failed to block app $app: ${e.message}")
                }
            }
        }
    }

    private fun startHevTunnelEngine(fd: Int) {
        // 文件名刻意与 tproxy 模式错开：历史上两边都写 `cacheDir/tproxy.conf`，而 tproxy 模式的
        // `tproxy.sh` 会 source 同名文件 —— 用户先跑 VPN 再切 tproxy，脚本就会 source 到这份
        // YAML。tproxy 侧已改名 `tproxy_rules.conf`，这里也用回自己的名字，双向断掉这个耦合。
        val confFile = File(cacheDir, FILE_HEV_TUNNEL_CONF)
        try {
            // hev 是本地 SOCKS5 的客户端：myssh 开了入站认证，这里必须带上同一组凭据
            val socks5Creds = if (SettingsManager.isSocks5AuthEnabled(this)) {
                SettingsManager.getSocks5AuthUser(this) to SettingsManager.getSocks5AuthPass(this)
            } else null
            FileOutputStream(confFile).use { it.write(VpnConfigBuilder.buildHevSocks5TunnelConfig(SOCKS_PORT, socks5Creds).toByteArray()) }

            // This method is called by VpnStartupSequence on the IO session loop.
            // Invoke JNI synchronously so startup cannot report CONNECTED while the
            // native start request is still queued in an unobserved child coroutine.
            // TTunnelStartService is a void JNI API: return means the native start
            // request was accepted, not that every forwarded flow is already healthy.
            StunLogger.i(TAG, "Submitting HEV native start request: fd=$fd config=${confFile.absolutePath}")
            TTunnelService.TTunnelStartService(confFile.absolutePath, fd)
            StunLogger.i(TAG, "HEV native start request returned: fd=$fd")
        } catch (e: IOException) {
            StunLogger.e(TAG, "Failed to write HEV config; aborting VPN startup", e)
            throw IllegalStateException("Failed to write HEV configuration", e)
        }
    }

    private fun cleanupNativeResources(generation: Long) {
        synchronized(nativeResourceLock) {
            if (vpnSessionGeneration.get() != generation) {
                StunLogger.w(TAG, "Skipping stale native cleanup: vpn_session_generation=$generation current_generation=${vpnSessionGeneration.get()}")
                return
            }
        app.fjj.stun.util.LatencyProber.stop(this)
        StunRepository.resetSessionMetrics()
        try { myssh.Myssh.registerTrafficCallback(null) } catch (_: Exception) {}
        try { myssh.Myssh.registerSysInfoCallback(null) } catch (_: Exception) {}
        // Stop the Go engine before releasing its protector. cleanup can be
        // called concurrently from stopVpnService and the session-loop finally.
        try { StunRepository.proxy.stop() } catch (_: Exception) {}
        try { myssh.Myssh.registerProtector(null) } catch (_: Exception) {}
        try { myssh.Myssh.setPhysicalDnsServers("") } catch (_: Exception) {}
        try { myssh.Myssh.setProtectorRequired(false) } catch (_: Exception) {}
        synchronized(tunUpdateLock) {
            try { TTunnelService.TTunnelStopService() } catch (_: Exception) {}
            try {
                vpnInterface?.close()
                vpnInterface = null
            } catch (_: Exception) {}
            establishedTunMetered = null
            lastBoundPhysicalNetwork = null
            pendingReconnectAfterOutage = false
        }
        }
    }

    private fun stopVpnService() {
        signalPhysicalNetworkWaiters()
        releaseLocks()
        unregisterNetworkCallback()
        val generation = vpnSessionGeneration.get()
        serviceScope.launch {
            saveFinalTrafficStats(generation)
            // Unblock wgWait for this session only. The generation guard prevents
            // this delayed cleanup from touching a subsequently started session.
            cleanupNativeResources(generation)
        }
        // 收尾统一交给 onSessionLoopExited（stopForeground/stopSelf + 排队重连）。
        // 看门狗兜底：wgWait 万一卡死，循环永远不退出，服务就会赖在前台 ——
        // 这是旧代码"无条件 stopSelf"能掩盖、但改回按循环退出停服后必须补上的安全网。
        serviceScope.launch(Dispatchers.Main) {
            delay(STOP_WATCHDOG_MS)
            if (loopJob?.isActive == true && !pendingStart) {
                StunLogger.w(TAG, "Session loop did not exit after stop request; forcing service stop")
                loopJob?.cancel()
                isForegroundStarted = false
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private fun saveFinalTrafficStats(generation: Long) {
        synchronized(nativeResourceLock) {
            if (vpnSessionGeneration.get() != generation) {
                StunLogger.d(TAG, "Skipping stale traffic flush: vpn_session_generation=$generation current_generation=${vpnSessionGeneration.get()}")
                return
            }
            // Flush only this session's pending delta. The generation lock prevents
            // a delayed stop callback from flushing/resetting counters of a new session.
            statsSink.flushPending(currentTxTotal, currentRxTotal)
            currentTxTotal = 0L
            currentRxTotal = 0L
        }
    }

    /** 同步进入前台：在 startForegroundService 的时限窗口内必须被调用，不能经过协程调度。 */
    private fun startForegroundNow(contentText: String): Boolean {
        if (isForegroundStarted) return true
        return try {
            val notification = buildNotification(contentText)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            isForegroundStarted = true
            true
        } catch (e: Exception) {
            StunLogger.e(TAG, "startForeground failed; foreground service cannot continue", e)
            false
        }
    }

    private fun buildNotification(contentText: String): android.app.Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm?.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.service_mode_vpn), NotificationManager.IMPORTANCE_LOW)
        )

        val stopIntent = Intent(this, MyVpnService::class.java).apply { action = ACTION_STOP }
        val stopPendingIntent = android.app.PendingIntent.getService(
            this, 0, stopIntent,
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
        )

        val mainIntent = packageManager.getLaunchIntentForPackage(packageName)
            ?: Intent().setClassName(this, "app.fjj.stun.ui.MainActivity")
        val mainPendingIntent = android.app.PendingIntent.getActivity(
            this, 0, mainIntent,
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(contentText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(contentText))
            .setSubText(currentProfileName)
            .setSmallIcon(R.drawable.ic_notification)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(mainPendingIntent)
            .addAction(R.drawable.ic_pause, getString(R.string.disconnect), stopPendingIntent)
            .build()
    }

    private fun updateNotification(contentText: String? = null) {
        val text = contentText ?: getString(R.string.notif_text)
        if (!isForegroundStarted) {
            startForegroundNow(text)
            return
        }
        serviceScope.launch(Dispatchers.Main) {
            getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, buildNotification(text))
        }
    }

    private fun startTrafficMonitor() {
        myssh.Myssh.registerTrafficCallback(TrafficCallback { txRate: Long, rxRate: Long, txTotal: Long, rxTotal: Long, activeConns: Long, totalConns: Long ->
            serviceScope.launch {
                updateStats(txRate, rxRate, txTotal, rxTotal, activeConns, totalConns)
            }
        })

        myssh.Myssh.registerSysInfoCallback(SysInfoCallback { cpuPercent: Double, memAllocMB: Double, memSysMB: Double, goroutines: Long ->
            serviceScope.launch {
                updateSysInfo(cpuPercent, memAllocMB, memSysMB, goroutines)
            }
        })

        app.fjj.stun.util.LatencyProber.start(this)
    }

    private fun updateStats(txRate: Long, rxRate: Long, txTotal: Long, rxTotal: Long, activeConns: Long, totalConns: Long) {
        currentTxRate = txRate
        currentRxRate = rxRate
        currentTxTotal = txTotal
        currentRxTotal = rxTotal
        currentActiveConns = activeConns
        currentTotalConns = totalConns

        // 增量落库 / LiveData 刷新全在 sink 里，两种服务模式共用一份（口径漂移过一次，见 TrafficStatsSink）。
        statsSink.ingest(txRate, rxRate, txTotal, rxTotal)

        refreshNotification()
    }

    private fun updateSysInfo(cpu: Double, mem: Double, memSys: Double, goroutines: Long) {
        currentCpu = cpu
        currentMem = mem
        currentMemSys = memSys
        currentGoroutines = goroutines
        refreshNotification()
    }

    private val speedThrottle = SpeedRefreshThrottle()

    private fun refreshNotification() {
        if (!SettingsManager.getShowNotificationSpeed(this)) {
            return
        }
        // 节流间隔与 tproxy 模式共用 [SpeedRefreshThrottle.DEFAULT_INTERVAL_MS]：
        // 两种服务模式的刷新频率必须一致，否则切换模式时通知的"跳动感"会突变。
        if (!speedThrottle.shouldRefresh()) {
            return
        }

        val statusText = "↑ ${app.fjj.stun.util.AppUtils.formatSpeed(currentTxRate)} (${app.fjj.stun.util.AppUtils.formatBytes(currentTxTotal)}) " +
                "↓ ${app.fjj.stun.util.AppUtils.formatSpeed(currentRxRate)} (${app.fjj.stun.util.AppUtils.formatBytes(currentRxTotal)}) | " +
                "Conns: $currentActiveConns/$currentTotalConns | " +
                "CPU: ${String.format(Locale.US, "%.1f", currentCpu)}% MEM: ${String.format(Locale.US, "%.1f", currentMem)}MB/${String.format(Locale.US, "%.1f", currentMemSys)}MB G: $currentGoroutines"

        updateNotification(statusText)
    }

    override fun onDestroy() {
        userRequestedStop = true
        signalPhysicalNetworkWaiters()
        releaseLocks()
        unregisterNetworkCallback()
        // 收尾不再让主线程无界等待：统计落库有界等（Room 不允许主线程访问，只能留在 IO），
        // 原生资源释放彻底异步。契约与取值依据见 VpnTeardown。
        val generation = vpnSessionGeneration.get()
        val blockedMs = VpnTeardown.run(
            flushStats = { saveFinalTrafficStats(generation) },
            cleanupNative = { cleanupNativeResources(generation) },
            onError = { what, t -> StunLogger.w(TAG, "Teardown $what failed: ${t.message}") },
        )
        StunLogger.i(TAG, "Teardown: main thread blocked ${blockedMs}ms")
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onRevoke() {
        userRequestedStop = true
        stopVpnService()
        super.onRevoke()
    }
}
