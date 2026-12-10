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
    fun remoteAppearanceUrlsSurviveIncrementalAndCreateFieldMapping() {
        val url = "https://cdn.example.com/node.webp"
        val profile = Profile(name = "remote")
        ProfileFields.applyTo(
            ProfileArgReader.of(mapOf(
                "iconType" to "url",
                "iconUrl" to url,
                "backgroundType" to "url",
                "backgroundImageUrl" to url
            )),
            profile
        )
        assertEquals(Profile.ICON_TYPE_URL, profile.iconType)
        assertEquals(url, profile.iconValue)
        assertEquals(Profile.BACKGROUND_TYPE_URL, profile.backgroundType)
        assertEquals(url, profile.backgroundImageHash)

        val created = ProfileFields.createFrom(
            ProfileArgReader.of(mapOf(
                "name" to "remote",
                "iconType" to "url",
                "iconUrl" to url,
                "backgroundType" to "url",
                "backgroundImageUrl" to url
            )),
            "remote"
        )
        assertEquals(Profile.ICON_TYPE_URL, created.iconType)
        assertEquals(url, created.iconValue)
        assertEquals(Profile.BACKGROUND_TYPE_URL, created.backgroundType)
        assertEquals(url, created.backgroundImageHash)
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
