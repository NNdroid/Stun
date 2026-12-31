package app.fjj.stun.repo

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.text.SpannableStringBuilder
import androidx.lifecycle.MutableLiveData
import myssh.TunnelEventCallback
import app.fjj.stun.util.CrashHistoryStore
import app.fjj.stun.util.QualityCalculator
import app.fjj.stun.util.QualityScore
import app.fjj.stun.util.PingResults

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/** Rolling connection-quality statistics for the active VPN session. */
data class ConnectionQualityStats(
    val currentMs: Long = -1L,
    val sshHandshakeAverageMs: Long = -1L,
    val sshHandshakeP95Ms: Long = -1L,
    val sshHandshakeJitterMs: Long = -1L,
    val httpAverageMs: Long = -1L,
    val httpP95Ms: Long = -1L,
    val httpJitterMs: Long = -1L,
    val averageMs: Long = -1L,
    val minMs: Long = -1L,
    val maxMs: Long = -1L,
    val jitterMs: Long = -1L,
    val lossPercent: Double = 0.0,
    val p95Ms: Long = -1L,
    val successfulSamples: Int = 0,
    val totalSamples: Int = 0,
    val updatedAtMs: Long = 0L,
) {
    companion object { val unknown = ConnectionQualityStats() }
}

object StunRepository {
    private const val MAX_LOG_SIZE = 100000
    private const val RATE_HISTORY_MAX = 24

    private val appLogBuilder = SpannableStringBuilder()
    private val tunnelLogBuilder = StringBuilder()

    // 当前会话起点（epochMs）。进入 CONNECTED 时记时，离开链路（断开/连接中/错误）时清零。
    // 单独拎出来是因为小组件「运行时长」需要一个“本次连接持续了多久”的起点，
    // 而 vpnState 是零散 postValue 的，靠调用方各自维护极易漏记。
    @Volatile
    private var sessionStartMs: Long = 0L

    /** 本次会话起点；0 表示当前无活动会话。供小组件「运行时长」使用。 */
    fun sessionStartedAt(): Long = sessionStartMs

    private fun trackSession(state: VpnState) {
        when (state) {
            // 首次进入已连接才记时；重连期间的 CONNECTED 不会重置起点，保证时长连续
            VpnState.CONNECTED -> if (sessionStartMs == 0L) sessionStartMs = System.currentTimeMillis()
            // 重连是从已连接滑出去的中间态，会话并未结束，保留起点
            VpnState.RECONNECTING -> Unit
            // 其余状态都意味着会话终结：显式断开、初次连接中、致命错误
            VpnState.DISCONNECTED, VpnState.CONNECTING, VpnState.ERROR -> {
                sessionStartMs = 0L
                resetSessionMetrics()
            }
        }
    }

    // 覆写写入点而非逐个改调用方：vpnState 在全工程有多处 postValue，
    // 集中在这里记账可以保证任何一处状态推进都被覆盖，不会漏。
    val vpnState = object : MutableLiveData<VpnState>(VpnState.DISCONNECTED) {
        override fun setValue(value: VpnState) {
            trackSession(value)
            super.setValue(value)
        }

        override fun postValue(value: VpnState) {
            trackSession(value)
            super.postValue(value)
        }
    }
    // 当前选中的节点 ID 变更流，供手机/TV/车载/手表/XR/小组件同步选中态
    val selectedProfileId = MutableLiveData<String?>(null)
    // 节点列表测速缓存（profileId -> 展示文案），避免 Fragment 重建或切页后丢失延迟徽章
    private val nodeDelayCache = LinkedHashMap<String, String>()
    private val nodeDelayLock = Any()
    val nodeDelays = MutableLiveData<Map<String, String>>(emptyMap())

    fun updateNodeDelay(profileId: String, label: String?) {
        if (profileId.isBlank()) return
        val snapshot = synchronized(nodeDelayLock) {
            if (label.isNullOrBlank()) nodeDelayCache.remove(profileId)
            else nodeDelayCache[profileId] = label
            nodeDelayCache.toMap()
        }
        nodeDelays.postValue(snapshot)
    }

    fun updateNodeDelays(delays: Map<String, String>) {
        if (delays.isEmpty()) return
        val snapshot = synchronized(nodeDelayLock) {
            delays.forEach { (id, label) ->
                if (id.isNotBlank()) {
                    if (label.isBlank()) nodeDelayCache.remove(id)
                    else nodeDelayCache[id] = label
                }
            }
            nodeDelayCache.toMap()
        }
        nodeDelays.postValue(snapshot)
    }

