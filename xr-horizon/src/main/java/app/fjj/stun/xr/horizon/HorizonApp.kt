package app.fjj.stun.xr.horizon

import android.app.Application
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

class HorizonApp : Application(), Configuration.Provider, UserUnlockAwareApplication {
    private val workManagerInitialized = AtomicBoolean(false)
    private val startupInitialized = AtomicBoolean(false)

    override val workManagerConfiguration: Configuration
        get() = AppRuntimeBootstrap.workManagerConfiguration(BuildConfig.DEBUG)

    private var goLogReceiver: LogReceiver? = null

    override fun onCreate() {
        super.onCreate()
        if (!UserUnlockState.isUserUnlocked(this)) {
            android.util.Log.i("HorizonApp", "Direct Boot: deferring CE-backed initialization until user unlock")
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
            "HorizonApp",
        )
        runCatching { app.fjj.stun.util.StunHttpClient.initialize(this) }
        runCatching { app.fjj.stun.util.CrashHandler.init(this) }
        runCatching { LocaleHelper.applyLocale(this) }
        goLogReceiver = AppRuntimeBootstrap.initGoLoggerBridge(this, "HorizonApp")
        AppBootstrap.warmUpKeystore(this)
        runCatching {
            StunRepository.setupLogBridge()
            StunRepository.registerEngineCallback(this)
            StunRepository.initCrashOutput(this)
        }
        AppBootstrap.start(this)
        AppRuntimeBootstrap.pushInitialGlobalConfig(this, "HorizonApp")
    }
}
