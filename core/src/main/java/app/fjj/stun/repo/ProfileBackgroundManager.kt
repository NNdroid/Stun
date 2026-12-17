package app.fjj.stun.repo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.view.View
import app.fjj.stun.core.R
import android.widget.ImageView
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.media.ExifInterface
import android.util.LruCache
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Bounded, content-addressed WebP storage for per-node card backgrounds. */
object ProfileBackgroundManager {
    const val MAX_IMAGE_BYTES = 96 * 1024 // Legacy storage/import compatibility.
    const val TARGET_IMAGE_BYTES = 16 * 1024
    const val TARGET_WIDTH = 320
    const val TARGET_HEIGHT = 180
    const val MAX_ENCODED_BYTES = ((MAX_IMAGE_BYTES + 2) / 3) * 4
    private const val MAX_DIMENSION = 640
    private const val DIRECTORY = "profile_backgrounds"
    private const val ORPHAN_GRACE_PERIOD_MS = 24L * 60 * 60 * 1000
    private val hashPattern = Regex("^[0-9a-f]{64}$")
    private val bitmapCache = object : LruCache<String, Bitmap>(6 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount.coerceAtLeast(1)
    }
    /**
     * Apply a cover crop around a normalized focal point. The source bitmap is never
     * mutated; focus coordinates are clamped so the image always covers the view.
     */
    fun setFocusCrop(view: ImageView, bitmap: Bitmap?, focusX: Float = 0.5f, focusY: Float = 0.5f) {
        (view.getTag(R.id.profile_background_focus_crop_listener) as? View.OnLayoutChangeListener)
            ?.let(view::removeOnLayoutChangeListener)
        view.setTag(R.id.profile_background_focus_crop_listener, null)
        if (bitmap == null) {
            view.setImageDrawable(null)
            view.scaleType = ImageView.ScaleType.CENTER_CROP
            return
        }
        val x = focusX.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.5f
        val y = focusY.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.5f
        val matrix = Matrix()
        fun updateMatrix(target: ImageView) {
            val width = target.width.toFloat()
            val height = target.height.toFloat()
            if (width <= 0f || height <= 0f) return
            val scale = maxOf(width / bitmap.width, height / bitmap.height)
            val scaledWidth = bitmap.width * scale
            val scaledHeight = bitmap.height * scale
            val left = (width * 0.5f - x * scaledWidth).coerceIn(width - scaledWidth, 0f)
            val top = (height * 0.5f - y * scaledHeight).coerceIn(height - scaledHeight, 0f)
            matrix.setValues(floatArrayOf(
                scale, 0f, left,
                0f, scale, top,
                0f, 0f, 1f
            ))
            target.imageMatrix = matrix
        }
        val listener = View.OnLayoutChangeListener { changed, _, _, _, _, _, _, _, _ ->
            updateMatrix(changed as ImageView)
        }
        view.setTag(R.id.profile_background_focus_crop_listener, listener)
        view.addOnLayoutChangeListener(listener)
        view.scaleType = ImageView.ScaleType.MATRIX
        view.setImageBitmap(bitmap)
        updateMatrix(view)
    }

    @Synchronized
    fun saveWebp(context: Context, bytes: ByteArray): String {
        require(isValidWebp(bytes)) { "Invalid or oversized WebP background" }
        val hash = sha256(bytes)
        val dir = directory(context)
        if (!dir.exists() && !dir.mkdirs()) error("Unable to create background storage")
        val target = File(dir, "$hash.webp")
        val targetMatches = target.isFile &&
            target.length() == bytes.size.toLong() &&
            runCatching { target.readBytes().contentEquals(bytes) }.getOrDefault(false)
        if (!targetMatches) {
            val temp = File(dir, ".$hash.tmp")
            try {
                FileOutputStream(temp).use { out -> out.write(bytes); out.fd.sync() }
                // Same-directory rename atomically replaces the previous cache entry.
                // Deleting first would expose a window where concurrent readers see no file.
                java.nio.file.Files.move(
                    temp.toPath(),
                    target.toPath(),
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                )
            } finally { if (temp.exists()) temp.delete() }
        }
        return hash
    }

    fun loadWebp(context: Context, hash: String): ByteArray? {
        if (!hashPattern.matches(hash)) return null
        val file = File(directory(context), "$hash.webp")
        if (!file.isFile || file.length() !in 1..MAX_IMAGE_BYTES.toLong()) return null
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return null
        return bytes.takeIf { sha256(it) == hash && isValidWebp(it) }
    }

