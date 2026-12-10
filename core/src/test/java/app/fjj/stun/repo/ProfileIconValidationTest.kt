package app.fjj.stun.repo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileIconValidationTest {
    @Test
    fun acceptsDefaultEmojiAndContentAddressedImageReferences() {
        assertTrue(ProfileValidation.errorsOf(Profile()).isEmpty())
        assertTrue(ProfileValidation.errorsOf(Profile().copy(
            iconType = Profile.ICON_TYPE_EMOJI,
            iconValue = "🇭🇰"
        )).isEmpty())
        assertTrue(ProfileValidation.errorsOf(Profile().copy(
            iconType = Profile.ICON_TYPE_IMAGE,
            iconValue = "a".repeat(64)
        )).isEmpty())
    }

    @Test
    fun acceptsOnlyPublicHttpsAppearanceUrls() {
        val safe = "https://cdn.example.com/assets/node.webp"
        assertTrue(ProfileValidation.isSafeAppearanceUrl(safe))
        assertTrue(ProfileValidation.errorsOf(Profile().copy(
            iconType = Profile.ICON_TYPE_URL,
            iconValue = safe,
            backgroundType = Profile.BACKGROUND_TYPE_URL,
            backgroundImageHash = safe
        )).isEmpty())
        assertFalse(ProfileValidation.isSafeAppearanceUrl("http://cdn.example.com/node.webp"))
        assertFalse(ProfileValidation.isSafeAppearanceUrl("https://127.0.0.1/private.webp"))
        assertFalse(ProfileValidation.isSafeAppearanceUrl("https://user:pass@cdn.example.com/node.webp"))
    }

    @Test
    fun rejectsUnknownTypesMalformedHashesAndUnsafeEmojiText() {
        assertFalse(ProfileValidation.errorsOf(Profile().copy(iconType = "unknown")).isEmpty())
        assertFalse(ProfileValidation.isValidIconHash("not-a-hash"))
        assertFalse(ProfileValidation.isValidEmoji("\u0000"))
        assertFalse(ProfileValidation.isValidEmoji(""))
        assertFalse(ProfileValidation.isValidEmoji("plain text"))
        assertFalse(ProfileValidation.isValidEmoji("hello🌐"))
        assertTrue(ProfileValidation.isValidEmoji("1️⃣"))
        assertFalse(ProfileValidation.isValidEmoji("x".repeat(65)))
    }

    @Test
    fun sanitizerResetsOnlyInvalidIconMetadataAndPreservesValidProfiles() {
        val valid = Profile().copy(iconType = Profile.ICON_TYPE_EMOJI, iconValue = "🇭🇰")
        assertSame(valid, ProfileValidation.sanitize(valid))

        val invalid = valid.copy(iconType = Profile.ICON_TYPE_IMAGE, iconValue = "../escape")
        val sanitized = ProfileValidation.sanitize(invalid)
        assertEquals(Profile.ICON_TYPE_DEFAULT, sanitized.iconType)
        assertEquals("", sanitized.iconValue)
        assertEquals(Profile.ICON_TYPE_IMAGE, invalid.iconType)
    }
}
