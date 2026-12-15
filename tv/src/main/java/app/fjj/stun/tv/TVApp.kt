package app.fjj.stun.tv

import android.app.Application
import androidx.work.Configuration
import androidx.work.WorkManager
import android.os.Process
import app.fjj.stun.remote.BluetoothSyncManager
import app.fjj.stun.remote.RemoteControlHost
import app.fjj.stun.remote.RemoteSyncManager
import app.fjj.stun.remote.TvStatusSource
import app.fjj.stun.repo.SettingsManager
import app.fjj.stun.repo.StunLogger
import app.fjj.stun.repo.StunRepository
import app.fjj.stun.util.AppBootstrap
import app.fjj.stun.util.CrashHandler
import app.fjj.stun.util.KeystoreUtils
import app.fjj.stun.util.LocaleHelper
import com.google.android.material.color.DynamicColors
import myssh.LogReceiver
import app.fjj.stun.util.UpdateInstallStatusReceiver
import app.fjj.stun.util.UserUnlockAwareApplication
import app.fjj.stun.util.UserUnlockState
import java.util.concurrent.atomic.AtomicBoolean

class TVApp : Application(), Configuration.Provider, UserUnlockAwareApplication {
    private val workManagerInitialized = AtomicBoolean(false)

    private fun initializeWorkManagerIfUnlocked() {
        if (!UserUnlockState.isUserUnlocked(this)) return
        if (!workManagerInitialized.compareAndSet(false, true)) return
        try {
            // WorkManagerInitializer is removed from the merged manifest; initialize explicitly.
            WorkManager.initialize(this, workManagerConfiguration)
        } catch (error: Exception) {
            workManagerInitialized.set(false)
            // WorkManager is initialized before initLogger() during Application.onCreate().
            // Use logcat directly here so an early initialization failure is not sent to an
            // uninitialized StunLogger (which could hide the original startup failure).
            android.util.Log.e("TVApp", "WorkManager initialization failed", error)
        }
    }

    override fun onUserUnlocked() {
        if (!UserUnlockState.isUserUnlocked(this)) return
        UpdateInstallStatusReceiver.reconcileWithSystem(this)
        initializeWorkManagerIfUnlocked()
    }
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setMinimumLoggingLevel(if (BuildConfig.DEBUG) android.util.Log.DEBUG else android.util.Log.INFO)
            .build()

    private var goLogReceiver: LogReceiver? = null

    override fun onCreate() {
        super.onCreate()
        initializeWorkManagerIfUnlocked()
        if (UserUnlockState.isUserUnlocked(this)) {
            UpdateInstallStatusReceiver.reconcileWithSystem(this)
        }

        runCatching { app.fjj.stun.util.StunHttpClient.initialize(this) }

        LocaleHelper.applyLocale(this)

        initLogger()

        CrashHandler.init(this)

        KeystoreUtils.init(this)

        // Setup bridge to UI LiveData
        StunRepository.setupLogBridge()
        StunRepository.registerEngineCallback(this)
        StunRepository.initCrashOutput(this)

        // Deploy assets (geoip.dat, geosite.dat, etc.)
        // 从前这里是 TV 独有的**主线程同步**实现：铺 12.9MB + 因为判定口径的 bug 每次冷启动都重铺，
        // 是 5 个变体里唯一真会卡住启动的一个。现统一交给 AppBootstrap（IO + 内含就绪门，
        // 服务侧会 awaitAssets），实现只此一处。
        AppBootstrap.start(this)

        // Declare the TV remote-control role at process level, but do not start listeners here.
        // UserUnlockedReceiver also wakes Application during boot recovery; starting listeners from
        // onCreate would bypass the opt-in boot-start setting. MainActivity starts them for an
        // interactive launch, while BootAutoStartReceiver does so only when the user opted in.
        RemoteControlHost.enableLanSync()
        SettingsManager.syncWebConsoleBootAutoStartReceiver(this)
        SettingsManager.syncProxyBootAutoStartReceiver(this)

        // The remote status provider must remain process-scoped so Service/Worker recovery does not
        // depend on an Activity instance. Previously it captured MainActivity and was cleared on destroy.
        // 界面一销毁就被 `clearRemoteCallbacks()` 置 null。于是手机能连上、也能拿到 status:"ok"，
        // 内容却是兜底的 profileCount=0 / profiles 缺省 —— 表现成「只有打开了 App 才看得到节点」，
        // 附带把整个已销毁的 Activity 连同 ViewBinding 钉在进程级静态字段上（真泄漏）。
        val tvStatusProvider: () -> app.fjj.stun.remote.TvStatusResponse = { TvStatusSource.build(this) }
        RemoteSyncManager.tvStatusProvider = tvStatusProvider
        BluetoothSyncManager.tvStatusProvider = tvStatusProvider

        // GeoData auto-update check 由 AppBootstrap 在部署完成后负责（它的前提是文件已就位）。
    }

    private fun initLogger() {
        try {
            StunLogger.init(this)
            val logPath = StunRepository.getTunnelLogFilePath(this)
            val logLevel = SettingsManager.getLogLevel(this)
            StunLogger.setLogLevel(logLevel)

            StunLogger.i("TVApp", "Initializing Go bridge... Path: $logPath, Level: $logLevel")

            // Explicitly implement LogReceiver to be safe and ensure strong reference
            goLogReceiver = object : LogReceiver {
                override fun receive(level: Long, tag: String, msg: String) {
                    StunLogger.receiveGoLog(level.toInt(), tag, msg)
                }
            }

            myssh.Myssh.setLogReceiver(goLogReceiver)
            val res = myssh.Myssh.initLogger(logPath, logLevel)

            if (res == 0L) {
                StunLogger.i("TVApp", "✅ Go logger initialized successfully.")
            } else {
                StunLogger.e("TVApp", "❌ Go logger initialization FAILED with code: $res")
            }

            StunLogger.i("TVApp", "Log system bridge established (PID: ${Process.myPid()})")
        } catch (e: Exception) {
            StunLogger.e("TVApp", "Fatal error during logger init", e)
        }
    }
}