    /** Remove only old, validly named backgrounds that have no profile or subscription reference. */
    @Synchronized
    fun collectUnreferenced(context: Context, referencedHashes: Set<String>): Int {
        val files = directory(context).listFiles() ?: return 0
        var removed = 0
        files.forEach { file ->
            val hash = file.name.removeSuffix(".webp")
            val isRecent = System.currentTimeMillis() - file.lastModified() < ORPHAN_GRACE_PERIOD_MS
            if (file.name.endsWith(".webp") && hashPattern.matches(hash) &&
                hash !in referencedHashes && !isRecent && file.delete()
            ) {
                bitmapCache.remove(hash)
                removed++
            }
        }
        return removed
    }

    /** Delete a content-addressed background and evict its decoded bitmap. */
    @Synchronized
    fun delete(context: Context, hash: String): Boolean {
        if (!hashPattern.matches(hash)) return false
        bitmapCache.remove(hash)
        val file = File(directory(context), "$hash.webp")
        return !file.exists() || file.delete()
    }

    /** Fast non-blocking memory cache lookup for UI-thread binding without disk I/O. */
    fun peekCachedBitmap(hash: String): Bitmap? =
        if (hashPattern.matches(hash)) bitmapCache.get(hash) else null

    fun loadBitmap(context: Context, hash: String): Bitmap? {
        if (!hashPattern.matches(hash)) return null
        bitmapCache.get(hash)?.let { return it }
        val bytes = loadWebp(context, hash) ?: return null
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        ProfileBackgroundContrast.imageFocusColor(bitmap)
        val cached = bitmapCache.get(hash)
        if (cached != null) {
            bitmap.recycle()
            return cached
        }
        bitmapCache.put(hash, bitmap)
        return bitmap
    }

    fun gradientDrawable(startColor: Int, endColor: Int, angleDegrees: Int): Drawable =
        object : Drawable() {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            private val radians = Math.toRadians(angleDegrees.coerceIn(0, 360).toDouble())
            private val dx = sin(radians).toFloat()
            private val dy = -cos(radians).toFloat()

            private fun updateShader(rect: Rect) {
                if (rect.isEmpty) {
                    paint.shader = null
                    return
                }
                val halfLength = (abs(rect.width() * dx) + abs(rect.height() * dy)) / 2f
                val centerX = rect.exactCenterX()
                val centerY = rect.exactCenterY()
                paint.shader = LinearGradient(
                    centerX - dx * halfLength,
                    centerY - dy * halfLength,
                    centerX + dx * halfLength,
                    centerY + dy * halfLength,
                    startColor,
                    endColor,
                    Shader.TileMode.CLAMP
                )
            }

            override fun onBoundsChange(bounds: Rect) {
                super.onBoundsChange(bounds)
                updateShader(bounds)
            }

            override fun draw(canvas: Canvas) {
                val rect = bounds
                if (rect.isEmpty) return
                if (paint.shader == null) updateShader(rect)
                canvas.drawRect(rect, paint)
            }

            override fun setAlpha(alpha: Int) {
                paint.alpha = alpha
                invalidateSelf()
            }

            override fun setColorFilter(colorFilter: ColorFilter?) {
                paint.colorFilter = colorFilter
                invalidateSelf()
            }

            @Deprecated("Deprecated in Android")
            override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
        }

    fun isValidWebp(bytes: ByteArray): Boolean =
        ProfileIconManager.hasSafeWebpDimensions(bytes, MAX_IMAGE_BYTES, MAX_DIMENSION)

    fun isDecodableWebp(bytes: ByteArray): Boolean {
        if (!isValidWebp(bytes)) return false
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return false
        return try { bitmap.width in 1..MAX_DIMENSION && bitmap.height in 1..MAX_DIMENSION }
        finally { bitmap.recycle() }
    }

