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
        if (!bytes.copyOfRange(0, 4).contentEquals("RIFF".toByteArray(Charsets.US_ASCII)) ||
            !bytes.copyOfRange(8, 12).contentEquals("WEBP".toByteArray(Charsets.US_ASCII))
        ) return false

        val riffSize = readUInt32LE(bytes, 4) ?: return false
        if (riffSize + 8L > bytes.size || riffSize < 12L) return false

        var offset = 12
        val end = (riffSize + 8L).toInt()
        var dimensions: Pair<Int, Int>? = null
        while (offset + 8 <= end) {
            val chunkType = bytes.copyOfRange(offset, offset + 4)
                .toString(Charsets.US_ASCII)
            val chunkSize = readUInt32LE(bytes, offset + 4) ?: return false
            val dataStart = offset + 8
            val dataEnd = dataStart.toLong() + chunkSize
            if (chunkSize > Int.MAX_VALUE || dataEnd > end || dataEnd < dataStart) return false
            val size = chunkSize.toInt()

            dimensions = when (chunkType) {
                "VP8X" -> {
                    if (size < 10) return false
                    val width = 1 + readUInt24LE(bytes, dataStart + 4)
                    val height = 1 + readUInt24LE(bytes, dataStart + 7)
                    width to height
                }
                "VP8 " -> {
                    if (size < 10) return false
                    val frame = dataStart + 3
                    if ((bytes[frame].toInt() and 0xff) != 0x9d ||
                        (bytes[frame + 1].toInt() and 0xff) != 0x01 ||
                        (bytes[frame + 2].toInt() and 0xff) != 0x2a
                    ) return false
                    val width = readUInt16LE(bytes, frame + 3) and 0x3fff
                    val height = readUInt16LE(bytes, frame + 5) and 0x3fff
                    width to height
                }
                "VP8L" -> {
                    if (size < 5 || (bytes[dataStart].toInt() and 0xff) != 0x2f) return false
                    val b1 = bytes[dataStart + 1].toInt() and 0xff
                    val b2 = bytes[dataStart + 2].toInt() and 0xff
                    val b3 = bytes[dataStart + 3].toInt() and 0xff
                    val b4 = bytes[dataStart + 4].toInt() and 0xff
                    val width = 1 + b1 + ((b2 and 0x3f) shl 8)
                    val height = 1 + ((b2 ushr 6) or (b3 shl 2) or ((b4 and 0x0f) shl 10))
                    width to height
                }
                else -> null
            }
            if (dimensions != null) break
            offset = dataEnd.toInt() + (size and 1)
        }

        val (width, height) = dimensions ?: return false
        return width in 1..MAX_IMAGE_DIMENSION &&
            height in 1..MAX_IMAGE_DIMENSION &&
            width.toLong() * height.toLong() <= MAX_IMAGE_DIMENSION.toLong() * MAX_IMAGE_DIMENSION
    }

    private fun readUInt16LE(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xff) or
            ((bytes[offset + 1].toInt() and 0xff) shl 8)

    private fun readUInt24LE(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xff) or
            ((bytes[offset + 1].toInt() and 0xff) shl 8) or
            ((bytes[offset + 2].toInt() and 0xff) shl 16)

    private fun readUInt32LE(bytes: ByteArray, offset: Int): Long? {
        if (offset < 0 || offset + 4 > bytes.size) return null
        return (bytes[offset].toLong() and 0xff) or
            ((bytes[offset + 1].toLong() and 0xff) shl 8) or
            ((bytes[offset + 2].toLong() and 0xff) shl 16) or
            ((bytes[offset + 3].toLong() and 0xff) shl 24)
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
package app.fjj.stun.repo

import android.content.Context
import android.graphics.BitmapFactory
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * Content-addressed storage for custom node icons.
 *
 * The Room row stores only a SHA-256 reference. Image bytes never enter SQLite.
 */
object ProfileIconManager {
    const val MAX_IMAGE_BYTES = 64 * 1024
    const val MAX_IMAGE_DIMENSION = 512
    private const val DIRECTORY = "profile_icons"
    private val hashPattern = Regex("^[0-9a-f]{64}$")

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
    fun delete(context: Context, digest: String): Boolean {
        if (!hashPattern.matches(digest)) return false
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
            if (file.name.endsWith(".webp") && hashPattern.matches(digest) &&
                digest !in referencedHashes && file.delete()
            ) {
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

    private fun iconDirectory(context: Context): File =
        File(context.filesDir, DIRECTORY)

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
}
