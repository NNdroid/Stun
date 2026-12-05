package app.fjj.stun.repo

import android.graphics.Bitmap
import android.app.Application
import android.content.Context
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

    private fun createWebp(): ByteArray =
        android.util.Base64.decode(
            "UklGRiIAAABXRUJQVlA4IBYAAAAwAQCdASoBAAEAAUAmJaQAA3AA/v89WAAAAA==",
            android.util.Base64.DEFAULT
        )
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
