package app.fjj.stun.car

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class CarRemoteVpnConsentTest {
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
    fun remoteStartChecksDisclosureAndAndroidVpnPermissionBeforeSelectingNode() {
        val app = source("car/src/main/java/app/fjj/stun/car/CarApp.kt")
        val start = app.substringAfter("\"start_vpn\" ->").substringBefore("\"stop_vpn\" ->")
        val disclosureGate = start.indexOf("VpnDisclosureManager.hasAccepted(this)")
        val systemPermissionGate = start.indexOf("VpnService.prepare(this)")
        val profileMutation = start.indexOf("SettingsManager.setSelectedProfileId(this, profileId)")
        assertTrue("remote start must require the VPN data disclosure", disclosureGate >= 0)
        assertTrue("remote start must require Android VPN permission after disclosure", systemPermissionGate > disclosureGate)
        assertTrue("remote start must not persist a node before both consent gates", profileMutation > systemPermissionGate)
    }

    @Test
    fun applicationFallbackFailsClosedWithoutActivityOrVpnConsent() {
        val app = source("car/src/main/java/app/fjj/stun/car/CarApp.kt")
        val fallback = app.substringAfter("private fun startVpnWithoutActivity()")
            .substringBefore("private fun ")
        assertTrue(fallback.contains("VpnDisclosureManager.hasAccepted(this)"))
        assertTrue(fallback.contains("VpnService.prepare(this)"))
        assertTrue(fallback.contains("return false"))
    }
}
