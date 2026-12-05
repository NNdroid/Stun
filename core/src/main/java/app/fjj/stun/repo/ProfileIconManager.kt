package app.fjj.stun.repo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * Content-addressed storage for custom node icons.
 *
 * The Room row stores only a SHA-256 reference. Image bytes never enter SQLite.
 */
object ProfileIconManager {
    const val PREFERRED_IMAGE_BYTES = 32 * 1024
    const val MAX_IMAGE_BYTES = 64 * 1024
    const val MAX_IMAGE_DIMENSION = 512
    private const val DIRECTORY = "profile_icons"
    private const val ORPHAN_GRACE_PERIOD_MS = 24L * 60 * 60 * 1000
    private val hashPattern = Regex("^[0-9a-f]{64}$")
    private val bitmapCache = object : LruCache<String, Bitmap>(2 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount.coerceAtLeast(1)
    }

    @kotlin.jvm.Synchronized
    fun saveWebp(context: Context, bytes: ByteArray): String {
        require(isValidWebp(bytes)) { "Invalid or oversized WebP icon" }
        val digest = sha256(bytes)
        val directory = iconDirectory(context)
        if (!directory.exists() && !directory.mkdirs()) {
            throw IllegalStateException("Unable to create icon storage")
        }
        val target = File(directory, "$digest.webp")
        if (target.isFile && target.length() == bytes.size.toLong() &&
            runCatching { target.readBytes().contentEquals(bytes) }.getOrDefault(false)
        ) return digest

        val temporary = File(directory, ".$digest.tmp")
        try {
            FileOutputStream(temporary).use { output ->
                output.write(bytes)
                output.fd.sync()
            }
            if (target.exists() && !target.delete()) {
                throw IllegalStateException("Unable to replace invalid icon file")
            }
            if (!temporary.renameTo(target)) {
                throw IllegalStateException("Unable to commit icon file")
            }
        } finally {
            if (temporary.exists()) temporary.delete()
        }
        return digest
    }

    @kotlin.jvm.Synchronized
    fun loadWebp(context: Context, digest: String): ByteArray? {
        if (!hashPattern.matches(digest)) return null
        val file = File(iconDirectory(context), "$digest.webp")
        if (!file.isFile || file.length() !in 1..MAX_IMAGE_BYTES.toLong()) return null
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return null
        return bytes.takeIf { sha256(it) == digest && isValidWebp(it) }
    }

    @kotlin.jvm.Synchronized
    fun loadBitmap(context: Context, digest: String): Bitmap? {
        if (!hashPattern.matches(digest)) return null
        bitmapCache.get(digest)?.let { return it }
        val bytes = loadWebp(context, digest) ?: return null
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val cached = bitmapCache.get(digest)
        if (cached != null) {
            decoded.recycle()
            return cached
        }
        bitmapCache.put(digest, decoded)
        return decoded
    }

    @kotlin.jvm.Synchronized
    fun delete(context: Context, digest: String): Boolean {
        if (!hashPattern.matches(digest)) return false
        bitmapCache.remove(digest)
        val file = File(iconDirectory(context), "$digest.webp")
        return !file.exists() || file.delete()
    }

    /** Remove only validly named, unreferenced resources; unrelated files are untouched. */
    @kotlin.jvm.Synchronized
    fun collectUnreferenced(context: Context, referencedHashes: Set<String>): Int {
        val files = iconDirectory(context).listFiles() ?: return 0
        var removed = 0
        files.forEach { file ->
            val digest = file.name.removeSuffix(".webp")
            val isRecent = System.currentTimeMillis() - file.lastModified() < ORPHAN_GRACE_PERIOD_MS
            if (file.name.endsWith(".webp") && hashPattern.matches(digest) &&
                digest !in referencedHashes && !isRecent && file.delete()
            ) {
                bitmapCache.remove(digest)
                removed++
            }
        }
        return removed
    }

    fun isValidWebp(bytes: ByteArray): Boolean {
        if (bytes.size !in 16..MAX_IMAGE_BYTES) return false
        val signature = "RIFF".toByteArray(Charsets.US_ASCII)
        val format = "WEBP".toByteArray(Charsets.US_ASCII)
        if (!signature.indices.all { bytes[it] == signature[it] } ||
            !format.indices.all { bytes[it + 8] == format[it] }
        ) return false

        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        val width = options.outWidth
        val height = options.outHeight
        return options.outMimeType == "image/webp" &&
            width in 1..MAX_IMAGE_DIMENSION &&
            height in 1..MAX_IMAGE_DIMENSION &&
            width.toLong() * height.toLong() <= MAX_IMAGE_DIMENSION.toLong() * MAX_IMAGE_DIMENSION
    }

    /**
     * Decode an untrusted content URI with a sampled bitmap, center-crop to a square,
     * resize to 128×128, encode WebP, then persist through the same bounded validator.
     */
    fun importImage(context: Context, uri: Uri): String {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            ?: throw IllegalArgumentException("Unable to open selected image")
        val sourceWidth = bounds.outWidth
        val sourceHeight = bounds.outHeight
        require(sourceWidth > 0 && sourceHeight > 0) { "Selected file is not a supported image" }
        require(sourceWidth.toLong() * sourceHeight.toLong() <= 100_000_000L) {
            "Selected image dimensions are too large"
        }

        var sampleSize = 1
        while (maxOf(sourceWidth / sampleSize, sourceHeight / sampleSize) > MAX_IMAGE_DIMENSION) {
            sampleSize *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: throw IllegalArgumentException("Unable to decode selected image")

        var cropped: Bitmap? = null
        var scaled: Bitmap? = null
        try {
            val side = minOf(decoded.width, decoded.height)
            cropped = Bitmap.createBitmap(
                decoded,
                (decoded.width - side) / 2,
                (decoded.height - side) / 2,
                side,
                side
            )
            scaled = Bitmap.createScaledBitmap(cropped, 128, 128, true)
            var preferred: ByteArray? = null
            var fallback: ByteArray? = null
            for (quality in listOf(88, 82, 76, 70, 64, 58, 52, 46)) {
                val output = ByteArrayOutputStream()
                if (!scaled.compress(Bitmap.CompressFormat.WEBP, quality, output)) {
                    throw IllegalStateException("WebP encoding failed")
                }
                val candidate = output.toByteArray()
                if (candidate.size <= PREFERRED_IMAGE_BYTES) {
                    preferred = candidate
                    break
                }
                if (candidate.size <= MAX_IMAGE_BYTES) fallback = candidate
            }
            val bytes = preferred ?: fallback
                ?: throw IllegalArgumentException("Compressed icon exceeds 64 KiB")
            return saveWebp(context, bytes)
        } finally {
            if (scaled !== cropped) scaled?.recycle()
            if (cropped !== decoded) cropped?.recycle()
            decoded.recycle()
        }
    }

    private fun iconDirectory(context: Context): File =
        File(context.filesDir, DIRECTORY)

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
}
