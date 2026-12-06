package app.fjj.stun.xr.horizon

import android.app.Application
import androidx.work.Configuration
import app.fjj.stun.repo.SettingsManager
import app.fjj.stun.repo.StunLogger
import app.fjj.stun.repo.StunRepository
import app.fjj.stun.util.AppBootstrap
import app.fjj.stun.util.KeystoreUtils
import app.fjj.stun.util.LocaleHelper
import myssh.LogReceiver

class HorizonApp : Application(), Configuration.Provider {
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setMinimumLoggingLevel(if (BuildConfig.DEBUG) android.util.Log.DEBUG else android.util.Log.INFO)
            .build()

    private var goLogReceiver: LogReceiver? = null

    override fun onCreate() {
        super.onCreate()

        runCatching { app.fjj.stun.util.StunHttpClient.initialize(this) }
        runCatching { app.fjj.stun.util.CrashHandler.init(this) }
        runCatching { LocaleHelper.applyLocale(this) }
        runCatching { initLogger() }
        Thread { runCatching { KeystoreUtils.init(this) } }.apply { isDaemon = true; start() }
        runCatching {
            StunRepository.setupLogBridge()
            StunRepository.registerEngineCallback(this)
            StunRepository.initCrashOutput(this)
        }
        AppBootstrap.start(this)
    }

    private fun initLogger() {
        try {
            StunLogger.init(this)
            val logPath = StunRepository.getTunnelLogFilePath(this)
            val logLevel = SettingsManager.getLogLevel(this)
            StunLogger.setLogLevel(logLevel)
            goLogReceiver = object : LogReceiver {
                override fun receive(level: Long, tag: String, msg: String) {
                    StunLogger.receiveGoLog(level.toInt(), tag, msg)
                }
            }
            myssh.Myssh.setLogReceiver(goLogReceiver)
            val result = myssh.Myssh.initLogger(logPath, logLevel)
            if (result == 0L) {
                StunLogger.i("HorizonApp", "Go logger initialized successfully.")
            } else {
                StunLogger.e("HorizonApp", "Go logger initialization failed: $result")
            }
        } catch (error: Exception) {
            StunLogger.e("HorizonApp", "Error initializing Horizon logger", error)
        }
    }
}
