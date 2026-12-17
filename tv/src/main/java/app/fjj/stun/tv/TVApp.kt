package app.fjj.stun.tv

import android.app.Application
import androidx.work.Configuration
import app.fjj.stun.remote.BluetoothSyncManager
import app.fjj.stun.remote.RemoteControlHost
import app.fjj.stun.remote.RemoteSyncManager
import app.fjj.stun.remote.TvStatusSource
import app.fjj.stun.repo.SettingsManager
import app.fjj.stun.repo.StunRepository
import app.fjj.stun.util.AppBootstrap
import app.fjj.stun.util.AppRuntimeBootstrap
import app.fjj.stun.util.CrashHandler
import app.fjj.stun.util.LocaleHelper
import app.fjj.stun.util.UpdateInstallStatusReceiver
import app.fjj.stun.util.UserUnlockAwareApplication
import app.fjj.stun.util.UserUnlockState
import myssh.LogReceiver
import java.util.concurrent.atomic.AtomicBoolean

class TVApp : Application(), Configuration.Provider, UserUnlockAwareApplication {
    private val workManagerInitialized = AtomicBoolean(false)
    private val startupInitialized = AtomicBoolean(false)

    override val workManagerConfiguration: Configuration
        get() = AppRuntimeBootstrap.workManagerConfiguration(BuildConfig.DEBUG)

    private var goLogReceiver: LogReceiver? = null

    override fun onCreate() {
        super.onCreate()
        if (!UserUnlockState.isUserUnlocked(this)) {
            android.util.Log.i("TVApp", "Direct Boot: deferring CE-backed initialization until user unlock")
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
            "TVApp",
        )
        runCatching { app.fjj.stun.util.StunHttpClient.initialize(this) }
        runCatching { LocaleHelper.applyLocale(this) }
        goLogReceiver = AppRuntimeBootstrap.initGoLoggerBridge(this, "TVApp")
        runCatching { CrashHandler.init(this) }
        AppBootstrap.warmUpKeystore(this)
        runCatching {
            StunRepository.setupLogBridge()
            StunRepository.registerEngineCallback(this)
            StunRepository.initCrashOutput(this)
        }

        AppBootstrap.start(this)
        AppRuntimeBootstrap.pushInitialGlobalConfig(this, "TVApp")

        // Declare the TV remote-control role at process level, but do not start listeners here.
        RemoteControlHost.enableLanSync()
        SettingsManager.syncWebConsoleBootAutoStartReceiver(this)
        SettingsManager.syncProxyBootAutoStartReceiver(this)

        val tvStatusProvider: () -> app.fjj.stun.remote.TvStatusResponse = { TvStatusSource.build(this) }
        RemoteSyncManager.tvStatusProvider = tvStatusProvider
        BluetoothSyncManager.tvStatusProvider = tvStatusProvider
    }
}