    /** Calculate the canonical 16:9 source window around a normalized focal point. */
    internal fun calculateCropRect(
        sourceWidth: Int,
        sourceHeight: Int,
        focusX: Float = 0.5f,
        focusY: Float = 0.5f
    ): Rect {
        require(sourceWidth > 0 && sourceHeight > 0) { "Invalid source dimensions" }
        val targetRatio = TARGET_WIDTH.toFloat() / TARGET_HEIGHT.toFloat()
        val sourceRatio = sourceWidth.toFloat() / sourceHeight.toFloat()
        val cropWidth: Int
        val cropHeight: Int
        if (sourceRatio > targetRatio) {
            cropHeight = sourceHeight
            cropWidth = (cropHeight * targetRatio).toInt().coerceIn(1, sourceWidth)
        } else {
            cropWidth = sourceWidth
            cropHeight = (cropWidth / targetRatio).toInt().coerceIn(1, sourceHeight)
        }
        val fx = focusX.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.5f
        val fy = focusY.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.5f
        val left = ((sourceWidth - cropWidth) * fx).toInt().coerceIn(0, sourceWidth - cropWidth)
        val top = ((sourceHeight - cropHeight) * fy).toInt().coerceIn(0, sourceHeight - cropHeight)
        return Rect(left, top, left + cropWidth, top + cropHeight)
    }

    /**
     * Import a node background as a canonical 16:9 WebP rendition.
     *
     * The focal point selects the 16:9 source window before downscaling, so pixels
     * outside the eventual card viewport are never persisted or shared.
     */
    fun importImage(
        context: Context,
        uri: Uri,
        focusX: Float = 0.5f,
        focusY: Float = 0.5f
    ): String {
        val resolver = context.contentResolver
        val exifOrientation = if (Build.VERSION.SDK_INT < 28) {
            runCatching {
                resolver.openInputStream(uri)?.use { input ->
                    ExifInterface(input).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                } ?: ExifInterface.ORIENTATION_NORMAL
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        } else ExifInterface.ORIENTATION_NORMAL
        val decodedBitmap = if (Build.VERSION.SDK_INT >= 28) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                val width = info.size.width
                val height = info.size.height
                require(width > 0 && height > 0 && width.toLong() * height <= 80_000_000L) {
                    "Unsupported or oversized image"
                }
                val scale = minOf(1.0, 640.0 / maxOf(width, height))
                decoder.setTargetSize((width * scale).toInt().coerceAtLeast(1), (height * scale).toInt().coerceAtLeast(1))
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                ?: error("Unable to open selected image")
            require(bounds.outWidth > 0 && bounds.outHeight > 0 &&
                bounds.outWidth.toLong() * bounds.outHeight <= 80_000_000L) { "Unsupported or oversized image" }
            var sample = 1
            while (maxOf(bounds.outWidth / sample, bounds.outHeight / sample) > 640) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                ?: error("Unable to decode selected image")
        }
        val bitmap = if (Build.VERSION.SDK_INT < 28) {
            ProfileIconManager.orientBitmap(decodedBitmap, exifOrientation)
        } else decodedBitmap
        var cropped: Bitmap? = null
        try {
            val cropRect = calculateCropRect(bitmap.width, bitmap.height, focusX, focusY)
            val source = Bitmap.createBitmap(
                bitmap, cropRect.left, cropRect.top, cropRect.width(), cropRect.height()
            ).also { if (it !== bitmap) cropped = it }

            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            var best: ByteArray? = null
            for (width in listOf(TARGET_WIDTH, 288, 256, 224, 192, 160, 128, 96)) {
                if (width > source.width && width != 96) continue
                val height = width * TARGET_HEIGHT / TARGET_WIDTH
                val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                try {
                    Canvas(out).drawBitmap(source, null, Rect(0, 0, width, height), paint)
                    for (quality in listOf(86, 78, 70, 62, 54, 46, 38, 32, 26, 20)) {
                        val stream = ByteArrayOutputStream()
                        @Suppress("DEPRECATION")
                        val format = if (Build.VERSION.SDK_INT >= 30) {
                            Bitmap.CompressFormat.WEBP_LOSSY
                        } else {
                            Bitmap.CompressFormat.WEBP
                        }
                        check(out.compress(format, quality, stream)) { "WebP encoding failed" }
                        val bytes = stream.toByteArray()
                        if (bytes.size <= TARGET_IMAGE_BYTES) {
                            best = bytes
                            break
                        }
                    }
                } finally {
                    out.recycle()
                }
                if (best != null) break
            }
            return saveWebp(context, best ?: error("Unable to compress 16:9 background below 16 KiB"))
        } finally {
            cropped?.takeIf { !it.isRecycled }?.recycle()
            if (bitmap !== decodedBitmap) bitmap.recycle()
            decodedBitmap.recycle()
        }
    }

    private fun directory(context: Context) = File(context.filesDir, DIRECTORY)
    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }
}
