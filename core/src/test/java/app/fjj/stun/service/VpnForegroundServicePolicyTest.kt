package app.fjj.stun.service

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
            val service = Regex("<service\\b[\\s\\S]*?android:name=\"[^\"]*MyVpnService\"[\\s\\S]*?</service>")
                .find(manifest)?.value
            assertNotNull("$module must declare MyVpnService", service)
            assertTrue("$module MyVpnService must use systemExempted",
                service!!.contains("android:foregroundServiceType=\"systemExempted\""))
            assertTrue("$module MyVpnService must remain protected by BIND_VPN_SERVICE",
                service.contains("android.permission.BIND_VPN_SERVICE"))
            assertTrue("$module MyVpnService must retain the VpnService intent filter",
                service.contains("android.net.VpnService"))
            assertFalse("$module VPN service must not claim specialUse",
                service.contains("PROPERTY_SPECIAL_USE_FGS_SUBTYPE"))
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
    }
}
