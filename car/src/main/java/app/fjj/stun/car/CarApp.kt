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
import app.fjj.stun.util.AppRuntimeBootstrap
import app.fjj.stun.util.LocaleHelper
import app.fjj.stun.util.UpdateInstallStatusReceiver
import app.fjj.stun.util.UserUnlockAwareApplication
import app.fjj.stun.util.UserUnlockState
import myssh.LogReceiver
import java.util.concurrent.atomic.AtomicBoolean

class CarApp : Application(), Configuration.Provider, UserUnlockAwareApplication {
    private val workManagerInitialized = AtomicBoolean(false)
    private val startupInitialized = AtomicBoolean(false)

    override val workManagerConfiguration: Configuration
        get() = AppRuntimeBootstrap.workManagerConfiguration(BuildConfig.DEBUG)

    private var goLogReceiver: LogReceiver? = null

    override fun onCreate() {
        super.onCreate()
        if (!UserUnlockState.isUserUnlocked(this)) {
            android.util.Log.i("CarApp", "Direct Boot: deferring CE-backed initialization until user unlock")
            return
        }
        initializeUnlockedRuntime()
    }

    override fun onUserUnlocked() {
        if (!UserUnlockState.isUserUnlocked(this)) return
        initializeUnlockedRuntime()
    }

    private fun initializeUnlockedRuntime() {
        if (!startupInitialized.compareAndSet(false, true)) return

        runCatching { UpdateInstallStatusReceiver.reconcileWithSystem(this) }
        AppRuntimeBootstrap.initializeWorkManagerIfUnlocked(
            this,
            workManagerInitialized,
            workManagerConfiguration,
            "CarApp",
        )
        runCatching { app.fjj.stun.util.StunHttpClient.initialize(this) }

        // Guard every step like the phone app (StunApp) does: native lib load throws
        // UnsatisfiedLinkError (an Error, not an Exception).
        runCatching { app.fjj.stun.util.CrashHandler.init(this) }
        runCatching { LocaleHelper.applyLocale(this) }
        goLogReceiver = AppRuntimeBootstrap.initGoLoggerBridge(this, "CarApp")
        AppBootstrap.warmUpKeystore(this)
        runCatching {
            StunRepository.setupLogBridge()
            StunRepository.registerEngineCallback(this)
            StunRepository.initCrashOutput(this)
        }

        // Multi-MB geo asset copies must not run on the main thread (ANR on slow Car hardware).
        AppBootstrap.start(this)
        AppRuntimeBootstrap.pushInitialGlobalConfig(this, "CarApp")

        // 远程控制监听面（蓝牙 / 局域网同步）统一入口：进程被回收后随 Application 重建回来。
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

}
