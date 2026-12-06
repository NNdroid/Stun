package app.fjj.stun.car

import android.app.Application
import android.net.VpnService
import androidx.work.Configuration
import app.fjj.stun.repo.ProfileManager
import app.fjj.stun.repo.SettingsManager
import app.fjj.stun.repo.StunLogger
import app.fjj.stun.repo.StunRepository
import app.fjj.stun.repo.VpnState
import app.fjj.stun.service.VpnControls
import app.fjj.stun.service.VpnDisclosureManager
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
            val tvStatusProvider: () -> app.fjj.stun.remote.TvStatusResponse =
                { app.fjj.stun.remote.TvStatusSource.build(this) }
            app.fjj.stun.remote.BluetoothSyncManager.tvStatusProvider = tvStatusProvider
            app.fjj.stun.remote.RemoteSyncManager.tvStatusProvider = tvStatusProvider

            // Keep both remote-control dispatchers at process scope. The Activity may be stopped
            // while Android Auto / a paired phone is controlling this AAOS endpoint.
            val remoteControlHandler: suspend (String, String?) -> Boolean = { action, profileId ->
                handleRemoteControl(action, profileId)
            }
            app.fjj.stun.remote.BluetoothSyncManager.onRemoteControlRequested = remoteControlHandler
            app.fjj.stun.remote.RemoteSyncManager.onRemoteControlRequested = remoteControlHandler

            // The Car build is also installed on phones to provide the Android Auto projection
            // client. Only an actual AAOS device is a remote-control host; otherwise the phone
            // would advertise itself and Android Auto could discover/control its own local VPN.
            val isAutomotiveDevice = packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_AUTOMOTIVE)
            if (isAutomotiveDevice) {
                app.fjj.stun.remote.RemoteControlHost.enableLanSync()
                app.fjj.stun.remote.RemoteControlHost.startAll(this)
            } else {
                StunLogger.i("CarApp", "Phone projection client: skipping local remote-control host listeners")
            }
        }
    }

    /**
     * Background-safe control path shared by RFCOMM and LAN. It never tries to display a
     * VpnService consent dialog: if consent has not been granted, report failure and let the
     * user open the target device's native Stun UI to authorize it.
     */
    private suspend fun handleRemoteControl(action: String, profileId: String?): Boolean =
        runCatching {
            when (action) {
                "start_vpn" -> {
                    val state = StunRepository.vpnState.value ?: VpnState.DISCONNECTED
                    if (state == VpnState.CONNECTED || state == VpnState.CONNECTING ||
                        state == VpnState.RECONNECTING
                    ) return@runCatching false
                    if (SettingsManager.getServiceMode(this) != SettingsManager.SERVICE_MODE_TPROXY &&
                        !VpnDisclosureManager.hasAccepted(this)
                    ) return@runCatching false
                    if (SettingsManager.getServiceMode(this) != SettingsManager.SERVICE_MODE_TPROXY &&
                        VpnService.prepare(this) != null
                    ) return@runCatching false
                    if (profileId != null) {
                        if (ProfileManager.getProfiles(this).none { it.id == profileId }) {
                            return@runCatching false
                        }
                        SettingsManager.setSelectedProfileId(this, profileId)
                    }
                    startVpnWithoutActivity()
                }
                "stop_vpn" -> {
                    VpnControls.stop(this)
                    true
                }
                "restart_vpn" -> {
                    if (SettingsManager.getServiceMode(this) != SettingsManager.SERVICE_MODE_TPROXY &&
                        !VpnDisclosureManager.hasAccepted(this)
                    ) return@runCatching false
                    if (SettingsManager.getServiceMode(this) != SettingsManager.SERVICE_MODE_TPROXY &&
                        VpnService.prepare(this) != null
                    ) return@runCatching false
                    VpnControls.stop(this)
                    // Let the asynchronous ACTION_STOP reach the service before observing state;
                    // DISCONNECTED may still be the old value while the stop intent is queued.
                    delay(600L)
                    var waitedMs = 0L
                    while (true) {
                        val state = StunRepository.vpnState.value ?: VpnState.DISCONNECTED
                        if (state == VpnState.DISCONNECTED || state == VpnState.ERROR) break
                        if (waitedMs >= 5_000L) return@runCatching false
                        delay(100L)
                        waitedMs += 100L
                    }
                    if (profileId != null) {
                        if (ProfileManager.getProfiles(this).none { it.id == profileId }) {
                            return@runCatching false
                        }
                        SettingsManager.setSelectedProfileId(this, profileId)
                    }
                    startVpnWithoutActivity()
                }
                "select_profile" -> {
                    val state = StunRepository.vpnState.value ?: VpnState.DISCONNECTED
                    if (state != VpnState.DISCONNECTED && state != VpnState.ERROR) {
                        return@runCatching false
                    }
                    if (profileId.isNullOrBlank() ||
                        ProfileManager.getProfiles(this).none { it.id == profileId }
                    ) return@runCatching false
                    SettingsManager.setSelectedProfileId(this, profileId)
                    true
                }
                else -> false
            }
        }.onFailure { error ->
            StunLogger.e("CarApp", "Remote control '$action' failed", error)
        }.getOrDefault(false)

    private fun startVpnWithoutActivity(): Boolean {
        // This path runs from the Application process without an Activity. It cannot display
        // the required prominent disclosure, so never report a successful start before consent.
        if (SettingsManager.getServiceMode(this) != SettingsManager.SERVICE_MODE_TPROXY &&
            (!VpnDisclosureManager.hasAccepted(this) || VpnService.prepare(this) != null)
        ) return false
        var consentRequired = false
        VpnControls.start(this) { consentRequired = true }
        return !consentRequired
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
