package app.fjj.stun.util

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import app.fjj.stun.qr.AnimatedQrProtocol
import app.fjj.stun.repo.Profile
import app.fjj.stun.repo.ProfileIconManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.util.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ProfileTransferCodecUnitTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Test
    fun encryptedImageAndEmojiTransferUsesExistingAnimatedQrProtocol() {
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
        val profiles = listOf(
            Profile(name = "Image node", sshAddr = "192.0.2.10:22",
                iconType = Profile.ICON_TYPE_IMAGE, iconValue = hash),
            Profile(name = "Emoji node", sshAddr = "192.0.2.11:22",
                iconType = Profile.ICON_TYPE_EMOJI, iconValue = "🇭🇰")
        )

        val json = ProfileTransferCodec.encodeProfiles(context, profiles)
        val encrypted = ShareCryptoUtils.encrypt(json, "123456")
        assertTrue(encrypted.length > AnimatedQrProtocol.SINGLE_QR_MAX_BYTES)
        val frames = AnimatedQrProtocol.split(encrypted.toByteArray(Charsets.UTF_8))
        assertTrue(frames.totalFrames > 1)

        val decrypted = requireNotNull(ShareCryptoUtils.decrypt(encrypted, "123456"))
        val restored = ProfileTransferCodec.decodeProfiles(context, decrypted)
        assertEquals(Profile.ICON_TYPE_IMAGE, restored[0].iconType)
        assertEquals(hash, restored[0].iconValue)
        assertEquals(Profile.ICON_TYPE_EMOJI, restored[1].iconType)
        assertEquals("🇭🇰", restored[1].iconValue)
        assertNotNull(ProfileIconManager.loadWebp(context, hash))
    }

    @Test
    fun legacyProfileJsonRemainsImportableWithoutIconFields() {
        val legacyJson = """{"name":"Legacy","sshAddr":"192.0.2.12:22"}"""
        val profile = ProfileTransferCodec.decodeProfiles(context, legacyJson).single()
        assertEquals(Profile.ICON_TYPE_DEFAULT, profile.iconType)
        assertEquals("", profile.iconValue)
    }
}
