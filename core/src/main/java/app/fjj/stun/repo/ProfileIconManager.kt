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
