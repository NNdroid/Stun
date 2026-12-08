package app.fjj.stun.ui

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [36])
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
}
