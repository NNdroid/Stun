package app.fjj.stun.car

import android.app.Application
import androidx.work.Configuration
import app.fjj.stun.repo.ProfileManager
import app.fjj.stun.repo.SettingsManager
import app.fjj.stun.repo.StunLogger
import app.fjj.stun.repo.StunRepository
import app.fjj.stun.repo.VpnState
import app.fjj.stun.service.VpnControls
import kotlinx.coroutines.delay
import app.fjj.stun.util.AppBootstrap
import app.fjj.stun.util.KeystoreUtils
import app.fjj.stun.util.LocaleHelper
import myssh.LogReceiver

class CarApp : Application(), Configuration.Provider {
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setMinimumLoggingLevel(if (BuildConfig.DEBUG) android.util.Log.DEBUG else android.util.Log.INFO)
            .build()

    private var goLogReceiver: LogReceiver? = null

    override fun onCreate() {
        super.onCreate()

        runCatching { app.fjj.stun.util.StunHttpClient.initialize(this) }

        // Guard every step like the phone app (StunApp) does: KeystoreUtils.init throws
        // RuntimeException on keystore failures and native lib load throws UnsatisfiedLinkError
        // (an Error, not an Exception) — unguarded, either one crashes the app before the
        // first activity is ever shown.
        runCatching { app.fjj.stun.util.CrashHandler.init(this) }
        runCatching { LocaleHelper.applyLocale(this) }
        runCatching { initLogger() }
        runCatching { KeystoreUtils.init(this) }
        runCatching {
            StunRepository.setupLogBridge()
            StunRepository.registerEngineCallback(this)
            StunRepository.initCrashOutput(this)
        }

        // Multi-MB geo asset copies must not run on the main thread (ANR on slow Car hardware).
        // 交给 AppBootstrap：IO + 判定只此一处（规则库不再看 last_update_time，见 needsDeploy），
        // 规则库更新检查也由它在部署完成后做 —— 部署还在跑时去问「文件在不在」只会白排下载。
        AppBootstrap.start(this)

        // 远程控制监听面（蓝牙 / 局域网同步）统一入口：进程被回收后随 Application 重建回来。
        // 之前蓝牙只在这一行起，进程被系统回收后没有前台保活服务把进程顶在 foreground 优先级，
        // 通道随进程一起消失，WorkManager / Service 唤活又不会重建 Activity ⇒ 车机远控彻底没了。
        runCatching {
            app.fjj.stun.remote.RemoteControlHost.enableLanSync()
            // 状态源必须进程级注册：原先挂在 CarMainActivity 上，界面一销毁就被置 null，
            // 手机只看到一份 profileCount=0 的空状态（重新打开界面又恢复，看着像「必须开着
            // App 才有数据」）。BT 是车机主用的通道，但 LAN 也一并注册 —— enableLanSync 就在
            // 上面，两个通道共享同一个数据源，不会出现一条有数据、另一条没有。
            val tvStatusProvider: () -> app.fjj.stun.remote.TvStatusResponse =
                { app.fjj.stun.remote.TvStatusSource.build(this) }
            app.fjj.stun.remote.BluetoothSyncManager.tvStatusProvider = tvStatusProvider
            app.fjj.stun.remote.RemoteSyncManager.tvStatusProvider = tvStatusProvider
            // LAN remote control must not depend on CarMainActivity being visible. Android Auto
            // runs on the phone while this AAOS app is a background target; keep the safe
            // service-level dispatcher registered for the lifetime of the process.
            app.fjj.stun.remote.RemoteSyncManager.onRemoteControlRequested = { action, profileId ->
                handleLanRemoteControl(action, profileId)
            }
            app.fjj.stun.remote.RemoteControlHost.startAll(this)
        }
    }

    private suspend fun handleLanRemoteControl(action: String, profileId: String?): Boolean {
        return runCatching {
            when (action) {
                "start_vpn" -> {
                    if (profileId != null) {
                        val exists = ProfileManager.getProfiles(this).any { it.id == profileId }
                        if (!exists) return@runCatching false
                        SettingsManager.setSelectedProfileId(this, profileId)
                    }
                    startVpnWithoutActivity()
                }
                "stop_vpn" -> {
                    VpnControls.stop(this)
                    true
                }
                "restart_vpn" -> {
                    VpnControls.stop(this)
                    delay(600L)
                    var waitedMs = 0L
                    while (isVpnTransitioning() && waitedMs < 3_000L) {
                        delay(100L)
                        waitedMs += 100L
                    }
                    startVpnWithoutActivity()
                }
                "select_profile" -> {
                    if (profileId.isNullOrBlank() || isVpnTransitioning() ||
                        StunRepository.vpnState.value == VpnState.CONNECTED
                    ) {
                        false
                    } else {
                        val exists = ProfileManager.getProfiles(this).any { it.id == profileId }
                        if (exists) SettingsManager.setSelectedProfileId(this, profileId)
                        exists
                    }
                }
                else -> false
            }
        }.onFailure { error ->
            StunLogger.e("CarApp", "LAN remote control '$action' failed", error)
        }.getOrDefault(false)
    }

    /**
     * Start without an Activity only when Android has already granted VPN consent.
     * If consent is missing, leave the service stopped and ask the user to open Stun
     * on the target head unit to complete the system permission flow.
     */
    private fun startVpnWithoutActivity(): Boolean {
        var consentRequired = false
        VpnControls.start(this) { consentRequired = true }
        return !consentRequired
    }

    private fun isVpnTransitioning(): Boolean {
        val state = StunRepository.vpnState.value ?: VpnState.DISCONNECTED
        return state == VpnState.CONNECTING || state == VpnState.RECONNECTING
    }

    private fun initLogger() {
        try {
            StunLogger.init(this)
            val logPath = StunRepository.getTunnelLogFilePath(this)
            val logLevel = SettingsManager.getLogLevel(this)
            StunLogger.setLogLevel(logLevel)

            StunLogger.i("CarApp", "Initializing Go bridge for Car... Path: $logPath, Level: $logLevel")

            goLogReceiver = object : LogReceiver {
                override fun receive(level: Long, tag: String, msg: String) {
                    StunLogger.receiveGoLog(level.toInt(), tag, msg)
                }
            }

            myssh.Myssh.setLogReceiver(goLogReceiver)
            val res = myssh.Myssh.initLogger(logPath, logLevel)

            if (res == 0L) {
                StunLogger.i("CarApp", "✅ Go logger initialized successfully.")
            } else {
                StunLogger.e("CarApp", "❌ Go logger initialization FAILED with code: $res")
            }
        } catch (e: Exception) {
            StunLogger.e("CarApp", "Error initializing Car logger", e)
        }
    }
}
