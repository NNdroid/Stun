package app.fjj.stun.ui

import android.content.Context
import android.content.DialogInterface
import android.content.res.Configuration
import java.io.File
import java.util.Locale
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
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
import org.robolectric.shadows.ShadowDialog
import org.robolectric.Shadows.shadowOf
import android.os.Looper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppInventoryDisclosureManagerTest {
    private val context: Context
        get() = RuntimeEnvironment.getApplication()

    private fun source(path: String): String {
        var directory = File(System.getProperty("user.dir") ?: ".")
        repeat(8) {
            val candidate = File(directory, path)
            if (candidate.isFile) return candidate.readText()
            directory = directory.parentFile ?: return@repeat
        }
        error("Missing repository source: $path")
    }

    @Before
    fun clearConsent() {
        context.getSharedPreferences("stun_app_inventory_disclosure", Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun disclosureIsNotAcceptedByDefault() {
        assertFalse(AppInventoryDisclosureManager.hasAccepted(context))
    }

    @Test
    fun affirmativeDialogActionPersistsConsentAndContinues() {
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        var continued = false

        assertFalse(AppInventoryDisclosureManager.hasAccepted(context))
        AppInventoryDisclosureManager.showIfRequired(activity, onAccepted = { continued = true })

        val dialog = ShadowDialog.getLatestDialog() as? AlertDialog
        assertNotNull(dialog)
        assertTrue("App-inventory disclosure must disable implicit dismissal", source("app/src/main/java/app/fjj/stun/ui/AppInventoryDisclosureManager.kt").contains("setCancelable(false)"))
        assertFalse(AppInventoryDisclosureManager.hasAccepted(context))
        assertFalse(continued)

        dialog!!.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()

        assertTrue(AppInventoryDisclosureManager.hasAccepted(context))
        assertTrue(continued)
        activity.finish()
    }

    @Test
    fun decliningDialogDoesNotPersistConsentOrContinue() {
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        var continued = false

        AppInventoryDisclosureManager.showIfRequired(activity, onAccepted = { continued = true })
        val dialog = ShadowDialog.getLatestDialog() as? AlertDialog
        assertNotNull(dialog)
        dialog!!.getButton(DialogInterface.BUTTON_NEGATIVE).performClick()

        assertFalse(AppInventoryDisclosureManager.hasAccepted(context))
        assertFalse(continued)
        activity.finish()
    }

    @Test
    fun disclosureExplainsWebUiAppIconExposure() {
        val message = context.getString(app.fjj.stun.core.R.string.app_inventory_disclosure_message)
        assertTrue(message.contains("WebUI clients may additionally receive app version details and request app icons"))
    }

    @Test
    fun phoneDoesNotRequestUnusedBatteryOptimizationExemption() {
        var directory = File(System.getProperty("user.dir") ?: ".")
        val manifest = generateSequence(directory) { it.parentFile }
            .map { File(it, "app/src/main/AndroidManifest.xml") }
            .firstOrNull { it.isFile }
            ?.readText()
            ?: error("Phone AndroidManifest.xml not found")
        assertFalse(
            "The app has no ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS flow; do not declare this restricted permission",
            manifest.contains("android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS")
        )
    }

    @Test
    fun disclosureIsLocalizedForEverySupportedAppLocale() {
        val english = context.getString(app.fjj.stun.core.R.string.app_inventory_disclosure_message)
        listOf("de", "fr", "ja", "zh-CN", "zh-TW").forEach { tag ->
            val config = Configuration(context.resources.configuration)
            config.setLocale(Locale.forLanguageTag(tag))
            val localized = context.createConfigurationContext(config)
                .getString(app.fjj.stun.core.R.string.app_inventory_disclosure_message)
            assertTrue("$tag disclosure must be substantial", localized.length > 150)
            assertNotEquals("$tag disclosure must not fall back to English", english, localized)
        }
    }
}
