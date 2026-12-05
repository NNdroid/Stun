package app.fjj.stun.util

import java.security.SecureRandom
import java.util.Base64

/**
 * Generates 32 printable ASCII bytes from 24 cryptographically random bytes.
 * The URL-safe Base64 encoding is exactly 32 characters (192 bits of entropy),
 * so it remains easy to copy into server configuration without whitespace.
 */
object UdpCustomPskGenerator {
    private val secureRandom = SecureRandom()

    fun generate(): String {
        val random = ByteArray(24)
        secureRandom.nextBytes(random)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(random)
    }
}
