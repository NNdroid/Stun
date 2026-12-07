package app.fjj.stun.util

import android.app.Application
import android.content.Context
import app.fjj.stun.qr.AnimatedQrProtocol
import app.fjj.stun.repo.Profile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ProfileTransferCodecUnitTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Test
    fun largeProfileTransferUsesExistingAnimatedQrProtocolWithoutBitmapDecoding() {
        // BitmapFactory WebP decoding is covered by the Android instrumentation suite.
        // This JVM test isolates JSON/encryption/QR framing using ordinary profile fields.
        val profiles = List(8) { index ->
            Profile(
                name = "Node $index",
                sshAddr = "192.0.2.${index + 1}:22",
                note = buildString(600) {
                    // Use deterministic high-entropy text: repeated characters are gzip-compressed
                    // so aggressively that the encrypted fixture stays below the single-QR limit.
                    var state = 0x13579BDF xor (index * 0x45D9F3B)
                    repeat(600) {
                        state = state xor (state shl 13)
                        state = state xor (state ushr 17)
                        state = state xor (state shl 5)
                        append((32 + (state ushr 1 and 0x7fffffff) % 95).toChar())
                    }
                }
            )
        } + Profile(
            name = "Emoji node",
            sshAddr = "192.0.2.20:22",
            iconType = Profile.ICON_TYPE_EMOJI,
            iconValue = "🇭🇰"
        )

        val json = ProfileTransferCodec.encodeProfiles(context, profiles)
        val encrypted = ShareCryptoUtils.encrypt(json, "123456")
        assertTrue(encrypted.length > AnimatedQrProtocol.SINGLE_QR_MAX_BYTES)
        val frames = AnimatedQrProtocol.split(encrypted.toByteArray(Charsets.UTF_8))
        assertTrue(frames.totalFrames > 1)
    }

    @Test
    fun legacyProfileJsonRemainsImportableWithoutIconFields() {
        val legacyJson = """{"name":"Legacy","sshAddr":"192.0.2.12:22"}"""
        val profile = ProfileTransferCodec.decodeProfiles(context, legacyJson).single()
        assertEquals(Profile.ICON_TYPE_DEFAULT, profile.iconType)
        assertEquals("", profile.iconValue)
    }
}
