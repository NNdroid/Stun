package app.fjj.stun.ui

import android.content.Context
import android.content.res.Configuration
import java.util.Locale
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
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
        val prefs = context.getSharedPreferences("stun_app_inventory_disclosure", Context.MODE_PRIVATE)
        prefs.edit().putInt("accepted_version", 1).commit()
        assertTrue(AppInventoryDisclosureManager.hasAccepted(context))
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
