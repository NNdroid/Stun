package app.fjj.stun.wear

import android.app.Application
import androidx.lifecycle.Observer
import androidx.work.Configuration
import app.fjj.stun.repo.StunRepository
import app.fjj.stun.util.AppBootstrap
import app.fjj.stun.util.AppRuntimeBootstrap
import app.fjj.stun.util.LocaleHelper
import app.fjj.stun.util.UpdateInstallStatusReceiver
import app.fjj.stun.util.UserUnlockAwareApplication
import app.fjj.stun.util.UserUnlockState
import myssh.LogReceiver
import java.util.concurrent.atomic.AtomicBoolean

class WearApp : Application(), Configuration.Provider, UserUnlockAwareApplication {
    private val workManagerInitialized = AtomicBoolean(false)
    private val startupInitialized = AtomicBoolean(false)

    override val workManagerConfiguration: Configuration
        get() = AppRuntimeBootstrap.workManagerConfiguration(BuildConfig.DEBUG)

    private var goLogReceiver: LogReceiver? = null

    private val vpnStateObserver = Observer<app.fjj.stun.repo.VpnState> {
        // Both glance surfaces must follow the service state while WearMainActivity is closed.
        StunWearTileService.requestTileUpdate(applicationContext)
        StunComplicationDataSourceService.requestUpdate(applicationContext)
    }

    override fun onCreate() {
        super.onCreate()
        if (!UserUnlockState.isUserUnlocked(this)) {
            android.util.Log.i("WearApp", "Direct Boot: deferring CE-backed initialization until user unlock")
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
            "WearApp",
        )
        runCatching { app.fjj.stun.util.StunHttpClient.initialize(this) }
        runCatching { app.fjj.stun.util.CrashHandler.init(this) }
        runCatching { LocaleHelper.applyLocale(this) }
        goLogReceiver = AppRuntimeBootstrap.initGoLoggerBridge(this, "WearApp")
        // Synchronous context registration + IO Keystore/PIN warm-up (avoids uninitialized context race).
        AppBootstrap.warmUpKeystore(this)
        runCatching {
            StunRepository.setupLogBridge()
            StunRepository.registerEngineCallback(this)
            StunRepository.initCrashOutput(this)
        }

        // Multi-MB geo asset copies must not run on the main thread (ANR on Wear hardware).
        AppBootstrap.start(this)
        AppRuntimeBootstrap.pushInitialGlobalConfig(this, "WearApp")

        // Complication refresh must not depend on WearMainActivity being visible.
        StunRepository.vpnState.observeForever(vpnStateObserver)
    }
}
