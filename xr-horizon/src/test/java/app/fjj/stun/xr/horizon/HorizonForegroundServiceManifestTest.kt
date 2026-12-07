package app.fjj.stun.xr.horizon

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HorizonForegroundServiceManifestTest {
    private fun source(path: String): String {
        var directory = File(System.getProperty("user.dir") ?: ".")
        repeat(8) {
            val candidate = File(directory, path)
            if (candidate.isFile) return candidate.readText()
            directory = directory.parentFile ?: return@repeat
        }
        error("Missing repository source: $path")
    }

    @Test
    fun vpnManifestAndRuntimeUseSystemExemptedForegroundServiceType() {
        val manifest = source("xr-horizon/src/main/AndroidManifest.xml")
        assertTrue(
            "Horizon must declare the system-exempted FGS permission",
            manifest.contains("android.permission.FOREGROUND_SERVICE_SYSTEM_EXEMPTED")
        )
        val vpnService = manifest.substringAfter(
            "android:name=\"app.fjj.stun.service.MyVpnService\""
        ).substringBefore("</service>")
        assertTrue(vpnService.contains("android:foregroundServiceType=\"systemExempted\""))
        assertFalse(vpnService.contains("PROPERTY_SPECIAL_USE_FGS_SUBTYPE"))

        val runtime = source("core/src/main/java/app/fjj/stun/service/MyVpnService.kt")
        assertTrue(runtime.contains("ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED"))
    }

    @Test
    fun bothHorizonEntryPointsGateDisclosureOnlyWhenVpnModeRequiresIt() {
        val activities = listOf(
            "xr-horizon/src/main/java/app/fjj/stun/xr/horizon/HorizonPancakeActivity.kt",
            "xr-horizon/src/main/java/app/fjj/stun/xr/horizon/HorizonImmersiveActivity.kt"
        )
        activities.forEach { path ->
            val activitySource = source(path)
            val startVpn = activitySource.substringAfter("override fun startVpn()")
                .substringBefore("override fun stopVpn()")
            assertTrue("$path must check whether VPN disclosure is required for the selected service mode", startVpn.contains("VpnDisclosureManager.requiresAcceptance"))
            assertTrue("$path must show the disclosure", startVpn.contains("VpnDisclosureManager.showIfRequired"))
            assertTrue("$path must only start VPN after acceptance", startVpn.indexOf("showIfRequired") < startVpn.indexOf("VpnControls.start"))
        }
    }

    @Test
    fun tproxyRemainsSpecialUseWithAnExplicitSubtype() {
        val manifest = source("xr-horizon/src/main/AndroidManifest.xml")
        val tproxyService = manifest.substringAfter(
            "android:name=\"app.fjj.stun.service.MyTransparentProxyService\""
        ).substringBefore("</service>")
        assertTrue(tproxyService.contains("android:foregroundServiceType=\"specialUse\""))
        assertTrue(tproxyService.contains("PROPERTY_SPECIAL_USE_FGS_SUBTYPE"))
        assertTrue(tproxyService.contains("User-enabled transparent-proxy mode on Horizon OS"))
        assertTrue(tproxyService.contains("configured packet-redirection tunnel"))
    }
}
