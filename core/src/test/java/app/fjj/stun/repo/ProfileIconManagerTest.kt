package app.fjj.stun.repo

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ProfileIconManagerTest {
    private val context: Context get() = org.robolectric.RuntimeEnvironment.getApplication()

    /**
     * Produce a real WebP through Android's encoder. A hand-written RIFF sample can
     * pass the signature check but fail Robolectric's platform decoder, which is
     * exactly the validation path exercised by ProfileIconManager.isValidWebp().
     */
    private fun createWebp(): ByteArray {
        val bitmap = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(0xff336699.toInt())
            val bytes = ByteArrayOutputStream().use { output ->
                assertTrue(bitmap.compress(Bitmap.CompressFormat.WEBP, 85, output))
                output.toByteArray()
            }
            assertEquals("image/webp", BitmapFactory.Options().run {
                inJustDecodeBounds = true
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, this)
                outMimeType
            })
            return bytes
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun contentAddressedStorageDeduplicatesAndVerifiesBytes() {
        val bytes = createWebp()
        assertTrue(ProfileIconManager.isValidWebp(bytes))
        val first = ProfileIconManager.saveWebp(context, bytes)
        val second = ProfileIconManager.saveWebp(context, bytes)

        assertEquals(first, second)
        assertEquals(64, first.length)
        assertArrayEquals(bytes, requireNotNull(ProfileIconManager.loadWebp(context, first)))
        assertNotNull(ProfileIconManager.loadBitmap(context, first))
        assertNull(ProfileIconManager.loadWebp(context, "../outside"))
        assertFalse(ProfileIconManager.isValidWebp("not-webp".toByteArray()))
    }

    @Test
    fun orphanCollectionKeepsRecentUploadsThenRemovesOldUnreferencedFiles() {
        val digest = ProfileIconManager.saveWebp(context, createWebp())
        val icon = File(File(context.filesDir, "profile_icons"), "$digest.webp")

        assertEquals(0, ProfileIconManager.collectUnreferenced(context, emptySet()))
        assertTrue(icon.exists())

        icon.setLastModified(System.currentTimeMillis() - 48L * 60 * 60 * 1000)
        assertEquals(1, ProfileIconManager.collectUnreferenced(context, emptySet()))
        assertFalse(icon.exists())
        assertNull(ProfileIconManager.loadWebp(context, digest))
    }

    @Test
    fun referencedIconsAreNeverCollected() {
        val digest = ProfileIconManager.saveWebp(context, createWebp())
        val icon = File(File(context.filesDir, "profile_icons"), "$digest.webp")
        icon.setLastModified(System.currentTimeMillis() - 48L * 60 * 60 * 1000)

        assertEquals(0, ProfileIconManager.collectUnreferenced(context, setOf(digest)))
        assertTrue(icon.exists())
        ProfileIconManager.delete(context, digest)
    }
}
