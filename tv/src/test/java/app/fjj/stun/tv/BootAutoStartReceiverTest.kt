package app.fjj.stun.tv

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BootAutoStartReceiverTest {
    private fun source(path: String): String {
        var dir = File(System.getProperty("user.dir") ?: ".")
        repeat(6) {
            val candidate = File(dir, path)
            if (candidate.isFile) return candidate.readText()
            dir = dir.parentFile ?: return@repeat
        }
        error("Missing source file: $path")
    }

    @Test
    fun manifestRegistersBootReceiverAfterUserUnlock() {
        val manifest = source("tv/src/main/AndroidManifest.xml")
        assertTrue(manifest.contains("android.permission.RECEIVE_BOOT_COMPLETED"))
        assertTrue(manifest.contains("android:name=\".BootAutoStartReceiver\""))
        assertTrue(manifest.contains("android.intent.action.BOOT_COMPLETED"))
        assertTrue("receiver must be opt-in and disabled in the manifest", manifest.contains("android:enabled=\"false\""))
        assertFalse(manifest.contains("android:directBootAware=\"true\""))
        val settings = source("core/src/main/java/app/fjj/stun/repo/SettingsManager.kt")
        assertTrue(settings.contains("PackageManager.MATCH_DISABLED_COMPONENTS"))
        assertTrue(settings.contains("COMPONENT_ENABLED_STATE_ENABLED"))
        assertTrue(settings.contains("COMPONENT_ENABLED_STATE_DISABLED"))
    }

    @Test
    fun receiverRestoresServicesWithoutLaunchingAnActivity() {
        val receiver = source("tv/src/main/java/app/fjj/stun/tv/BootAutoStartReceiver.kt")
        assertTrue(receiver.contains("SettingsManager.isWebConsoleBootAutoStartEnabled"))
        assertTrue(receiver.contains("RemoteControlHost.startAll(app)"))
        assertTrue(receiver.contains("RemoteControlHost.restoreAll(app)"))
        val app = source("tv/src/main/java/app/fjj/stun/tv/TVApp.kt")
        assertFalse("Application startup must not start listeners when USER_UNLOCKED wakes the process", app.contains("RemoteControlHost.startAll(this)"))
        val activity = source("tv/src/main/java/app/fjj/stun/tv/MainActivity.kt")
        assertTrue("manually opening the TV app must still start remote listeners", activity.contains("RemoteControlHost.startAll(this)"))
        assertFalse(receiver.contains("startActivity("))
        assertFalse(receiver.contains("CATEGORY_LEANBACK_LAUNCHER"))
    }

    @Test
    fun vpnBootAutoConnectIsIndependentAndNeverRequestsConsentFromBackground() {
        val manifest = source("tv/src/main/AndroidManifest.xml")
        assertTrue(manifest.contains("android:name=\".VpnBootAutoConnectReceiver\""))
        assertTrue(manifest.contains("android:enabled=\"false\""))
        val receiver = source("tv/src/main/java/app/fjj/stun/tv/VpnBootAutoConnectReceiver.kt")
        assertTrue(receiver.contains("SettingsManager.isVpnBootAutoConnectEnabled(app)"))
        assertTrue(receiver.contains("SettingsManager.SERVICE_MODE_VPN"))
        assertTrue(receiver.contains("VpnService.prepare(app) != null"))
        assertTrue(receiver.contains("SettingsManager.getSelectedProfileId(app).isNullOrBlank()"))
        assertTrue(receiver.contains("ContextCompat.startForegroundService"))
        assertTrue(receiver.contains("MyVpnService.ACTION_START"))
        assertFalse("Boot receiver must never launch the app UI", receiver.contains("startActivity("))
        val settings = source("core/src/main/java/app/fjj/stun/repo/SettingsManager.kt")
        assertTrue(settings.contains("KEY_VPN_BOOT_AUTO_CONNECT"))
        assertTrue(settings.contains("devicePrefs(context).getBoolean(KEY_VPN_BOOT_AUTO_CONNECT, false)"))
        assertTrue(settings.contains("syncVpnBootAutoConnectReceiver"))
        val activity = source("tv/src/main/java/app/fjj/stun/tv/MainActivity.kt")
        assertTrue(activity.contains("setupVpnBootAutoConnectControl()"))
        assertTrue(activity.contains("binding.btnVpnBootAutoConnect"))
        val tvApp = source("tv/src/main/java/app/fjj/stun/tv/TVApp.kt")
        assertTrue(tvApp.contains("SettingsManager.syncVpnBootAutoConnectReceiver(this)"))
    }

    @Test
    fun nativeBootAutoStartStringsExistInEveryAppLocale() {
        val required = listOf(
            "tv_boot_autostart_on", "tv_boot_autostart_off", "tv_boot_autostart_hint",
            "tv_boot_autostart_enabled", "tv_boot_autostart_disabled", "tv_boot_autostart_failed",
            "tv_vpn_boot_autoconnect_on", "tv_vpn_boot_autoconnect_off", "tv_vpn_boot_autoconnect_hint",
            "tv_vpn_boot_autoconnect_enabled", "tv_vpn_boot_autoconnect_disabled", "tv_vpn_boot_autoconnect_failed"
        )
        val locales = listOf("values", "values-zh-rCN", "values-zh-rTW", "values-de", "values-fr", "values-ja")
        locales.forEach { locale ->
            val xml = source("core/src/main/res/$locale/strings.xml")
            required.forEach { key -> assertTrue("$locale is missing $key", xml.contains("name=\"$key\"")) }
        }
    }
}
