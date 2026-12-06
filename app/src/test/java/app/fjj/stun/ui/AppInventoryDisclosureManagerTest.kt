package app.fjj.stun.ui

import android.content.Context
import android.content.res.Configuration
import java.io.File
import java.util.Locale
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppInventoryDisclosureManagerTest {
    private val context: Context
        get() = RuntimeEnvironment.getApplication()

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
    fun affirmativeAcceptanceIsPersisted() {
        assertFalse(AppInventoryDisclosureManager.hasAccepted(context))
        AppInventoryDisclosureManager.accept(context)
        assertTrue(AppInventoryDisclosureManager.hasAccepted(context))
    }

    @Test
    fun disclosureExplainsWebUiAppIconExposure() {
        val message = context.getString(app.fjj.stun.core.R.string.app_inventory_disclosure_message)
        assertTrue(message.contains("WebUI client may also request app icons"))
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
