package app.fjj.stun.repo

import com.google.gson.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileBackgroundFieldsTest {

    @Test
    fun `applyTo persists per-profile solid gradient and image references`() {
        val profile = Profile(id = "node")
        val args = JsonObject().apply {
            addProperty("backgroundType", Profile.BACKGROUND_TYPE_GRADIENT)
            addProperty("backgroundColor", "#102030")
            addProperty("backgroundColorEnd", "#A0B0C0")
            addProperty("backgroundGradientAngle", 225)
            addProperty("backgroundImageHash", "")
            addProperty("backgroundFocusX", 0.82)
            addProperty("backgroundFocusY", 0.24)
        }

        ProfileFields.applyTo(ProfileArgReader.of(args), profile)

        assertEquals(Profile.BACKGROUND_TYPE_GRADIENT, profile.backgroundType)
        assertEquals("#102030", profile.backgroundColor)
        assertEquals("#A0B0C0", profile.backgroundColorEnd)
        assertEquals(225, profile.backgroundGradientAngle)
        assertEquals(0.82f, profile.backgroundFocusX, 0.0001f)
        assertEquals(0.24f, profile.backgroundFocusY, 0.0001f)
    }

    @Test
    fun `createFrom reads card appearance with safe defaults`() {
        val args = JsonObject().apply {
            addProperty("backgroundType", Profile.BACKGROUND_TYPE_SOLID)
            addProperty("backgroundColor", "#123456")
            addProperty("backgroundFocusX", 0.15)
            addProperty("backgroundFocusY", 0.9)
        }

        val profile = ProfileFields.createFrom(ProfileArgReader.of(args), "node")

        assertEquals(Profile.BACKGROUND_TYPE_SOLID, profile.backgroundType)
        assertEquals("#123456", profile.backgroundColor)
        assertEquals("#111827", profile.backgroundColorEnd)
        assertEquals(135, profile.backgroundGradientAngle)
        assertEquals(0.15f, profile.backgroundFocusX, 0.0001f)
        assertEquals(0.9f, profile.backgroundFocusY, 0.0001f)
    }

    @Test
    fun `validation rejects malformed background styles and sanitizes them`() {
        val invalid = Profile(
            id = "node",
            backgroundType = Profile.BACKGROUND_TYPE_GRADIENT,
            backgroundColor = "red",
            backgroundColorEnd = "#AABBCC",
            backgroundGradientAngle = 361
        )

        assertTrue(ProfileValidation.errorsOf(invalid).any { it.startsWith("backgroundColor") })
        val clean = ProfileValidation.sanitize(invalid)
        assertEquals(Profile.BACKGROUND_TYPE_DEFAULT, clean.backgroundType)
        assertEquals("", clean.backgroundImageHash)
    }

    @Test
    fun `invalid focal coordinates are rejected and safely normalized`() {
        val invalid = Profile(
            id = "node",
            backgroundFocusX = Float.NaN,
            backgroundFocusY = 1.7f
        )
        assertTrue(ProfileValidation.errorsOf(invalid).any { it.startsWith("backgroundFocusX") })
        assertTrue(ProfileValidation.errorsOf(invalid).any { it.startsWith("backgroundFocusY") })
        val clean = ProfileValidation.sanitize(invalid)
        assertEquals(0.5f, clean.backgroundFocusX, 0.0001f)
        assertEquals(1f, clean.backgroundFocusY, 0.0001f)
    }


    @Test
    fun `map payload reader clamps normalized focal coordinates`() {
        val profile = Profile(id = "node")
        ProfileFields.applyTo(
            ProfileArgReader.of(mapOf("backgroundFocusX" to 1.4, "backgroundFocusY" to -0.2)),
            profile
        )
        assertEquals(1f, profile.backgroundFocusX, 0.0001f)
        assertEquals(0f, profile.backgroundFocusY, 0.0001f)
    }

}
