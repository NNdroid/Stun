package app.fjj.stun.util

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.fjj.stun.repo.Profile
import app.fjj.stun.repo.ProfileIconManager
import app.fjj.stun.qr.AnimatedQrProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.util.Random

@RunWith(AndroidJUnit4::class)
class ProfileTransferCodecTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun imageAndEmojiIconsRoundTripThroughTransferJson() {
        val bitmap = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
        val random = Random(42)
        for (y in 0 until 128) {
            for (x in 0 until 128) {
                bitmap.setPixel(x, y, 0xff000000.toInt() or random.nextInt(0x1000000))
            }
        }
        val imageBytes = ByteArrayOutputStream().use { output ->
            assertTrue(bitmap.compress(Bitmap.CompressFormat.WEBP, 85, output))
            output.toByteArray()
        }
        bitmap.recycle()
        val hash = ProfileIconManager.saveWebp(context, imageBytes)
        val imageProfile = Profile(
            name = "Image node",
            sshAddr = "192.0.2.10:22",
            iconType = Profile.ICON_TYPE_IMAGE,
            iconValue = hash
        )
        val emojiProfile = Profile(
            name = "Emoji node",
            sshAddr = "192.0.2.11:22",
            iconType = Profile.ICON_TYPE_EMOJI,
            iconValue = "🇭🇰"
        )

        val json = ProfileTransferCodec.encodeProfiles(context, listOf(imageProfile, emojiProfile))
        assertTrue(json.contains("\"encoding\":\"base64\""))
        val encrypted = ShareCryptoUtils.encrypt(json, "123456")
        assertNotNull(encrypted)
        assertTrue(encrypted!!.length > AnimatedQrProtocol.SINGLE_QR_MAX_BYTES)
        val animatedSession = AnimatedQrProtocol.split(encrypted.toByteArray(Charsets.UTF_8))
        assertTrue(animatedSession.totalFrames > 1)
        val decrypted = ShareCryptoUtils.decrypt(encrypted, "123456")
        assertNotNull(decrypted)
        val restored = ProfileTransferCodec.decodeProfiles(context, decrypted!!)

        assertEquals(2, restored.size)
        assertEquals(Profile.ICON_TYPE_IMAGE, restored[0].iconType)
        assertEquals(hash, restored[0].iconValue)
        assertEquals(Profile.ICON_TYPE_EMOJI, restored[1].iconType)
        assertEquals("🇭🇰", restored[1].iconValue)
        assertTrue(ProfileIconManager.loadWebp(context, restored[0].iconValue)!!.contentEquals(imageBytes))
    }

    @Test
    fun legacyProfileJsonWithoutIconStillImportsWithDefault() {
        val legacy = com.google.gson.Gson().toJson(Profile(name = "Legacy", sshAddr = "192.0.2.12:22"))
        val restored = ProfileTransferCodec.decodeProfiles(context, legacy).single()
        assertEquals(Profile.ICON_TYPE_DEFAULT, restored.iconType)
        assertEquals("", restored.iconValue)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidEmbeddedImageBeforeImport() {
        val invalid = """{"name":"Bad","sshAddr":"192.0.2.13:22","icon":{"type":"image","format":"webp","encoding":"base64","data":"bm90LXdlYnA="}}"""
        ProfileTransferCodec.decodeProfiles(context, invalid)
    }
}
