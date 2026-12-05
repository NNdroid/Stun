package app.fjj.stun.util

import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UdpCustomPskGeneratorTest {
    @Test
    fun `generated key is 32 printable URL-safe bytes backed by 192 random bits`() {
        val key = UdpCustomPskGenerator.generate()
        assertEquals(32, key.toByteArray(Charsets.UTF_8).size)
        assertTrue(key.matches(Regex("[A-Za-z0-9_-]{32}")))
        assertEquals(24, Base64.getUrlDecoder().decode(key).size)
    }

    @Test
    fun `consecutive generated keys are independent`() {
        assertNotEquals(UdpCustomPskGenerator.generate(), UdpCustomPskGenerator.generate())
    }
}
