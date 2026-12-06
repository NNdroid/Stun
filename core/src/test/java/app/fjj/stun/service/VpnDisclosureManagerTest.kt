package app.fjj.stun.service

import android.content.Context
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], targetSdk = 36)
@Config(sdk = [36])
class VpnDisclosureManagerTest {
    private val context: Context
        get() = RuntimeEnvironment.getApplication()

    @Before
    fun clearConsent() {
        context.getSharedPreferences("stun_vpn_disclosure", Context.MODE_PRIVATE)
            .edit().clear().commit()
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
