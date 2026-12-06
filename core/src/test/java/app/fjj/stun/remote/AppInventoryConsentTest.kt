package app.fjj.stun.remote

import android.content.Context
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppInventoryConsentTest {
    private val context: Context
        get() = RuntimeEnvironment.getApplication()

    @Before
    fun clearConsent() {
        context.getSharedPreferences("stun_app_inventory_disclosure", Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun inventoryIsBlockedUntilCurrentDisclosureVersionIsAccepted() {
        assertFalse(AppInventoryConsent.hasAccepted(context))

        context.getSharedPreferences("stun_app_inventory_disclosure", Context.MODE_PRIVATE)
            .edit().putInt("accepted_version", AppInventoryConsent.CURRENT_VERSION - 1).commit()
        assertFalse(AppInventoryConsent.hasAccepted(context))

        AppInventoryConsent.accept(context)
        assertTrue(AppInventoryConsent.hasAccepted(context))
        assertTrue(
            context.getSharedPreferences("stun_app_inventory_disclosure", Context.MODE_PRIVATE)
                .getInt("accepted_version", 0) == AppInventoryConsent.CURRENT_VERSION
        )
    }

    @Test
    fun legacyConsentMustBeRenewedForExpandedWebUiAndMcpDisclosure() {
        context.getSharedPreferences("stun_app_inventory_disclosure", Context.MODE_PRIVATE)
            .edit().putInt("accepted_version", 1).commit()

        assertFalse(AppInventoryConsent.hasAccepted(context))
    }
}
