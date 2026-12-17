package app.fjj.stun.repo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Matrix
import android.media.ExifInterface
import android.graphics.Rect
import android.os.Build
import android.graphics.ImageDecoder
import android.util.LruCache
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.WeakHashMap

/**
 * Content-addressed storage for custom node icons.
 *
 * The Room row stores only a SHA-256 reference. Image bytes never enter SQLite.
 */
object ProfileIconManager {
    const val PREFERRED_IMAGE_BYTES = 16 * 1024
    const val TARGET_IMAGE_DIMENSION = 96
    // Legacy input/storage ceiling; all new imports and uploads target PREFERRED_IMAGE_BYTES.
    const val MAX_IMAGE_BYTES = 64 * 1024
    const val MAX_IMAGE_DIMENSION = 512
    private const val DIRECTORY = "profile_icons"
    private const val ORPHAN_GRACE_PERIOD_MS = 24L * 60 * 60 * 1000
    private val hashPattern = Regex("^[0-9a-f]{64}$")
    private val bitmapCache = object : LruCache<String, Bitmap>(4 * 1024 * 1024) {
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
            // POSIX rename within the same directory atomically replaces an existing
            // target. Do not delete first: readers must never observe a missing cache file.
            java.nio.file.Files.move(
                temporary.toPath(),
                target.toPath(),
                java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                java.nio.file.StandardCopyOption.REPLACE_EXISTING,
            )
        } finally {
            if (temporary.exists()) temporary.delete()
        }
        return digest
    }

    fun loadWebp(context: Context, digest: String): ByteArray? {
        if (!hashPattern.matches(digest)) return null
        val file = File(iconDirectory(context), "$digest.webp")
        if (!file.isFile || file.length() !in 1..MAX_IMAGE_BYTES.toLong()) return null
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return null
        return bytes.takeIf { sha256(it) == digest && hasValidWebpStructure(it) }
    }

    /** Fast non-blocking memory cache lookup for UI-thread binding without disk I/O. */
    fun peekCachedBitmap(digest: String): Bitmap? =
        if (hashPattern.matches(digest)) bitmapCache.get(digest) else null

    fun loadBitmap(context: Context, digest: String): Bitmap? {
        if (!hashPattern.matches(digest)) return null
        bitmapCache.get(digest)?.let { return it }
        val bytes = loadWebp(context, digest) ?: return null
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        shouldFitCenter(decoded)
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

    /**
     * Validate the bounded RIFF/chunk structure and the declared static image frame.
     * This check is deterministic on both Android and JVM/Robolectric test runtimes.
     */
    fun isValidWebp(bytes: ByteArray): Boolean =
        hasSafeWebpDimensions(bytes, MAX_IMAGE_BYTES, MAX_IMAGE_DIMENSION)

    /**
     * Validate the complete static WebP container and its dimensions before decoding.
     * Shared with background images, whose larger byte budget must not imply a larger
     * decoded pixel budget.
     */
    internal fun hasSafeWebpDimensions(
        bytes: ByteArray,
        maxBytes: Int,
        maxDimension: Int,
    ): Boolean = parseWebpDimensions(bytes, maxBytes, maxDimension) != null

    /**
     * Decode the compressed payload and verify that the decoder agrees with the parsed
     * dimensions. Use this at untrusted transfer boundaries; callers that create bytes
     * through Bitmap.compress have already decoded the source image themselves.
     */
    fun isDecodableWebp(bytes: ByteArray): Boolean {
        val dimensions = parseWebpDimensions(bytes, MAX_IMAGE_BYTES, MAX_IMAGE_DIMENSION) ?: return false
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return false
        return try {
            bitmap.width == dimensions.first && bitmap.height == dimensions.second
        } finally {
            bitmap.recycle()
        }
    }

    private fun hasValidWebpStructure(bytes: ByteArray): Boolean = isValidWebp(bytes)

    private fun parseWebpDimensions(bytes: ByteArray, maxBytes: Int, maxDimension: Int): Pair<Int, Int>? {
        if (bytes.size !in 16..maxBytes) return null
        if (!bytes.copyOfRange(0, 4).contentEquals("RIFF".toByteArray(Charsets.US_ASCII)) ||
            !bytes.copyOfRange(8, 12).contentEquals("WEBP".toByteArray(Charsets.US_ASCII))
        ) return null

        val riffSize = readUInt32LE(bytes, 4) ?: return null
        if (riffSize < 12L || riffSize + 8L != bytes.size.toLong()) return null

        val end = bytes.size
        var offset = 12
        var canvasDimensions: Pair<Int, Int>? = null
        var imageDimensions: Pair<Int, Int>? = null

        while (offset < end) {
            if (offset + 8 > end) return null
            val chunkType = bytes.copyOfRange(offset, offset + 4)
                .toString(Charsets.US_ASCII)
            val chunkSize = readUInt32LE(bytes, offset + 4) ?: return null
            if (chunkSize > Int.MAX_VALUE) return null

            val dataStart = offset + 8
            val dataEnd = dataStart.toLong() + chunkSize
            if (dataEnd > end || dataEnd < dataStart) return null
            val size = chunkSize.toInt()

            when (chunkType) {
                "VP8X" -> {
                    // Extended WebP requires VP8X to be the first chunk and exactly 10 bytes.
                    if (offset != 12 || canvasDimensions != null || size != 10) return null
                    val width = 1 + readUInt24LE(bytes, dataStart + 4)
                    val height = 1 + readUInt24LE(bytes, dataStart + 7)
                    canvasDimensions = width to height
                }
                "VP8 " -> {
                    if (imageDimensions != null || size < 10) return null
                    val frame = dataStart + 3
                    if ((bytes[frame].toInt() and 0xff) != 0x9d ||
                        (bytes[frame + 1].toInt() and 0xff) != 0x01 ||
                        (bytes[frame + 2].toInt() and 0xff) != 0x2a
                    ) return null
                    val width = readUInt16LE(bytes, frame + 3) and 0x3fff
                    val height = readUInt16LE(bytes, frame + 5) and 0x3fff
                    if (width == 0 || height == 0) return null
                    imageDimensions = width to height
                }
                "VP8L" -> {
                    if (imageDimensions != null || size < 5 ||
                        (bytes[dataStart].toInt() and 0xff) != 0x2f
                    ) return null
                    val b1 = bytes[dataStart + 1].toInt() and 0xff
                    val b2 = bytes[dataStart + 2].toInt() and 0xff
                    val b3 = bytes[dataStart + 3].toInt() and 0xff
                    val b4 = bytes[dataStart + 4].toInt() and 0xff
                    val width = 1 + b1 + ((b2 and 0x3f) shl 8)
                    val height = 1 + ((b2 ushr 6) or (b3 shl 2) or ((b4 and 0x0f) shl 10))
                    imageDimensions = width to height
                }
                "ANIM", "ANMF" -> return null // Profile presentation images are deliberately static.
            }

            val nextOffset = dataEnd.toInt() + (size and 1)
            if (nextOffset > end) return null
            offset = nextOffset
        }

        if (offset != end) return null
        val image = imageDimensions ?: return null
        val canvas = canvasDimensions
        if (canvas != null && canvas != image) return null
        val (width, height) = image
        if (width !in 1..maxDimension || height !in 1..maxDimension) return null
        if (width.toLong() * height.toLong() > maxDimension.toLong() * maxDimension) return null
        return image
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
     * Decode an untrusted content URI with a sampled bitmap. Opaque photos are center-cropped
     * into a circular avatar; transparent artwork keeps its full canvas with a safe inset.
     * Encode a bounded WebP and persist through the same content-addressed validator.
     */
    fun importImage(context: Context, uri: Uri): String {
        val resolver = context.contentResolver
        val exifOrientation = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            runCatching {
                resolver.openInputStream(uri)?.use { input ->
                    ExifInterface(input).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                } ?: ExifInterface.ORIENTATION_NORMAL
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        } else ExifInterface.ORIENTATION_NORMAL
        val decoded = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(resolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val width = info.size.width
                val height = info.size.height
                require(width > 0 && height > 0) { "Selected file is not a supported image" }
                require(width.toLong() * height.toLong() <= 100_000_000L) {
                    "Selected image dimensions are too large"
                }
                val scale = minOf(
                    1.0,
                    MAX_IMAGE_DIMENSION.toDouble() / maxOf(width, height).toDouble()
                )
                decoder.setTargetSize(
                    (width * scale).toInt().coerceAtLeast(1),
                    (height * scale).toInt().coerceAtLeast(1)
                )
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.isMutableRequired = false
            }
        } else {
            // Legacy decoder path for Android 8.1 and older.
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            } ?: throw IllegalArgumentException("Unable to open selected image")
            val width = bounds.outWidth
            val height = bounds.outHeight
            require(width > 0 && height > 0) { "Selected file is not a supported image" }
            require(width.toLong() * height.toLong() <= 100_000_000L) {
                "Selected image dimensions are too large"
            }
            var sampleSize = 1
            while (maxOf(width / sampleSize, height / sampleSize) > MAX_IMAGE_DIMENSION) {
                sampleSize *= 2
            }
            val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            resolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, options)
            } ?: throw IllegalArgumentException("Unable to decode selected image")
        }

        var oriented: Bitmap? = null
        var sourceBitmap: Bitmap = decoded
        var square: Bitmap? = null
        var outputBitmap: Bitmap? = null
        try {
            sourceBitmap = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
                orientBitmap(decoded, exifOrientation).also { if (it !== decoded) oriented = it }
            } else decoded
            val preserveTransparentCanvas = hasMeaningfulTransparency(sourceBitmap)
            val source: Bitmap = if (preserveTransparentCanvas) {
                sourceBitmap
            } else {
                val side = minOf(sourceBitmap.width, sourceBitmap.height)
                Bitmap.createBitmap(
                    sourceBitmap,
                    (sourceBitmap.width - side) / 2,
                    (sourceBitmap.height - side) / 2,
                    side,
                    side
                ).also { square = it }
            }

            var preferred: ByteArray? = null
            for (dimension in listOf(TARGET_IMAGE_DIMENSION, 88, 80, 72, 64, 56, 48, 40, 32)) {
                val canvasBitmap = Bitmap.createBitmap(dimension, dimension, Bitmap.Config.ARGB_8888)
                outputBitmap = canvasBitmap
                val canvas = Canvas(canvasBitmap)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                val scale = if (preserveTransparentCanvas) {
                    minOf(
                        dimension * 0.70f / source.width,
                        dimension * 0.70f / source.height
                    )
                } else {
                    dimension.toFloat() / source.width
                }
                val drawWidth = source.width * scale
                val drawHeight = source.height * scale
                val destination = Rect(
                    ((dimension - drawWidth) / 2f).toInt(),
                    ((dimension - drawHeight) / 2f).toInt(),
                    ((dimension + drawWidth) / 2f).toInt(),
                    ((dimension + drawHeight) / 2f).toInt()
                )
                if (preserveTransparentCanvas) {
                    // Preserve the complete transparent logo canvas and its visual padding.
                    canvas.drawBitmap(source, null, destination, paint)
                } else {
                    // Opaque photographs retain the existing circular avatar treatment.
                    val circle = Path().apply {
                        addCircle(dimension / 2f, dimension / 2f, dimension / 2f, Path.Direction.CW)
                    }
                    canvas.save()
                    canvas.clipPath(circle)
                    canvas.drawBitmap(source, null, Rect(0, 0, dimension, dimension), paint)
                    canvas.restore()
                }

                for (quality in listOf(90, 84, 78, 72, 66, 60, 54, 48, 42, 36, 30, 24)) {
                    val stream = ByteArrayOutputStream()
                    val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        // Lossy WebP still preserves the alpha channel, while allowing
                        // transparent artwork to meet the strict 16 KiB transfer budget.
                        Bitmap.CompressFormat.WEBP_LOSSY
                    } else {
                        @Suppress("DEPRECATION")
                        Bitmap.CompressFormat.WEBP
                    }
                    if (!canvasBitmap.compress(format, quality, stream)) {
                        throw IllegalStateException("WebP encoding failed")
                    }
                    val candidate = stream.toByteArray()
                    if (candidate.size <= PREFERRED_IMAGE_BYTES) {
                        preferred = candidate
                        break
                    }
                }
                canvasBitmap.recycle()
                outputBitmap = null
                if (preferred != null) break
            }

            val bytes = preferred
                ?: throw IllegalArgumentException("Unable to compress icon below 16 KiB")
            return saveWebp(context, bytes)
        } finally {
            outputBitmap?.takeIf { !it.isRecycled }?.recycle()
            if (square != null && square !== sourceBitmap && !square.isRecycled) square.recycle()
            oriented?.takeIf { !it.isRecycled }?.recycle()
            decoded.recycle()
        }
    }

    /** Apply EXIF orientation for the legacy BitmapFactory decoder path. */
    internal fun orientBitmap(source: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
            else -> return source
        }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    /** Detect actual alpha transparency, not just an ARGB decoder configuration. */
    internal fun hasMeaningfulTransparency(bitmap: Bitmap): Boolean {
        if (!bitmap.hasAlpha()) return false
        val width = bitmap.width
        val height = bitmap.height
        if (width <= 0 || height <= 0) return false
        val row = IntArray(width)
        for (y in 0 until height) {
            bitmap.getPixels(row, 0, width, 0, y, width, 1)
            for (x in 0 until width) {
                if ((row[x] ushr 24) < 255) return true
            }
        }
        return false
    }

    // Cache the alpha-bound classification for the lifetime of each decoded bitmap.
    // RecyclerView may bind the same cached avatar many times; rescanning all pixels on
    // every bind allocates a full-frame IntArray and performs O(width*height) work.
    private val fitCenterCache = WeakHashMap<Bitmap, Boolean>()

    /**
     * Imported transparent logos are fitted into a padded square canvas, while photos
     * are stored as edge-to-edge circular crops. Inspect the actual alpha bounds rather
     * than Bitmap.hasAlpha(), which only reports the bitmap's pixel format capability.
     */
    fun shouldFitCenter(bitmap: Bitmap): Boolean = synchronized(fitCenterCache) {
        fitCenterCache[bitmap] ?: run {
            val result = detectFitCenter(bitmap)
            fitCenterCache[bitmap] = result
            result
        }
    }

    private fun detectFitCenter(bitmap: Bitmap): Boolean {
        if (!bitmap.hasAlpha()) return false
        val width = bitmap.width
        val height = bitmap.height
        if (width <= 0 || height <= 0) return false
        val row = IntArray(width)
        var minX = width
        var minY = height
        var maxX = -1
        var maxY = -1
        for (y in 0 until height) {
            bitmap.getPixels(row, 0, width, 0, y, width, 1)
            for (x in 0 until width) {
                if ((row[x] ushr 24) > 8) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < minX || maxY < minY) return true
        val contentWidth = maxX - minX + 1
        val contentHeight = maxY - minY + 1
        return contentWidth < width * 0.90f || contentHeight < height * 0.90f
    }

    private fun iconDirectory(context: Context): File =
        File(context.filesDir, DIRECTORY)

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
}
