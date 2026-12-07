package app.fjj.stun.tv

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class TvRemoteControlDisclosureTest {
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
    fun remoteStartAndRestartRejectUntilLocalDisclosureIsAccepted() {
        val main = source("tv/src/main/java/app/fjj/stun/tv/MainActivity.kt")
        val handler = main.substringAfter("private suspend fun handleRemoteAction")
            .substringBefore("private fun ensureVpnDisclosureForRemoteControl")
        val start = handler.substringAfter("\"start_vpn\" ->").substringBefore("\"stop_vpn\" ->")
        val restart = handler.substringAfter("\"restart_vpn\" ->").substringBefore("\"select_profile\" ->")
        assertTrue("remote start must check disclosure before selecting a node",
            start.indexOf("ensureVpnDisclosureForRemoteControl") >= 0 &&
                start.indexOf("ensureVpnDisclosureForRemoteControl") < start.indexOf("selectProfileById(profileId)"))
        assertTrue("remote restart must check disclosure before stopping the tunnel",
            restart.indexOf("ensureVpnDisclosureForRemoteControl") >= 0 &&
                restart.indexOf("ensureVpnDisclosureForRemoteControl") < restart.indexOf("stopVpn()"))
    }

    @Test
    fun activeRemoteProfileSwitchRejectsBeforeMutatingSelection() {
        val main = source("tv/src/main/java/app/fjj/stun/tv/MainActivity.kt")
        val handler = main.substringAfter("private suspend fun handleRemoteAction")
            .substringBefore("private fun ensureVpnDisclosureForRemoteControl")
        val select = handler.substringAfter("\"select_profile\" ->")
        assertTrue("active profile switch must gate before selection",
            select.indexOf("ensureVpnDisclosureForRemoteControl") >= 0 &&
                select.indexOf("ensureVpnDisclosureForRemoteControl") < select.indexOf("selectProfileById(profileId)"))
    }

    @Test
    fun remoteDisclosurePromptIsLocalAndRequiresRetryAfterAcceptance() {
        val main = source("tv/src/main/java/app/fjj/stun/tv/MainActivity.kt")
        val helper = main.substringAfter("private fun ensureVpnDisclosureForRemoteControl()")
            .substringBefore("private suspend fun confirmProfilePush")
        assertTrue(helper.contains("VpnDisclosureManager.hasAccepted(this)"))
        assertTrue(helper.contains("VpnDisclosureManager.showIfRequired"))
        assertTrue(helper.contains("remoteVpnDisclosurePromptVisible"))
        assertTrue(helper.contains("return false"))
    }
}
