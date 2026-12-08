package app.fjj.stun.ui

import org.junit.Assert.*
import app.fjj.stun.qr.AnimatedQrAssembler
import app.fjj.stun.qr.AnimatedQrProtocol
import java.security.SecureRandom
import android.util.Base64
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [35])
class WebDavConfigQrCodecTest {
    private val knownSections = setOf("settings", "subscription", "subscription_usage")
    private val config = WebDavConfigQrCodec.Config(
        url = "https://dav.example.com/remote.php/dav/",
        user = "alice",
        pass = "webdav-secret",
        pin = "BACKUP42",
        prefix = "phone",
        intervalHours = 12,
        autoBackup = true,
        syncMode = "both",
        sections = setOf("settings", "subscription"),
    )

    @Test
    fun encryptedPayloadRoundTripsSecretsAndSettings() {
        val payload = WebDavConfigQrCodec.encode(config, includeSecrets = true, transferPassword = "transfer-pass-8")
        assertTrue(WebDavConfigQrCodec.isEncrypted(payload))
        val decoded = WebDavConfigQrCodec.decode(payload, "transfer-pass-8", knownSections)
        assertEquals(config, decoded)
    }

    @Test
    fun encryptedPayloadRejectsWrongPassword() {
        val payload = WebDavConfigQrCodec.encode(config, includeSecrets = true, transferPassword = "transfer-pass-8")
        assertThrows(IllegalArgumentException::class.java) {
            WebDavConfigQrCodec.decode(payload, "wrong-password", knownSections)
        }
    }

    @Test
    fun publicPayloadNeverContainsSecretsAndMarksThemMissing() {
        val payload = WebDavConfigQrCodec.encode(config, includeSecrets = false, transferPassword = null)
        assertFalse(payload.contains("webdav-secret"))
        assertFalse(payload.contains("BACKUP42"))
        val decoded = WebDavConfigQrCodec.decode(payload, null, knownSections)
        assertNull(decoded.pass)
        assertNull(decoded.pin)
        assertEquals(config.url, decoded.url)
        assertEquals(config.sections, decoded.sections)
    }

    @Test
    fun unknownSectionsAreIgnoredAndInvalidUrlIsRejected() {
        val payload = WebDavConfigQrCodec.encode(config.copy(sections = setOf("settings", "unknown")), false, null)
        val decoded = WebDavConfigQrCodec.decode(payload, null, knownSections)
        assertEquals(setOf("settings"), decoded.sections)

        val invalid = WebDavConfigQrCodec.Config(
            url = "file:///etc/passwd", user = "", pass = null, pin = null, prefix = "",
            intervalHours = 24, autoBackup = false, syncMode = "upload", sections = emptySet()
        )
        assertThrows(IllegalArgumentException::class.java) {
            WebDavConfigQrCodec.encode(invalid, false, null)
        }
    }
    @Test
    fun largeEncryptedPayloadRoundTripsThroughAnimatedQrFrames() {
        fun randomToken(size: Int): String {
            val bytes = ByteArray(size)
            SecureRandom().nextBytes(bytes)
            return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
                .take(size)
        }

        val largeConfig = config.copy(
            user = randomToken(3000),
            pass = randomToken(3000),
            pin = randomToken(3000),
        )
        val password = "transfer-pass-8"
        val payload = WebDavConfigQrCodec.encode(largeConfig, includeSecrets = true, transferPassword = password)
        assertTrue(payload.length > AnimatedQrProtocol.SINGLE_QR_MAX_BYTES)

        val session = AnimatedQrProtocol.split(payload.toByteArray(Charsets.UTF_8))
        val assembler = AnimatedQrAssembler()
        var assembled: ByteArray? = null
        for (index in 0 until session.sequenceLength) {
            when (val offer = assembler.offer(session.frameAt(index))) {
                is AnimatedQrAssembler.Offer.Completed -> {
                    assembled = offer.payload
                    break
                }
                is AnimatedQrAssembler.Offer.Rejected -> fail("Animated QR assembly rejected: ${offer.reason}")
                else -> Unit
            }
        }

        val restoredPayload = String(requireNotNull(assembled), Charsets.UTF_8)
        assertEquals(payload, restoredPayload)
        assertEquals(largeConfig, WebDavConfigQrCodec.decode(restoredPayload, password, knownSections))
    }

}
