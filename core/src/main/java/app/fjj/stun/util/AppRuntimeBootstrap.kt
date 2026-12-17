package app.fjj.stun.util

import android.content.Context
import androidx.work.Configuration
import androidx.work.WorkManager
import app.fjj.stun.repo.ProfileManager
import app.fjj.stun.repo.SettingsManager
import app.fjj.stun.repo.StunLogger
import app.fjj.stun.repo.StunRepository
import app.fjj.stun.service.VpnConfigBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import myssh.LogReceiver
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Shared startup helpers reused across Phone, TV, Wear, Car, XR, and Horizon Application classes.
 * Keeping Direct Boot checks, WorkManager initialization, Go log bridging, and initial
 * GlobalConfig syncing in one place avoids target-specific drift when bootstrapping CE state.
 */
object AppRuntimeBootstrap {

    fun workManagerConfiguration(isDebug: Boolean): Configuration =
        Configuration.Builder()
            .setMinimumLoggingLevel(if (isDebug) android.util.Log.DEBUG else android.util.Log.INFO)
            .build()

    fun initializeWorkManagerIfUnlocked(
        context: Context,
        initialized: AtomicBoolean,
        configuration: Configuration,
        tag: String,
    ) {
        if (!UserUnlockState.isUserUnlocked(context)) return
        if (!initialized.compareAndSet(false, true)) return
        try {
            WorkManager.initialize(context, configuration)
        } catch (error: Exception) {
            initialized.set(false)
            android.util.Log.e(tag, "WorkManager initialization failed", error)
        }
    }

    fun initGoLoggerBridge(context: Context, tag: String): LogReceiver? {
        return try {
            StunLogger.init(context)
            val logPath = StunRepository.getTunnelLogFilePath(context)
            val logLevel = SettingsManager.getLogLevel(context)
            StunLogger.setLogLevel(logLevel)

            StunLogger.i(tag, "Initializing Go bridge... Path: $logPath, Level: $logLevel")

            val receiver = object : LogReceiver {
                override fun receive(level: Long, logTag: String, msg: String) {
                    StunLogger.receiveGoLog(level.toInt(), logTag, msg)
                }
            }

            myssh.Myssh.setLogReceiver(receiver)
            val res = myssh.Myssh.initLogger(logPath, logLevel)
            if (res == 0L) {
                StunLogger.i(tag, "✅ Go logger initialized successfully.")
            } else {
                StunLogger.e(tag, "❌ Go logger initialization FAILED with code: $res")
            }
            receiver
        } catch (t: Throwable) {
            StunLogger.e(tag, "Error initializing Go logger", t)
            null
        }
    }

    fun pushInitialGlobalConfig(context: Context, tag: String) {
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                AppBootstrap.awaitAssets(appContext)
                val profile = ProfileManager.getSelectedProfile(appContext)
                StunRepository.proxy.loadGlobalConfig(
                    VpnConfigBuilder.buildGlobalConfig(appContext, profile)
                )
            } catch (t: Throwable) {
                StunLogger.e(tag, "Failed to push initial global config", t)
            }
        }
    }
}
