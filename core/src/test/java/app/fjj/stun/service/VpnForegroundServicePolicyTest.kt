package app.fjj.stun.service

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Guards Android 14+ foreground-service declarations across every distributable form factor. */
class VpnForegroundServicePolicyTest {
    private val modules = listOf("app", "tv", "car", "wear", "xr")

    private fun sourceFile(relative: String): String {
        var dir = File(System.getProperty("user.dir") ?: ".")
        repeat(7) {
            val candidate = File(dir, relative)
            if (candidate.isFile) return candidate.readText()
            dir = dir.parentFile ?: return@repeat
        }
        error("missing source file: $relative")
    }

    @Test
    fun everyFormFactorDeclaresVpnAsSystemExempted() {
        modules.forEach { module ->
            val manifest = sourceFile("$module/src/main/AndroidManifest.xml")
            assertTrue("$module must request FOREGROUND_SERVICE_SYSTEM_EXEMPTED",
                manifest.contains("android.permission.FOREGROUND_SERVICE_SYSTEM_EXEMPTED"))
            val nameIndex = manifest.indexOf("MyVpnService")
            assertTrue("$module must declare MyVpnService", nameIndex >= 0)
            val start = manifest.lastIndexOf("<service", nameIndex)
            val close = manifest.indexOf("</service>", nameIndex)
            assertTrue("$module MyVpnService service block must be complete", start >= 0 && close > nameIndex)
            val vpnService = manifest.substring(start, close + "</service>".length)
            assertTrue("$module MyVpnService must use systemExempted",
                vpnService.contains("android:foregroundServiceType=\"systemExempted\""))
            assertTrue("$module MyVpnService must remain protected by BIND_VPN_SERVICE",
                vpnService.contains("android.permission.BIND_VPN_SERVICE"))
            assertTrue("$module MyVpnService must retain the VpnService intent filter",
                vpnService.contains("android.net.VpnService"))
            assertFalse("$module VPN service must not claim specialUse",
                vpnService.contains("PROPERTY_SPECIAL_USE_FGS_SUBTYPE"))
        }
    }

    @Test
    fun everySpecialUseServiceHasAReviewableSubtype() {
        modules.forEach { module ->
            val manifest = sourceFile("$module/src/main/AndroidManifest.xml")
            val serviceBlocks = Regex("<service\\b[\\s\\S]*?</service>")
                .findAll(manifest).map { it.value }
            serviceBlocks.filter { it.contains("android:foregroundServiceType=\"specialUse\"") }
                .forEach { service ->
                    val subtype = Regex("android:value=\"([^\"]+)\"")
                        .find(service)?.groupValues?.get(1)
                    assertTrue("$module specialUse service needs a descriptive subtype",
                        subtype != null && subtype.length >= 80)
                    assertTrue("$module specialUse service needs the subtype property",
                        service.contains("android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE"))
                }
        }
    }

    @Test
    fun vpnServiceUsesSystemExemptedAtRuntimeOnAndroid14AndLater() {
        val source = sourceFile("core/src/main/java/app/fjj/stun/service/MyVpnService.kt")
        assertTrue(source.contains("ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED"))
        assertFalse(source.contains("ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE"))
        assertTrue(source.contains("VpnDisclosureManager.hasAccepted(this)"))
        assertTrue(
            "A user must always be able to stop an existing VPN before accepting an updated disclosure",
            source.contains("intent?.action != ACTION_STOP && !VpnDisclosureManager.hasAccepted(this)")
        )
    }

    @Test
    fun tvMinimumSdkRemainsCompatibleWithAndroidTvQualityBaseline() {
        val build = sourceFile("tv/build.gradle.kts")
        val minSdk = Regex("minSdk\\s*=\\s*(\\d+)").find(build)?.groupValues?.get(1)?.toIntOrNull()
        assertTrue("Android TV quality baseline requires minSdk <= 31; found $minSdk",
            minSdk != null && minSdk <= 31)
    }
}
