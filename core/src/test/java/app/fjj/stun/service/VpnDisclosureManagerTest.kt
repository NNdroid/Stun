package app.fjj.stun.service

import android.app.Activity
import android.content.Context
import android.content.DialogInterface
import app.fjj.stun.repo.SettingsManager
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.RuntimeEnvironment
import org.robolectric.Robolectric
import org.robolectric.shadows.ShadowAlertDialog
import org.robolectric.Shadows.shadowOf
import android.os.Looper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VpnDisclosureManagerTest {
    private val context: Context
        get() = RuntimeEnvironment.getApplication()

    @Before
    fun clearConsent() {
        context.getSharedPreferences("stun_vpn_disclosure", Context.MODE_PRIVATE)
            .edit().clear().commit()
        SettingsManager.saveServiceMode(context, SettingsManager.SERVICE_MODE_VPN)
    }

    @Test
    fun disclosureIsNotAcceptedByDefault() {
        assertFalse(VpnDisclosureManager.hasAccepted(context))
    }

    @Test
    fun explicitAcceptanceIsPersisted() {
        assertFalse(VpnDisclosureManager.hasAccepted(context))
        VpnDisclosureManager.accept(context)
        assertTrue(VpnDisclosureManager.hasAccepted(context))
    }

    @Test
    fun affirmativeDialogActionPersistsConsentAndContinues() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        var continued = false

        VpnDisclosureManager.showIfRequired(activity, onAccepted = { continued = true })
        val dialog = ShadowAlertDialog.getLatestAlertDialog()
        assertNotNull(dialog)
        assertTrue("VPN disclosure must disable implicit dismissal", source("core/src/main/java/app/fjj/stun/service/VpnDisclosureManager.kt").contains("setCancelable(false)"))
        assertFalse(VpnDisclosureManager.hasAccepted(context))
        assertFalse(continued)

        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()

        assertTrue(VpnDisclosureManager.hasAccepted(context))
        assertTrue(continued)
        activity.finish()
    }

    @Test
    fun decliningDialogDoesNotPersistConsentOrContinue() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        var continued = false

        VpnDisclosureManager.showIfRequired(activity, onAccepted = { continued = true })
        val dialog = ShadowAlertDialog.getLatestAlertDialog()
        assertNotNull(dialog)
        dialog!!.getButton(DialogInterface.BUTTON_NEGATIVE).performClick()

        assertFalse(VpnDisclosureManager.hasAccepted(context))
        assertFalse(continued)
        activity.finish()
    }

    @Test
    fun disclosureIsRequiredOnlyForVpnMode() {
        assertTrue(VpnDisclosureManager.requiresAcceptance(context))
        VpnDisclosureManager.accept(context)
        assertFalse(VpnDisclosureManager.requiresAcceptance(context))

        context.getSharedPreferences("stun_vpn_disclosure", Context.MODE_PRIVATE)
            .edit().clear().commit()
        SettingsManager.saveServiceMode(context, SettingsManager.SERVICE_MODE_TPROXY)
        assertFalse(VpnDisclosureManager.requiresAcceptance(context))
    }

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
    fun remoteVpnStartEndpointsRequireDisclosureBeforeDispatch() {
        val webServer = source("core/src/main/java/app/fjj/stun/remote/WebServer.kt")
        val route = webServer.substringAfter("post(\"/api/vpn/toggle\")")
            .substringBefore("get(\"/api/app-icon\")")
        val webGate = route.indexOf("VpnDisclosureManager.requiresAcceptance")
        assertTrue("WebUI must check disclosure before invoking remote VPN control", webGate >= 0)
        assertTrue(route.indexOf("onVpnControlRequested") > webGate)
        val systemConsentGate = route.indexOf("VpnService.prepare(appContext)")
        assertTrue("WebUI must not report remote VPN start before Android VPN permission", systemConsentGate > webGate)
        assertTrue(route.contains("MyTransparentProxyService::class.java"))
        assertTrue(route.indexOf("ContextCompat.startForegroundService") > systemConsentGate)

        val mcpServer = source("core/src/main/java/app/fjj/stun/remote/StunMcpServer.kt")
        val start = mcpServer.substringAfter("\"start_vpn\" ->")
            .substringBefore("\"stop_vpn\" ->")
        val restart = mcpServer.substringAfter("\"restart_vpn\" ->")
            .substringBefore("\"list_profiles\" ->")
        val select = mcpServer.substringAfter("\"select_profile\" ->")
            .substringBefore("\"test_node_latency\" ->")
        assertTrue("MCP start must gate disclosure", start.contains("VpnDisclosureManager.requiresAcceptance"))
        assertTrue("MCP start must check Android VPN permission", start.contains("vpnSystemConsentRequired(context)"))
        val restartGate = restart.indexOf("VpnDisclosureManager.requiresAcceptance")
        val restartPermissionGate = restart.indexOf("vpnSystemConsentRequired(context)")
        val restartStop = restart.indexOf("stopVpn(context)")
        assertTrue("MCP restart must gate disclosure and system permission before stopping the tunnel",
            restartGate >= 0 && restartPermissionGate > restartGate && restartStop > restartPermissionGate)
        val selectGate = select.indexOf("VpnDisclosureManager.requiresAcceptance")
        val selectPermissionGate = select.indexOf("vpnSystemConsentRequired(context)")
        val selectStop = select.indexOf("stopVpn(context)")
        assertTrue("MCP profile switching must gate disclosure and system permission before stopping the tunnel",
            selectGate >= 0 && selectPermissionGate > selectGate && selectStop > selectPermissionGate)
    }

    @Test
    fun olderDisclosureAcceptanceMustBeRenewedAfterDisclosureChanges() {
        context.getSharedPreferences("stun_vpn_disclosure", Context.MODE_PRIVATE)
            .edit().putInt("accepted_version", 1).commit()
        assertFalse(VpnDisclosureManager.hasAccepted(context))
    }

    @Test
    fun prominentDisclosureIsLocalizedForEverySupportedAppLocale() {
        val english = context.getString(app.fjj.stun.core.R.string.vpn_disclosure_message)
        val supportedLocales = listOf("de", "fr", "ja", "zh-CN", "zh-TW")

        supportedLocales.forEach { languageTag ->
            val configuration = android.content.res.Configuration(context.resources.configuration)
            configuration.setLocale(java.util.Locale.forLanguageTag(languageTag))
            val localizedContext = context.createConfigurationContext(configuration)
            val localized = localizedContext.getString(app.fjj.stun.core.R.string.vpn_disclosure_message)

            assertTrue("$languageTag disclosure must be substantial", localized.length > 150)
            assertNotEquals("$languageTag must not silently fall back to English", english, localized)
        }
    }
}
