package app.fjj.stun.repo

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SubscriptionAppearanceManagerTest {

    @Test
    fun parsesRemoteBackgroundAndIconSources() {
        val appearance = SubscriptionAppearanceManager.parse(
            """{"background":{"type":"image","url":"https://cdn.example.com/card.webp"},"icon":{"type":"image","url":"https://cdn.example.com/logo.png"},"focusX":0.2,"focusY":0.8}"""
        )
        assertNotNull(appearance)
        assertEquals("https://cdn.example.com/card.webp", appearance!!.background!!.url)
        assertEquals("https://cdn.example.com/logo.png", appearance.icon!!.url)
        assertEquals(0.2f, appearance.focusX)
        assertEquals(0.8f, appearance.focusY)
    }

    @Test
    fun parsesBase64ImageSourceAndColorModes() {
        val appearance = SubscriptionAppearanceManager.parse(
            """{"background":{"type":"image","format":"webp","encoding":"base64","data":"UklGRg=="},"backgroundColor":"#112233","gradientStart":"#112233","gradientEnd":"#445566","gradientAngle":135}"""
        )
        assertNotNull(appearance)
        assertEquals("UklGRg==", appearance!!.background!!.data)
        assertEquals("#112233", appearance.backgroundColor)
        assertEquals("#445566", appearance.gradientEnd)
        assertEquals(135, appearance.gradientAngle)
    }

    @Test
    fun unsafeRemoteUrlFallsBackToEmbeddedBase64Image() {
        val appearance = SubscriptionAppearanceManager.parse(
            """{"background":{"type":"image","url":"http://invalid.example/card.webp","format":"webp","encoding":"base64","data":"UklGRg=="}}"""
        )
        assertNotNull(appearance)
        assertEquals("", appearance!!.background!!.url)
        assertEquals("UklGRg==", appearance.background.data)
    }

    @Test
    fun rejectsSpecialPurposeAndTranslationAddressRanges() {
        assertTrue(SubscriptionAppearanceManager.isSafeImageUrl("https://8.8.8.8/image.webp"))
        assertTrue(SubscriptionAppearanceManager.isSafeImageUrl("https://[2001:4860:4860::8888]/image.webp"))
        assertFalse(SubscriptionAppearanceManager.isSafeImageUrl("https://[64:ff9b::a00:1]/image.webp"))
        assertFalse(SubscriptionAppearanceManager.isSafeImageUrl("https://[64:ff9b:1::a00:1]/image.webp"))
        assertFalse(SubscriptionAppearanceManager.isSafeImageUrl("https://[2002:c0a8:0101::1]/image.webp"))
        assertFalse(SubscriptionAppearanceManager.isSafeImageUrl("https://[2001:db8::1]/image.webp"))
        assertFalse(SubscriptionAppearanceManager.isSafeImageUrl("https://[2001:0:4136:e378:8000:63bf:3fff:fdd2]/image.webp"))
        assertFalse(SubscriptionAppearanceManager.isSafeImageUrl("https://[2001:0100::1]/image.webp"))
        assertFalse(SubscriptionAppearanceManager.isSafeImageUrl("https://[2001:01ff::1]/image.webp"))
        assertTrue(SubscriptionAppearanceManager.isSafeImageUrl("https://[2001:0200::1]/image.webp"))
        assertFalse(SubscriptionAppearanceManager.isSafeImageUrl("https://192.0.0.8/image.webp"))
        assertFalse(SubscriptionAppearanceManager.isSafeImageUrl("https://192.88.99.1/image.webp"))
        assertFalse(SubscriptionAppearanceManager.isSafeImageUrl("https://100.64.0.1/image.webp"))
    }

    @Test
    fun rejectsUnsafeOrOversizedImageSources() {
        assertFalse(SubscriptionAppearanceManager.isSafeImageUrl("http://cdn.example.com/a.webp"))
        assertFalse(SubscriptionAppearanceManager.isSafeImageUrl("https://user:pass@cdn.example.com/a.webp"))
        assertFalse(SubscriptionAppearanceManager.isSafeImageUrl("https://localhost/a.webp"))
        assertFalse(SubscriptionAppearanceManager.isSafeImageUrl("https://192.168.1.1/a.webp"))
        assertFalse(SubscriptionAppearanceManager.isSafeImageUrl("https://10.0.0.1/a.webp"))
        assertFalse(SubscriptionAppearanceManager.isSafeImageUrl("https://[::1]/a.webp"))
        assertNull(
            SubscriptionAppearanceManager.parse(
                """{"background":{"type":"image","url":"http://cdn.example.com/a.webp"}}"""
            )
        )
        assertNull(
            SubscriptionAppearanceManager.parse(
                """{"background":{"type":"image","url":"https://cdn.example.com/a.webp"},"backgroundColor":"red"}"""
            )?.takeIf { it.backgroundColor == "red" }
        )
        assertNull(
            SubscriptionAppearanceManager.parse(
                """{"background":{"type":"image","encoding":"gzip","data":"AAAA"}}"""
            )
        )
    }

    @Test
    fun localOverridesMergeByFieldAndWinOverSubscriptionDefaults() {
        val context = RuntimeEnvironment.getApplication()
        val subId = "appearance-test"
        val remote = """{"background":{"type":"image","url":"https://cdn.example.com/card.webp"},"icon":{"type":"image","url":"https://cdn.example.com/default.png"}}"""
        val local = """{"icon":{"type":"image","url":"https://cdn.example.com/local.png"}}"""
        assertTrue(SubscriptionAppearanceManager.saveConfig(context, subId, remote))
        assertTrue(SubscriptionAppearanceManager.saveLocalOverride(context, subId, local))

        val effective = SubscriptionAppearanceManager.getEffectiveAppearance(context, subId, "")
        assertEquals("https://cdn.example.com/card.webp", effective!!.background!!.url)
        assertEquals("https://cdn.example.com/local.png", effective.icon!!.url)

        assertTrue(SubscriptionAppearanceManager.saveConfig(context, subId, """{"reset":true}"""))
        val afterReset = SubscriptionAppearanceManager.getEffectiveAppearance(context, subId, "")
        assertNull(afterReset!!.background)
        assertEquals("https://cdn.example.com/local.png", afterReset.icon!!.url)

        SubscriptionAppearanceManager.remove(context, subId)
    }
}
