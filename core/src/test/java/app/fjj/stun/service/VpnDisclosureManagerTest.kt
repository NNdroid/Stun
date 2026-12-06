package app.fjj.stun.service

import android.content.Context
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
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
}
