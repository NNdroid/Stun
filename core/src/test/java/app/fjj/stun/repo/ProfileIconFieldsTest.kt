package app.fjj.stun.repo

import org.junit.Assert.assertEquals
import org.junit.Test

class ProfileIconFieldsTest {
    @Test
    fun webUiIncrementalUpdateAcceptsEmojiAndImageReferences() {
        val emoji = Profile(name = "emoji")
        ProfileFields.applyTo(
            ProfileArgReader.of(mapOf("iconType" to "emoji", "iconValue" to "🇭🇰")),
            emoji
        )
        assertEquals(Profile.ICON_TYPE_EMOJI, emoji.iconType)
        assertEquals("🇭🇰", emoji.iconValue)

        val image = Profile(name = "image")
        ProfileFields.applyTo(
            ProfileArgReader.of(mapOf("iconType" to "image", "iconValue" to "a".repeat(64))),
            image
        )
        assertEquals(Profile.ICON_TYPE_IMAGE, image.iconType)
        assertEquals("a".repeat(64), image.iconValue)
    }

    @Test
    fun createFromAcceptsIconMetadataAndDefaultsRemainBackwardCompatible() {
        val legacy = ProfileFields.createFrom(ProfileArgReader.of(mapOf("name" to "legacy")), "legacy")
        assertEquals(Profile.ICON_TYPE_DEFAULT, legacy.iconType)
        assertEquals("", legacy.iconValue)

        val emoji = ProfileFields.createFrom(
            ProfileArgReader.of(mapOf("name" to "emoji", "iconType" to "emoji", "iconValue" to "🚀")),
            "emoji"
        )
        assertEquals(Profile.ICON_TYPE_EMOJI, emoji.iconType)
        assertEquals("🚀", emoji.iconValue)
    }
}