    fun nodeDelaysSnapshot(): Map<String, String> =
        synchronized(nodeDelayLock) { nodeDelayCache.toMap() }
    // 引擎上报的致命/连接错误，供主 UI 直接提示（解决“报错不知道”）
    val engineError = MutableLiveData<String?>(null)
    // 🌟 核心引擎崩溃/Panic 拦截事件（存放完整崩溃堆栈供 UI 弹窗展示）
    val crashEvent = MutableLiveData<String?>(null)
    val appLogs = MutableLiveData<CharSequence>("")
    val tunnelLogs = MutableLiveData("")
    val txRate = MutableLiveData(0L)
    val rxRate = MutableLiveData(0L)
    val txTotal = MutableLiveData(0L)
    val rxTotal = MutableLiveData(0L)
    // 连接期 TCP 握手 RTT（ms），-1 = 未测得。由 LatencyProber 周期刷新，供小组件显示。
    val latencyMs = MutableLiveData(-1L)

    private fun <T> publishLiveData(target: MutableLiveData<T>, value: T) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            target.value = value
        } else {
            target.postValue(value)
        }
    }

    /** 清空单次隧道会话的实时指标（速率/累计/时延/图表/评分），防止断开后多端继续展示旧值。 */
    fun resetSessionMetrics() {
        publishLiveData(txRate, 0L)
        publishLiveData(rxRate, 0L)
        publishLiveData(txTotal, 0L)
        publishLiveData(rxTotal, 0L)
        publishLiveData(latencyMs, -1L)
        clearRateHistory()
        clearConnectionQuality()
    }
    // 最近 N 个速率采样点，供小组件迷你柱状图绘制（仅内存，不落库）。
    private val rateHistory = ArrayDeque<Pair<Long, Long>>()
    private val rateHistoryLock = Any()

    fun recordRateSample(tx: Long, rx: Long) {
        synchronized(rateHistoryLock) {
            rateHistory.addLast(tx to rx)
            while (rateHistory.size > RATE_HISTORY_MAX) rateHistory.removeFirst()
        }
    }

    fun rateHistorySnapshot(): List<Pair<Long, Long>> =
        synchronized(rateHistoryLock) { rateHistory.toList() }

    fun clearRateHistory() {
        synchronized(rateHistoryLock) { rateHistory.clear() }
    }

    // ── 连接质量综合评分（②功能）──
    // 最近 N 个延迟样本（环形）+ 本会话出口变化次数，供 QualityCalculator 算 jitter / 出口稳定性。
    private val qualityLock = Any()
    private val latencyAttempts = ArrayDeque<PingResults.Breakdown?>()
    // One Go-aggregated attempt per minute × 30 rounds = approximately 30 minutes.
    private const val LATENCY_ATTEMPTS_MAX = 30
    private var exitChangeCount = 0
    val connectionQuality = MutableLiveData(QualityScore.unknown)
    val connectionQualityStats = MutableLiveData(ConnectionQualityStats.unknown)
    val latencyTrend = MutableLiveData<List<Long>>(emptyList())

    /** Record every attempt, including failures, so packet loss is not hidden. */
    fun recordLatencyAttempt(result: PingResults.Breakdown?) {
        synchronized(qualityLock) {
            latencyAttempts.addLast(result?.takeIf { it.totalMs > 0L })
            while (latencyAttempts.size > LATENCY_ATTEMPTS_MAX) latencyAttempts.removeFirst()
        }
        recomputeConnectionQuality()
    }

    /** 出口 IP 发生变化时记一次（由 HomeFragment 在 ExitInfoStore.save 返回 true 处调用）。 */
    fun noteExitChanged() {
        synchronized(qualityLock) { exitChangeCount++ }
    }

    fun clearConnectionQuality() {
        synchronized(qualityLock) {
            latencyAttempts.clear()
            exitChangeCount = 0
        }
        connectionQuality.postValue(QualityScore.unknown)
        connectionQualityStats.postValue(ConnectionQualityStats.unknown)
        latencyTrend.postValue(emptyList())
    }

    /** Rebuild the rolling statistics and composite score from the same bounded sample window. */
    fun recomputeConnectionQuality() {
        val snapshot: Pair<List<PingResults.Breakdown?>, Int> = synchronized(qualityLock) {
            Pair(latencyAttempts.toList(), exitChangeCount)
        }
        val attempts: List<PingResults.Breakdown?> = snapshot.first
        val changes: Int = snapshot.second
        val samples = attempts.filterNotNull()
        val totals = samples.map { it.totalMs }
        val handshakes = samples.map { it.handshakeMs }.filter { it >= 0L }
        val http = samples.map { it.httpMs }.filter { it >= 0L }
        val lat = totals.lastOrNull() ?: -1L
        latencyTrend.postValue(totals)
        if (attempts.isEmpty()) {
            connectionQuality.postValue(QualityScore.unknown)
            connectionQualityStats.postValue(ConnectionQualityStats.unknown)
            return
        }
        val loss = attempts.count { it == null } * 100.0 / attempts.size
        if (samples.isEmpty()) {
            // A measured window with no successful probes is 100% loss, not "unknown".
            connectionQuality.postValue(QualityCalculator.compute(p95Ms = -1L, httpP95Ms = -1L, totalJitterMs = -1L, httpJitterMs = -1L, lossPercent = loss, exitChanges = changes))
            connectionQualityStats.postValue(ConnectionQualityStats.unknown.copy(
                totalSamples = attempts.size,
                successfulSamples = 0,
                lossPercent = loss,
                updatedAtMs = System.currentTimeMillis(),
            ))
            return
        }
        val sorted = totals.sorted()
        val sortedHandshake = handshakes.sorted()
        val sortedHttp = http.sorted()
        val jitter = QualityCalculator.jitter(totals)
        val httpJitter = QualityCalculator.jitter(http)
        val p95Index = (kotlin.math.ceil(sorted.size * 0.95).toInt() - 1).coerceAtLeast(0)
        val handshakeP95Index = (kotlin.math.ceil(sortedHandshake.size * 0.95).toInt() - 1).coerceAtLeast(0)
        val httpP95Index = (kotlin.math.ceil(sortedHttp.size * 0.95).toInt() - 1).coerceAtLeast(0)
        connectionQualityStats.postValue(ConnectionQualityStats(
            currentMs = lat,
            sshHandshakeAverageMs = handshakes.average().takeIf { handshakes.isNotEmpty() }?.toLong() ?: -1L,
            sshHandshakeP95Ms = sortedHandshake.getOrNull(handshakeP95Index) ?: -1L,
            sshHandshakeJitterMs = if (handshakes.size >= 2) QualityCalculator.jitter(handshakes) else -1L,
            httpAverageMs = http.average().takeIf { http.isNotEmpty() }?.toLong() ?: -1L,
            httpP95Ms = sortedHttp.getOrNull(httpP95Index) ?: -1L,
            httpJitterMs = if (http.size >= 2) httpJitter else -1L,
            averageMs = totals.average().toLong(),
            minMs = sorted.first(),
            maxMs = sorted.last(),
            // One successful sample cannot establish variation; keep jitter unknown until a pair exists.
            jitterMs = if (samples.size >= 2) jitter else -1L,
            lossPercent = loss,
            p95Ms = sorted[p95Index],
            successfulSamples = samples.size,
            totalSamples = attempts.size,
            updatedAtMs = System.currentTimeMillis(),
        ))
        connectionQuality.postValue(QualityCalculator.compute(
            p95Ms = sorted[p95Index],
            httpP95Ms = sortedHttp.getOrNull(httpP95Index) ?: -1L,
            totalJitterMs = if (samples.size >= 2) jitter else -1L,
            httpJitterMs = if (http.size >= 2) httpJitter else -1L,
            lossPercent = loss,
            exitChanges = changes,
        ))
    }
    // Go 引擎对象句柄：gomobile 绑定的唯一公开入口，所有控制调用（load/start/stop/ping/回调）走它
    // 放到独立私有 object 里延迟初始化，确保纯 JVM 单元测试访问 LiveData 时不会触发 JNI 加载。
    private object NativeBridge {
        val proxy: myssh.SshTProxy = myssh.Myssh.newSshTProxy()
    }

    val proxy: myssh.SshTProxy
        get() = NativeBridge.proxy

    // ── SSH 握手信息（服务器标识，供连接详情面板展示）──────────────────────────
    // 由 Go 引擎在真实握手时记录（proxy.go 的 recordSSHHandshakeVersion / recordSSHHandshakeBanner），
    // 这里只做 JSON → 模型的薄封装。数据驻留在引擎进程内存中，未握手过该地址时为空。
    data class SshHandshakeInfo(
        /** 该条信息的来源 SSH 地址；调用方应核对它与当前展示节点的地址一致，避免串节点 */
        val address: String = "",
        /** RFC 4253 版本标识行，如 SSH-2.0-OpenSSH_9.6；认证通过后才可达 */
        @SerializedName("server_version") val serverVersion: String = "",
        /** 认证阶段服务端提示文本（MOTD / 登录告知），服务端未配置时为空 */
        val banner: String = ""
    )

    private val handshakeGson = Gson()

    /**
     * 读取 [sshAddr] 最近一次真实 SSH 握手信息；从未握手过该地址返回 null。
     * Go 侧在地址无记录时会回退到最近一次握手，故节点切换后依然能取到当前连接的信息。
     */
    fun getSshHandshakeInfo(sshAddr: String): SshHandshakeInfo? {
        if (sshAddr.isBlank()) return null
        val json = runCatching { proxy.getSSHHandshakeInfo(sshAddr) }.getOrNull()
        if (json.isNullOrBlank()) return null
        return runCatching { handshakeGson.fromJson(json, SshHandshakeInfo::class.java) }.getOrNull()
    }

    // 🌟 结构化日志队列（有界环形，零 GC 抖动，供列表 UI 直接消费）
    private const val MAX_LOG_ENTRIES = 1000
    private const val LOG_PUBLISH_DELAY_MS = 100L
    private val logEntriesList = ArrayList<LogEntry>(MAX_LOG_ENTRIES)
    val logEntries = MutableLiveData<List<LogEntry>>(emptyList())
    private val mainHandler = Handler(Looper.getMainLooper())
    private val logPublishPending = AtomicBoolean(false)
    private var logEntriesVersion = 0L

    /**
     * 追加结构化日志
     */
    fun appendLogEntry(entry: LogEntry) {
        synchronized(logEntriesList) {
            if (logEntriesList.size >= MAX_LOG_ENTRIES) {
                val trimCount = MAX_LOG_ENTRIES / 10
                logEntriesList.subList(0, trimCount).clear()
            }
            logEntriesList.add(entry)
            logEntriesVersion++
        }
        scheduleLogEntriesPublish()
        appendAppLog(entry.fullText + "\n")
    }

    private fun scheduleLogEntriesPublish() {
        if (!logPublishPending.compareAndSet(false, true)) return
        mainHandler.postDelayed({
            val snapshot: List<LogEntry>
            val publishedVersion: Long
            synchronized(logEntriesList) {
                snapshot = ArrayList(logEntriesList)
                publishedVersion = logEntriesVersion
            }
            logEntries.value = snapshot
            logPublishPending.set(false)
            val changedWhilePublishing = synchronized(logEntriesList) {
                logEntriesVersion != publishedVersion
            }
            if (changedWhilePublishing) scheduleLogEntriesPublish()
        }, LOG_PUBLISH_DELAY_MS)
    }

    /**
     * 向 App 日志源追加内容
     */
    fun appendAppLog(text: CharSequence) {
        synchronized(appLogBuilder) {
            appLogBuilder.append(text)
            if (appLogBuilder.length > MAX_LOG_SIZE) {
                val removeCount = MAX_LOG_SIZE / 10
                val firstLineEnd = appLogBuilder.indexOf("\n", removeCount)
                if (firstLineEnd != -1) {
                    appLogBuilder.delete(0, firstLineEnd + 1)
                } else {
                    appLogBuilder.delete(0, removeCount)
                }
            }
            appLogs.postValue(SpannableStringBuilder(appLogBuilder))
        }
    }

    @Synchronized
    fun clearLogs() {
        synchronized(appLogBuilder) {
            appLogBuilder.clear()
            appLogs.postValue("")
        }
        synchronized(tunnelLogBuilder) {
            tunnelLogBuilder.setLength(0)
            tunnelLogs.postValue("")
        }
        synchronized(logEntriesList) {
            logEntriesList.clear()
            logEntriesVersion++
            logEntries.postValue(emptyList())
        }
    }

    fun setupLogBridge() {
        StunLogger.logEntryListener = { entry -> appendLogEntry(entry) }
    }

    /**
     * 注册 Go 引擎事件回调：把连通/重连/停止状态映射到 vpnState，
     * 把致命/连接错误推到 engineError，把崩溃 Panic 推到 crashEvent 供主 UI 弹窗。
     */
    fun registerEngineCallback(ctx: Context) {
        proxy.setEngineCallback(object : myssh.EngineCallback {
            override fun onState(state: String?, detail: String?) {
                when (state) {
                    "connected" -> {
                        vpnState.postValue(VpnState.CONNECTED)
                        engineError.postValue(null) // 连通后清空历史错误提示
                    }
                    "reconnecting" -> vpnState.postValue(VpnState.RECONNECTING)
                    "error" -> vpnState.postValue(VpnState.ERROR)
                    // Stop follows terminal cleanup too. Do not erase the visible ERROR
                    // state after the engine has already reported why it stopped.
                    "stopped" -> if (vpnState.value != VpnState.ERROR) {
                        vpnState.postValue(VpnState.DISCONNECTED)
                    }
                }
            }

            override fun onNodeEvent(nodeId: String?, event: String?, detail: String?) {
                // 节点级事件暂仅记日志，便于排查单节点连通问题
                if (event == "failed") {
                    StunLogger.e("Engine", "Node $nodeId failed: $detail")
                }
            }

            override fun onError(code: Long, msg: String?) {
                val text = msg ?: "unknown error (code=$code)"
                StunLogger.e("Engine", "Error($code): $text")
                engineError.postValue(text)
            }

            override fun onCrash(crashReport: String?) {
                val report = crashReport ?: "Unknown core panic"
                StunLogger.e("GoCrash", report)
                crashEvent.postValue(report)
                // JVM 崩溃走 CrashHandler 记录；这里是 Go 引擎 Panic 的独立入口。
                // 注意与 initCrashOutput 写 cacheDir/crash.log 不是一回事：那个只在 Go 真
                // Fatal（recover 都来不及）时触发，且只留一份、下次启动就被重命名归档。
                CrashHistoryStore.record(ctx, CrashHistoryStore.TYPE_GO_PANIC, report)
            }
        })

        // 隧道生命周期事件（myssh eafc4b2+）：established/reconnecting/died 等。
        // 仅记日志分级展示；vpnState 仍由 EngineCallback 独家管理，避免双重状态迁移。
        myssh.Myssh.registerTunnelEventCallback(TunnelEventCallback { tunnel, kind, session, detail ->
            val text = buildString {
                append(tunnel ?: "tunnel")
                if (!session.isNullOrBlank()) append(" [").append(session).append(']')
                append(' ').append(kind ?: "unknown")
                if (!detail.isNullOrBlank()) append(' ').append(detail)
            }
            when (kind) {
                "tunnel_established" -> StunLogger.i("Tunnel", text)
                "tunnel_reconnecting", "tunnel_handshake_retrying" -> StunLogger.w("Tunnel", text)
                "tunnel_died", "tunnel_target_denied" -> StunLogger.e("Tunnel", text)
                else -> StunLogger.i("Tunnel", text)
            }
        })
    }

    /**
     * 初始化崩溃输出重定向文件（Go 1.23+ debug.SetCrashOutput 兜底）
     */
    fun initCrashOutput(ctx: Context) {
        try {
            val crashFile = File(ctx.cacheDir, "crash.log")
            proxy.initCrashOutput(crashFile.absolutePath)
        } catch (e: Throwable) {
            StunLogger.e("GoCrash", "Failed to init crash output: ${e.message}")
        }
    }

    /**
     * 检查上次运行是否有遗留的致命崩溃日志，若有则读取返回并备份归档
     */
    fun checkPreviousCrash(ctx: Context): String? {
        val crashFile = File(ctx.cacheDir, "crash.log")
        if (crashFile.exists() && crashFile.length() > 0) {
            return try {
                val content = crashFile.readText()
                val backupFile = File(ctx.cacheDir, "crash_prev.log")
                if (backupFile.exists()) backupFile.delete()
                crashFile.renameTo(backupFile)
                content
            } catch (e: Throwable) {
                null
            }
        }
        return null
    }

    fun getAppLogFilePath(ctx: Context): String = File(ctx.cacheDir, "app.log").absolutePath
    fun getTunnelLogFilePath(ctx: Context): String = File(ctx.cacheDir, "go.log").absolutePath
}
