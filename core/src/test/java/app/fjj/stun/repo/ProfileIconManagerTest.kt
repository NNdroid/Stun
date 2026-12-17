package app.fjj.stun.repo

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ProfileIconManagerTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    // Real WebP asset fixture; do not rely on Robolectric's platform WebP encoder/decoder.
    private fun createWebp(): ByteArray = Base64.getMimeDecoder().decode(
        """
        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
        """.trimIndent()
    )

    @Test
    fun newlyImportedAvatarAndBackgroundCompressionTargetsAre16KiB() {
        assertEquals(16 * 1024, ProfileIconManager.PREFERRED_IMAGE_BYTES)
        assertEquals(96, ProfileIconManager.TARGET_IMAGE_DIMENSION)
        assertEquals(16 * 1024, ProfileBackgroundManager.TARGET_IMAGE_BYTES)
        assertEquals(320, ProfileBackgroundManager.TARGET_WIDTH)
        assertEquals(180, ProfileBackgroundManager.TARGET_HEIGHT)
        // Keep the larger read limits so images created by older app versions remain importable.
        assertEquals(64 * 1024, ProfileIconManager.MAX_IMAGE_BYTES)
        assertEquals(96 * 1024, ProfileBackgroundManager.MAX_IMAGE_BYTES)
    }

    @Test
    fun transparentLogoBoundsUseFitCenterWhileCircularPhotoUsesCrop() {
        val logo = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.TRANSPARENT)
            Canvas(this).drawRect(20f, 20f, 80f, 80f, Paint().apply { color = Color.WHITE })
        }
        val photo = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.TRANSPARENT)
            // Build the edge-to-edge circular alpha mask pixel-by-pixel so Robolectric's
            // Canvas rasterization cannot shrink the detected bounds by antialiasing.
            for (y in 0 until height) for (x in 0 until width) {
                val dx = x - 49.5f
                val dy = y - 49.5f
                if (dx * dx + dy * dy <= 50f * 50f) setPixel(x, y, Color.WHITE)
            }
        }
        try {
            assertTrue(ProfileIconManager.shouldFitCenter(logo))
            assertFalse(ProfileIconManager.shouldFitCenter(photo))
        } finally {
            logo.recycle()
            photo.recycle()
        }
    }

    @Test
    fun contentAddressedStorageDeduplicatesAndVerifiesBytes() {
        val bytes = createWebp()
        assertTrue(ProfileIconManager.isValidWebp(bytes))
        assertTrue(ProfileBackgroundManager.isValidWebp(bytes))
        val first = ProfileIconManager.saveWebp(context, bytes)
        val second = ProfileIconManager.saveWebp(context, bytes)

        assertEquals(first, second)
        assertEquals(64, first.length)
        assertArrayEquals(bytes, requireNotNull(ProfileIconManager.loadWebp(context, first)))
        assertNull(ProfileIconManager.loadWebp(context, "../outside"))
        assertFalse(ProfileIconManager.isValidWebp("not-webp".toByteArray()))
    }

    @Test
    fun rejectsWebpContainerWithoutAnImagePayload() {
        // A structurally plausible VP8X header alone is not an image.
        val bytes = ByteArray(30)
        "RIFF".toByteArray(Charsets.US_ASCII).copyInto(bytes, 0)
        bytes[4] = 22
        "WEBP".toByteArray(Charsets.US_ASCII).copyInto(bytes, 8)
        "VP8X".toByteArray(Charsets.US_ASCII).copyInto(bytes, 12)
        bytes[16] = 10

        assertFalse(ProfileIconManager.isValidWebp(bytes))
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

    @Test
    fun iconSaveRepairsSameLengthCorruptedContentAddressedFile() {
        val bytes = createWebp()
        val digest = ProfileIconManager.saveWebp(context, bytes)
        val icon = File(File(context.filesDir, "profile_icons"), "$digest.webp")
        val corrupted = bytes.copyOf().apply {
            this[this.lastIndex] = (this.last().toInt() xor 0x01).toByte()
        }
        assertEquals(bytes.size, corrupted.size)
        icon.writeBytes(corrupted)

        assertNull(ProfileIconManager.loadWebp(context, digest))
        assertEquals(digest, ProfileIconManager.saveWebp(context, bytes))
        assertArrayEquals(bytes, requireNotNull(ProfileIconManager.loadWebp(context, digest)))
        ProfileIconManager.delete(context, digest)
    }

    @Test
    fun backgroundSaveRepairsSameLengthCorruptedContentAddressedFile() {
        val bytes = createWebp()
        val digest = ProfileBackgroundManager.saveWebp(context, bytes)
        val background = File(File(context.filesDir, "profile_backgrounds"), "$digest.webp")
        val corrupted = bytes.copyOf().apply {
            this[this.lastIndex] = (this.last().toInt() xor 0x01).toByte()
        }
        assertEquals(bytes.size, corrupted.size)
        background.writeBytes(corrupted)

        assertNull(ProfileBackgroundManager.loadWebp(context, digest))
        assertEquals(digest, ProfileBackgroundManager.saveWebp(context, bytes))
        assertArrayEquals(bytes, requireNotNull(ProfileBackgroundManager.loadWebp(context, digest)))
        ProfileBackgroundManager.delete(context, digest)
    }

    @Test
    fun backgroundOrphanCollectionPreservesReferencedFilesAndRemovesOldOrphans() {
        val digest = ProfileBackgroundManager.saveWebp(context, createWebp())
        val background = File(File(context.filesDir, "profile_backgrounds"), "$digest.webp")
        background.setLastModified(System.currentTimeMillis() - 48L * 60 * 60 * 1000)

        assertEquals(0, ProfileBackgroundManager.collectUnreferenced(context, setOf(digest)))
        assertTrue(background.exists())
        assertEquals(1, ProfileBackgroundManager.collectUnreferenced(context, emptySet()))
        assertFalse(background.exists())
        assertNull(ProfileBackgroundManager.loadWebp(context, digest))
    }

    @Test
    fun subscriptionCachedBackgroundsAreIncludedInOrphanCollectionReferences() {
        val digest = ProfileBackgroundManager.saveWebp(context, createWebp())
        val background = File(File(context.filesDir, "profile_backgrounds"), "$digest.webp")
        background.setLastModified(System.currentTimeMillis() - 48L * 60 * 60 * 1000)

        val subId = "background-cache-cleanup-test"
        val sourceUrl = "https://cdn.example.com/subscription-background.webp"
        val config = """{"background":{"type":"image","url":"$sourceUrl"}}"""
        assertTrue(SubscriptionAppearanceManager.saveConfig(context, subId, config))
        val sourceHash = java.security.MessageDigest.getInstance("SHA-256")
            .digest(sourceUrl.toByteArray())
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        val cacheKey = "image:background:$sourceHash"
        val prefs = context.getSharedPreferences("subscription_appearance_v1", Context.MODE_PRIVATE)
        prefs.edit().putString(cacheKey, digest).commit()
        try {
            val referenced = SubscriptionAppearanceManager.referencedBackgroundHashes(context)
            assertTrue(digest in referenced)
            assertEquals(0, ProfileBackgroundManager.collectUnreferenced(context, referenced))
            assertTrue(background.exists())

            SubscriptionAppearanceManager.remove(context, subId)
            val afterRemoval = SubscriptionAppearanceManager.referencedBackgroundHashes(context)
            assertFalse(digest in afterRemoval)
            assertEquals(1, ProfileBackgroundManager.collectUnreferenced(context, afterRemoval))
            assertFalse(background.exists())
        } finally {
            SubscriptionAppearanceManager.remove(context, subId)
            prefs.edit().remove(cacheKey).commit()
            ProfileBackgroundManager.delete(context, digest)
        }
    }

    @Test
    fun subscriptionCachedIconsAreIncludedInOrphanCollectionReferences() {
        val digest = ProfileIconManager.saveWebp(context, createWebp())
        val icon = File(File(context.filesDir, "profile_icons"), "$digest.webp")
        icon.setLastModified(System.currentTimeMillis() - 48L * 60 * 60 * 1000)

        val subId = "icon-cache-cleanup-test"
        val sourceUrl = "https://cdn.example.com/subscription-icon.webp"
        val config = """{"icon":{"type":"image","url":"$sourceUrl"}}"""
        assertTrue(SubscriptionAppearanceManager.saveConfig(context, subId, config))
        val sourceHash = java.security.MessageDigest.getInstance("SHA-256")
            .digest(sourceUrl.toByteArray())
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        val cacheKey = "image:icon:$sourceHash"
        val prefs = context.getSharedPreferences("subscription_appearance_v1", Context.MODE_PRIVATE)
        prefs.edit().putString(cacheKey, digest).commit()
        try {
            val referenced = SubscriptionAppearanceManager.referencedIconHashes(context)
            assertTrue(digest in referenced)
            assertEquals(0, ProfileIconManager.collectUnreferenced(context, referenced))
            assertTrue(icon.exists())

            SubscriptionAppearanceManager.remove(context, subId)
            val afterRemoval = SubscriptionAppearanceManager.referencedIconHashes(context)
            assertFalse(digest in afterRemoval)
        } finally {
            SubscriptionAppearanceManager.remove(context, subId)
            prefs.edit().remove(cacheKey).commit()
            ProfileIconManager.delete(context, digest)
        }
    }

    private fun oversizedStaticWebp(width: Int, height: Int): ByteArray {
        fun writeU16(out: ByteArrayOutputStream, value: Int) {
            out.write(value and 0xff)
            out.write((value ushr 8) and 0xff)
        }
        fun writeU16(target: ByteArray, offset: Int, value: Int) {
            target[offset] = (value and 0xff).toByte()
            target[offset + 1] = ((value ushr 8) and 0xff).toByte()
        }
        fun writeU24(target: ByteArray, offset: Int, value: Int) {
            target[offset] = (value and 0xff).toByte()
            target[offset + 1] = ((value ushr 8) and 0xff).toByte()
            target[offset + 2] = ((value ushr 16) and 0xff).toByte()
        }
        fun writeChunk(out: ByteArrayOutputStream, name: String, data: ByteArray) {
            out.write(name.toByteArray(Charsets.US_ASCII))
            out.write(byteArrayOf(
                data.size.toByte(),
                (data.size ushr 8).toByte(),
                (data.size ushr 16).toByte(),
                (data.size ushr 24).toByte(),
            ))
            out.write(data)
            if ((data.size and 1) == 1) out.write(0)
        }

        val vp8x = ByteArray(10)
        writeU24(vp8x, 4, width - 1)
        writeU24(vp8x, 7, height - 1)

        val vp8 = ByteArray(10)
        vp8[3] = 0x9d.toByte()
        vp8[4] = 0x01
        vp8[5] = 0x2a
        writeU16(vp8, 6, width and 0x3fff)
        writeU16(vp8, 8, height and 0x3fff)

        val body = ByteArrayOutputStream().apply {
            write("WEBP".toByteArray(Charsets.US_ASCII))
            writeChunk(this, "VP8X", vp8x)
            writeChunk(this, "VP8 ", vp8)
        }.toByteArray()
        return ByteArrayOutputStream().apply {
            write("RIFF".toByteArray(Charsets.US_ASCII))
            write(byteArrayOf(
                body.size.toByte(),
                (body.size ushr 8).toByte(),
                (body.size ushr 16).toByte(),
                (body.size ushr 24).toByte(),
            ))
            write(body)
        }.toByteArray()
    }

    @Test
    fun oversizedBackgroundWebpIsRejectedBeforeBitmapDecode() {
        val oversized = oversizedStaticWebp(width = 1024, height = 1024)

        // The RIFF payload is tiny, but its declared decoded canvas exceeds the
        // 640 px background limit. Reject it structurally before BitmapFactory runs.
        assertFalse(ProfileBackgroundManager.isValidWebp(oversized))
        assertFalse(ProfileBackgroundManager.isDecodableWebp(oversized))
    }


    @Test
    fun transparentArtworkIsDetectedAndExifRotationIsApplied() {
        val transparent = Bitmap.createBitmap(80, 40, Bitmap.Config.ARGB_8888)
        transparent.eraseColor(Color.TRANSPARENT)
        transparent.setPixel(40, 20, Color.WHITE)
        assertTrue(ProfileIconManager.hasMeaningfulTransparency(transparent))

        val opaque = Bitmap.createBitmap(80, 40, Bitmap.Config.ARGB_8888)
        opaque.eraseColor(Color.WHITE)
        assertFalse(ProfileIconManager.hasMeaningfulTransparency(opaque))

        val rotated = ProfileIconManager.orientBitmap(
            opaque,
            android.media.ExifInterface.ORIENTATION_ROTATE_90
        )
        assertEquals(40, rotated.width)
        assertEquals(80, rotated.height)
        if (rotated !== opaque) rotated.recycle()
        transparent.recycle()
        opaque.recycle()
    }

    @Test
    fun peekCachedBitmapReturnsWarmCacheOnlyAndEvictsOnDelete() {
        val bytes = createWebp()
        val iconDigest = ProfileIconManager.saveWebp(context, bytes)
        val bgDigest = ProfileBackgroundManager.saveWebp(context, bytes)
        try {
            ProfileIconManager.delete(context, iconDigest)
            ProfileBackgroundManager.delete(context, bgDigest)
            assertNull(ProfileIconManager.peekCachedBitmap(iconDigest))
            assertNull(ProfileBackgroundManager.peekCachedBitmap(bgDigest))

            val savedIcon = ProfileIconManager.saveWebp(context, bytes)
            val savedBg = ProfileBackgroundManager.saveWebp(context, bytes)
            assertNull(ProfileIconManager.peekCachedBitmap(savedIcon))
            assertNull(ProfileBackgroundManager.peekCachedBitmap(savedBg))

            val loadedIcon = ProfileIconManager.loadBitmap(context, savedIcon)
            val loadedBg = ProfileBackgroundManager.loadBitmap(context, savedBg)
            assertTrue(loadedIcon != null && ProfileIconManager.peekCachedBitmap(savedIcon) === loadedIcon)
            assertTrue(loadedBg != null && ProfileBackgroundManager.peekCachedBitmap(savedBg) === loadedBg)
        } finally {
            ProfileIconManager.delete(context, iconDigest)
            ProfileBackgroundManager.delete(context, bgDigest)
        }
    }
}