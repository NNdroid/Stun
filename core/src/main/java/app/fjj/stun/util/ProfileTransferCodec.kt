package app.fjj.stun.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.Build
import android.util.Base64
import app.fjj.stun.repo.Profile
import app.fjj.stun.repo.ProfileIconManager
import app.fjj.stun.repo.ProfileBackgroundManager
import app.fjj.stun.repo.ProfileValidation
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

/**
 * Converts profile icon and card-background references to portable share data and restores them on import.
 *
 * The normal Profile JSON fields remain intact for older clients. The additional
 * "icon" object is ignored by older Gson models, while new clients use it to restore
 * the actual image bytes rather than a sender-local file/hash reference. The same applies to the
 * optional background image resource.
 */
object ProfileTransferCodec {
    const val MAX_TRANSFER_JSON_BYTES = 4 * 1024 * 1024
    const val MAX_PROFILE_COUNT = 500
    const val MAX_TOTAL_ICON_BYTES = 2 * 1024 * 1024
    private const val SHARE_IMAGE_MAX_BYTES = 16 * 1024
    // Accept older transfer payloads, then normalize them before storing locally.
    private const val MAX_ENCODED_ICON_CHARS = ((ProfileIconManager.MAX_IMAGE_BYTES + 2) / 3) * 4
    private const val MAX_ENCODED_BACKGROUND_CHARS = ((ProfileBackgroundManager.MAX_IMAGE_BYTES + 2) / 3) * 4
    private val gson = Gson()

    /**
     * Normalize legacy and current image assets to the same portable rendition used by
     * new imports. Backgrounds are focal-point cropped to 16:9; opaque avatars are
     * center-cropped to 1:1; transparent logos keep their full canvas with safe padding.
     * The local content-addressed source is never mutated.
     */
    private fun compressImageForShare(
        sourceBytes: ByteArray,
        maxBytes: Int,
        targetWidth: Int,
        targetHeight: Int,
        focusX: Float = 0.5f,
        focusY: Float = 0.5f,
        preserveTransparentCanvas: Boolean = false
    ): ByteArray {
        val source = BitmapFactory.decodeByteArray(sourceBytes, 0, sourceBytes.size)
            ?: throw IllegalArgumentException("Unable to decode profile image for sharing")
        var cropped: Bitmap? = null
        try {
            val canonicalDimensions = if (targetWidth == targetHeight) {
                source.width == source.height && source.width <= targetWidth
            } else {
                source.width <= targetWidth && source.height <= targetHeight &&
                    source.width.toLong() * targetHeight == source.height.toLong() * targetWidth
            }
            // Do not repeatedly lossy-encode assets that already satisfy the canonical
            // dimensions and byte budget. Decoding above still verifies the bitstream.
            if (sourceBytes.size <= maxBytes && canonicalDimensions) return sourceBytes

            val transparentLogo = preserveTransparentCanvas && ProfileIconManager.shouldFitCenter(source)
            val ratio = targetWidth.toFloat() / targetHeight.toFloat()
            val input = if (transparentLogo) {
                source
            } else {
                val sourceRatio = source.width.toFloat() / source.height.toFloat()
                val cropWidth: Int
                val cropHeight: Int
                if (sourceRatio > ratio) {
                    cropHeight = source.height
                    cropWidth = (cropHeight * ratio).toInt().coerceIn(1, source.width)
                } else {
                    cropWidth = source.width
                    cropHeight = (cropWidth / ratio).toInt().coerceIn(1, source.height)
                }
                val fx = focusX.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.5f
                val fy = focusY.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.5f
                val left = ((source.width - cropWidth) * fx).toInt().coerceIn(0, source.width - cropWidth)
                val top = ((source.height - cropHeight) * fy).toInt().coerceIn(0, source.height - cropHeight)
                Bitmap.createBitmap(source, left, top, cropWidth, cropHeight)
                    .also { if (it !== source) cropped = it }
            }
            val tiers = if (targetWidth == targetHeight) {
                listOf(ProfileIconManager.TARGET_IMAGE_DIMENSION, 88, 80, 72, 64, 56, 48, 40, 32)
            } else {
                listOf(ProfileBackgroundManager.TARGET_WIDTH, 288, 256, 224, 192, 160, 128, 96)
            }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val availableTiers = tiers.filter { it <= input.width }.ifEmpty { listOf(tiers.last()) }
            for (tierWidth in availableTiers) {
                val width = tierWidth
                val height = if (transparentLogo) width else width * targetHeight / targetWidth
                val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                try {
                    val canvas = Canvas(output)
                    val destination = if (transparentLogo) {
                        val scale = minOf(width.toFloat() / input.width, height.toFloat() / input.height)
                        val drawWidth = input.width * scale
                        val drawHeight = input.height * scale
                        Rect(
                            ((width - drawWidth) / 2f).toInt(),
                            ((height - drawHeight) / 2f).toInt(),
                            ((width + drawWidth) / 2f).toInt(),
                            ((height + drawHeight) / 2f).toInt()
                        )
                    } else {
                        Rect(0, 0, width, height)
                    }
                    canvas.drawBitmap(input, null, destination, paint)
                    for (quality in listOf(86, 80, 74, 68, 62, 56, 50, 44, 38, 32, 26, 20)) {
                        val stream = ByteArrayOutputStream()
                        @Suppress("DEPRECATION")
                        val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            Bitmap.CompressFormat.WEBP_LOSSY
                        } else {
                            Bitmap.CompressFormat.WEBP
                        }
                        check(output.compress(format, quality, stream)) { "WebP encoding failed" }
                        val candidate = stream.toByteArray()
                        if (candidate.size <= maxBytes) return candidate
                    }
                } finally {
                    output.recycle()
                }
            }
        } finally {
            cropped?.takeIf { !it.isRecycled }?.recycle()
            source.recycle()
        }
        throw IllegalArgumentException("Profile image cannot be compressed below 16 KiB")
    }

    /** Normalize untrusted upload bytes before they enter content-addressed storage. */
    internal fun normalizeIconForStorage(bytes: ByteArray): ByteArray =
        compressImageForShare(
            bytes, SHARE_IMAGE_MAX_BYTES, ProfileIconManager.TARGET_IMAGE_DIMENSION, ProfileIconManager.TARGET_IMAGE_DIMENSION, preserveTransparentCanvas = true
        )

    /** Normalize backgrounds to the canonical focal-point-aware 16:9 rendition. */
    internal fun normalizeBackgroundForStorage(
        bytes: ByteArray,
        focusX: Float = 0.5f,
        focusY: Float = 0.5f
    ): ByteArray = compressImageForShare(
        bytes, SHARE_IMAGE_MAX_BYTES, ProfileBackgroundManager.TARGET_WIDTH, ProfileBackgroundManager.TARGET_HEIGHT, focusX, focusY
    )

    fun encodeProfile(context: Context, profile: Profile): String {
        val (element, iconBytes) = encodeElement(context, profile)
        require(iconBytes <= MAX_TOTAL_ICON_BYTES) { "Profile icons exceed the transfer budget" }
        val json = element.toString()
        require(json.toByteArray(StandardCharsets.UTF_8).size <= MAX_TRANSFER_JSON_BYTES) {
            "Profile transfer exceeds the 4 MiB limit"
        }
        return json
    }

    fun encodeProfiles(context: Context, profiles: List<Profile>): String {
        require(profiles.size <= MAX_PROFILE_COUNT) { "Too many profiles to share" }
        val array = JsonArray()
        var totalIconBytes = 0
        profiles.forEach { profile ->
            val (element, iconBytes) = encodeElement(context, profile)
            totalIconBytes += iconBytes
            require(totalIconBytes <= MAX_TOTAL_ICON_BYTES) { "Profile icons exceed the transfer budget" }
            array.add(element)
        }
        val json = array.toString()
        require(json.toByteArray(StandardCharsets.UTF_8).size <= MAX_TRANSFER_JSON_BYTES) {
            "Profile transfer exceeds the 4 MiB limit"
        }
        return json
    }

    private fun encodeElement(context: Context, profile: Profile): Pair<JsonObject, Int> {
        val element = JsonParser.parseString(gson.toJson(profile)).asJsonObject
        val icon = JsonObject()
        var imageBytes = 0
        when (profile.iconType) {
            Profile.ICON_TYPE_DEFAULT -> icon.addProperty("type", Profile.ICON_TYPE_DEFAULT)
            Profile.ICON_TYPE_EMOJI -> {
                require(ProfileValidation.isValidEmoji(profile.iconValue)) { "Invalid profile emoji" }
                icon.addProperty("type", Profile.ICON_TYPE_EMOJI)
                icon.addProperty("value", profile.iconValue)
            }
            Profile.ICON_TYPE_URL -> {
                require(ProfileValidation.isSafeAppearanceUrl(profile.iconValue)) { "Invalid profile icon URL" }
                icon.addProperty("type", Profile.ICON_TYPE_URL)
                icon.addProperty("url", profile.iconValue)
            }
            Profile.ICON_TYPE_IMAGE -> {
                require(ProfileValidation.isValidIconHash(profile.iconValue)) { "Invalid profile icon reference" }
                val storedBytes = ProfileIconManager.loadWebp(context, profile.iconValue)
                    ?: throw IllegalStateException("Profile image icon is missing or invalid")
                require(ProfileIconManager.isValidWebp(storedBytes)) {
                    "Profile image icon has an invalid WebP structure"
                }
                // Re-encode legacy images at the share boundary as well. Older stored
                // assets may be valid (up to 64 KiB) but still inflate animated QR frames.
                val bytes = normalizeIconForStorage(storedBytes)
                require(bytes.size <= SHARE_IMAGE_MAX_BYTES && ProfileIconManager.isValidWebp(bytes)) {
                    "Unable to reduce profile avatar to the 16 KiB share budget"
                }
                imageBytes = bytes.size
                icon.addProperty("type", Profile.ICON_TYPE_IMAGE)
                icon.addProperty("format", "webp")
                icon.addProperty("encoding", "base64")
                icon.addProperty("data", Base64.encodeToString(bytes, Base64.NO_WRAP))
            }
            else -> throw IllegalArgumentException("Unsupported profile icon type")
        }
        element.add("icon", icon)

        val background = JsonObject()
        when (profile.backgroundType) {
            Profile.BACKGROUND_TYPE_DEFAULT -> background.addProperty("type", Profile.BACKGROUND_TYPE_DEFAULT)
            Profile.BACKGROUND_TYPE_SOLID -> {
                background.addProperty("type", Profile.BACKGROUND_TYPE_SOLID)
                background.addProperty("color", profile.backgroundColor)
            }
            Profile.BACKGROUND_TYPE_GRADIENT -> {
                background.addProperty("type", Profile.BACKGROUND_TYPE_GRADIENT)
                background.addProperty("color", profile.backgroundColor)
                background.addProperty("colorEnd", profile.backgroundColorEnd)
                background.addProperty("angle", profile.backgroundGradientAngle.coerceIn(0, 360))
            }
            Profile.BACKGROUND_TYPE_URL -> {
                require(ProfileValidation.isSafeAppearanceUrl(profile.backgroundImageHash)) { "Invalid profile background URL" }
                background.addProperty("type", Profile.BACKGROUND_TYPE_URL)
                background.addProperty("url", profile.backgroundImageHash)
            }
            Profile.BACKGROUND_TYPE_IMAGE -> {
                require(ProfileValidation.isValidIconHash(profile.backgroundImageHash)) { "Invalid profile background reference" }
                val storedBytes = ProfileBackgroundManager.loadWebp(context, profile.backgroundImageHash)
                    ?: throw IllegalStateException("Profile background image is missing or invalid")
                require(ProfileBackgroundManager.isValidWebp(storedBytes)) {
                    "Profile background image has an invalid WebP structure"
                }
                // Keep the stored original untouched; only the portable share copy is reduced.
                val bytes = normalizeBackgroundForStorage(storedBytes, profile.backgroundFocusX, profile.backgroundFocusY)
                require(bytes.size <= SHARE_IMAGE_MAX_BYTES && ProfileBackgroundManager.isValidWebp(bytes)) {
                    "Unable to reduce profile background to the 16 KiB share budget"
                }
                imageBytes += bytes.size
                background.addProperty("format", "webp")
                background.addProperty("encoding", "base64")
                background.addProperty("data", Base64.encodeToString(bytes, Base64.NO_WRAP))
                background.addProperty("type", Profile.BACKGROUND_TYPE_IMAGE)
            }
            else -> throw IllegalArgumentException("Unsupported profile background type")
        }
        val exportedFocusX = if (profile.backgroundType == Profile.BACKGROUND_TYPE_IMAGE) 0.5f else profile.backgroundFocusX.coerceIn(0f, 1f)
        val exportedFocusY = if (profile.backgroundType == Profile.BACKGROUND_TYPE_IMAGE) 0.5f else profile.backgroundFocusY.coerceIn(0f, 1f)
        background.addProperty("focusX", exportedFocusX)
        background.addProperty("focusY", exportedFocusY)
        element.add("background", background)
        return element to imageBytes
    }

    /**
     * Parse either a single profile object, an array, or the common profiles/nodes/data
     * wrappers. All embedded images are validated before any profile is returned.
     */
    fun decodeProfiles(context: Context, json: String): List<Profile> {
        require(json.toByteArray(StandardCharsets.UTF_8).size <= MAX_TRANSFER_JSON_BYTES) { "Profile transfer is too large" }
        val root = JsonParser.parseString(json)
        val objects = extractProfiles(root)
        require(objects.size <= MAX_PROFILE_COUNT) { "Too many profiles in transfer" }

        data class Pending(val profile: Profile, val imageBytes: ByteArray?, val backgroundBytes: ByteArray?)
        var totalIconBytes = 0
        val pending = objects.map { source ->
            val objectCopy = source.deepCopy()
            val iconElement = objectCopy.remove("icon")
            val backgroundElement = objectCopy.remove("background")
            var imageBytes: ByteArray? = null
            var backgroundBytes: ByteArray? = null

            if (iconElement != null && !iconElement.isJsonNull) {
                require(iconElement.isJsonObject) { "Invalid profile icon object" }
                val icon = iconElement.asJsonObject
                when (icon.get("type")?.asString) {
                    Profile.ICON_TYPE_DEFAULT -> {
                        objectCopy.addProperty("iconType", Profile.ICON_TYPE_DEFAULT)
                        objectCopy.addProperty("iconValue", "")
                    }
                    Profile.ICON_TYPE_EMOJI -> {
                        val value = icon.get("value")?.asString.orEmpty()
                        require(ProfileValidation.isValidEmoji(value)) { "Invalid emoji in profile transfer" }
                        objectCopy.addProperty("iconType", Profile.ICON_TYPE_EMOJI)
                        objectCopy.addProperty("iconValue", value)
                    }
                    Profile.ICON_TYPE_URL -> {
                        val url = icon.get("url")?.asString.orEmpty()
                        require(ProfileValidation.isSafeAppearanceUrl(url)) { "Invalid profile icon URL" }
                        objectCopy.addProperty("iconType", Profile.ICON_TYPE_URL)
                        objectCopy.addProperty("iconValue", "")
                        objectCopy.addProperty("iconValue", url)
                    }
                    Profile.ICON_TYPE_IMAGE -> {
                        require(icon.get("format")?.asString == "webp") { "Unsupported profile icon format" }
                        require(icon.get("encoding")?.asString == "base64") { "Unsupported profile icon encoding" }
                        val encoded = icon.get("data")?.asString.orEmpty()
                        require(encoded.isNotEmpty() && encoded.length <= MAX_ENCODED_ICON_CHARS) {
                            "Profile icon data exceeds the legacy size limit"
                        }
                        val bytes = Base64.decode(encoded, Base64.DEFAULT)
                        require(ProfileIconManager.isDecodableWebp(bytes)) { "Invalid or undecodable WebP profile icon" }
                        totalIconBytes += bytes.size
                        require(totalIconBytes <= MAX_TOTAL_ICON_BYTES) { "Profile icons exceed the transfer budget" }
                        val normalized = normalizeIconForStorage(bytes)
                        require(normalized.size <= SHARE_IMAGE_MAX_BYTES && ProfileIconManager.isDecodableWebp(normalized)) {
                            "Unable to normalize imported profile icon to 16 KiB"
                        }
                        imageBytes = normalized
                        objectCopy.addProperty("iconType", Profile.ICON_TYPE_IMAGE)
                        // Filled with the content hash after the bytes are persisted.
                        objectCopy.addProperty("iconValue", "")
                    }
                    else -> throw IllegalArgumentException("Unsupported profile icon type")
                }
            } else {
                // A legacy JSON may carry metadata without embedded bytes. Emoji is portable;
                // a sender-local image hash is not, so keep it only if this device has the file.
                val type = objectCopy.get("iconType")?.asString ?: Profile.ICON_TYPE_DEFAULT
                val value = objectCopy.get("iconValue")?.asString.orEmpty()
                when (type) {
                    Profile.ICON_TYPE_EMOJI -> require(ProfileValidation.isValidEmoji(value)) {
                        "Invalid emoji metadata"
                    }
                    Profile.ICON_TYPE_URL -> {
                        val url = objectCopy.get("iconValue")?.asString.orEmpty()
                        if (!ProfileValidation.isSafeAppearanceUrl(url)) {
                            objectCopy.addProperty("iconType", Profile.ICON_TYPE_DEFAULT)
                            objectCopy.addProperty("iconValue", "")
                            objectCopy.addProperty("iconValue", "")
                        }
                    }
                    Profile.ICON_TYPE_IMAGE -> {
                        val storedBytes = ProfileIconManager.loadWebp(context, value)
                        if (storedBytes == null) {
                            objectCopy.addProperty("iconType", Profile.ICON_TYPE_DEFAULT)
                            objectCopy.addProperty("iconValue", "")
                        } else {
                            totalIconBytes += storedBytes.size
                            require(totalIconBytes <= MAX_TOTAL_ICON_BYTES) {
                                "Profile images exceed the transfer budget"
                            }
                            // Same-device legacy JSON can still reference an old local asset.
                            // Normalize it too, rather than preserving a >16 KiB resource.
                            imageBytes = normalizeIconForStorage(storedBytes)
                            objectCopy.addProperty("iconType", Profile.ICON_TYPE_IMAGE)
                            objectCopy.addProperty("iconValue", "")
                        }
                    }
                    Profile.ICON_TYPE_DEFAULT -> objectCopy.addProperty("iconValue", "")
                    else -> throw IllegalArgumentException("Unsupported profile icon type")
                }
            }

            if (backgroundElement != null && !backgroundElement.isJsonNull) {
                require(backgroundElement.isJsonObject) { "Invalid profile background object" }
                val background = backgroundElement.asJsonObject
                objectCopy.addProperty(
                    "backgroundFocusX",
                    background.get("focusX")?.asFloat?.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.5f
                )
                objectCopy.addProperty(
                    "backgroundFocusY",
                    background.get("focusY")?.asFloat?.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.5f
                )
                when (background.get("type")?.asString) {
                    Profile.BACKGROUND_TYPE_DEFAULT -> {
                        objectCopy.addProperty("backgroundType", Profile.BACKGROUND_TYPE_DEFAULT)
                        objectCopy.addProperty("backgroundImageHash", "")
                    }
                    Profile.BACKGROUND_TYPE_SOLID -> {
                        val color = background.get("color")?.asString.orEmpty()
                        require(Regex("^#[0-9a-fA-F]{6}$").matches(color)) { "Invalid background color" }
                        objectCopy.addProperty("backgroundType", Profile.BACKGROUND_TYPE_SOLID)
                        objectCopy.addProperty("backgroundColor", color)
                        objectCopy.addProperty("backgroundImageHash", "")
                    }
                    Profile.BACKGROUND_TYPE_GRADIENT -> {
                        val start = background.get("color")?.asString.orEmpty()
                        val end = background.get("colorEnd")?.asString.orEmpty()
                        require(Regex("^#[0-9a-fA-F]{6}$").matches(start) && Regex("^#[0-9a-fA-F]{6}$").matches(end)) { "Invalid gradient colors" }
                        objectCopy.addProperty("backgroundType", Profile.BACKGROUND_TYPE_GRADIENT)
                        objectCopy.addProperty("backgroundColor", start)
                        objectCopy.addProperty("backgroundColorEnd", end)
                        objectCopy.addProperty("backgroundGradientAngle", background.get("angle")?.asInt?.coerceIn(0, 360) ?: 135)
                        objectCopy.addProperty("backgroundImageHash", "")
                    }
                    Profile.BACKGROUND_TYPE_URL -> {
                        val url = background.get("url")?.asString.orEmpty()
                        require(ProfileValidation.isSafeAppearanceUrl(url)) { "Invalid profile background URL" }
                        objectCopy.addProperty("backgroundType", Profile.BACKGROUND_TYPE_URL)
                        objectCopy.addProperty("backgroundImageHash", "")
                        objectCopy.addProperty("backgroundImageHash", url)
                    }
                    Profile.BACKGROUND_TYPE_IMAGE -> {
                        require(background.get("format")?.asString == "webp" && background.get("encoding")?.asString == "base64") { "Unsupported background image format" }
                        val encoded = background.get("data")?.asString.orEmpty()
                        require(encoded.isNotEmpty() && encoded.length <= MAX_ENCODED_BACKGROUND_CHARS) { "Profile background exceeds the legacy size limit" }
                        val bytes = Base64.decode(encoded, Base64.DEFAULT)
                        require(ProfileBackgroundManager.isDecodableWebp(bytes)) { "Invalid profile background WebP" }
                        totalIconBytes += bytes.size
                        require(totalIconBytes <= MAX_TOTAL_ICON_BYTES) { "Profile images exceed the transfer budget" }
                        val focusX = background.get("focusX")?.asFloat?.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.5f
                        val focusY = background.get("focusY")?.asFloat?.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.5f
                        val normalized = normalizeBackgroundForStorage(bytes, focusX, focusY)
                        require(normalized.size <= SHARE_IMAGE_MAX_BYTES && ProfileBackgroundManager.isDecodableWebp(normalized)) {
                            "Unable to normalize imported profile background to 16 KiB"
                        }
                        backgroundBytes = normalized
                        // The focal point has been baked into the 16:9 pixels; avoid a second crop.
                        objectCopy.addProperty("backgroundFocusX", 0.5f)
                        objectCopy.addProperty("backgroundFocusY", 0.5f)
                        objectCopy.addProperty("backgroundType", Profile.BACKGROUND_TYPE_IMAGE)
                        objectCopy.addProperty("backgroundImageHash", "")
                    }
                    else -> throw IllegalArgumentException("Unsupported profile background type")
                }
            } else {
                // Old JSON may contain metadata but no portable image payload. A sender-local
                // content hash is meaningful only when the corresponding resource exists here.
                val type = objectCopy.get("backgroundType")?.asString ?: Profile.BACKGROUND_TYPE_DEFAULT
                val start = objectCopy.get("backgroundColor")?.asString ?: "#263449"
                val end = objectCopy.get("backgroundColorEnd")?.asString ?: "#111827"
                require(Regex("^#[0-9a-fA-F]{6}$").matches(start) && Regex("^#[0-9a-fA-F]{6}$").matches(end)) {
                    "Invalid background color metadata"
                }
                when (type) {
                    Profile.BACKGROUND_TYPE_DEFAULT -> objectCopy.addProperty("backgroundImageHash", "")
                    Profile.BACKGROUND_TYPE_SOLID -> Unit
                    Profile.BACKGROUND_TYPE_GRADIENT -> objectCopy.addProperty(
                        "backgroundGradientAngle",
                        objectCopy.get("backgroundGradientAngle")?.asInt?.coerceIn(0, 360) ?: 135
                    )
                    Profile.BACKGROUND_TYPE_URL -> {
                        val url = objectCopy.get("backgroundImageHash")?.asString.orEmpty()
                        if (!ProfileValidation.isSafeAppearanceUrl(url)) {
                            objectCopy.addProperty("backgroundType", Profile.BACKGROUND_TYPE_DEFAULT)
                            objectCopy.addProperty("backgroundImageHash", "")
                            objectCopy.addProperty("backgroundImageHash", "")
                        }
                    }
                    Profile.BACKGROUND_TYPE_IMAGE -> {
                        val hash = objectCopy.get("backgroundImageHash")?.asString.orEmpty()
                        val storedBytes = ProfileBackgroundManager.loadWebp(context, hash)
                        if (storedBytes == null) {
                            objectCopy.addProperty("backgroundType", Profile.BACKGROUND_TYPE_DEFAULT)
                            objectCopy.addProperty("backgroundImageHash", "")
                        } else {
                            totalIconBytes += storedBytes.size
                            require(totalIconBytes <= MAX_TOTAL_ICON_BYTES) {
                                "Profile images exceed the transfer budget"
                            }
                            val focusX = objectCopy.get("backgroundFocusX")?.asFloat
                                ?.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.5f
                            val focusY = objectCopy.get("backgroundFocusY")?.asFloat
                                ?.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.5f
                            backgroundBytes = normalizeBackgroundForStorage(storedBytes, focusX, focusY)
                            objectCopy.addProperty("backgroundType", Profile.BACKGROUND_TYPE_IMAGE)
                            objectCopy.addProperty("backgroundImageHash", "")
                            objectCopy.addProperty("backgroundFocusX", 0.5f)
                            objectCopy.addProperty("backgroundFocusY", 0.5f)
                        }
                    }
                    else -> throw IllegalArgumentException("Unsupported profile background type")
                }
            }

            Pending(gson.fromJson(objectCopy, Profile::class.java), imageBytes, backgroundBytes)
        }

        return pending.map { item ->
            val bytes = item.imageBytes
            val withIcon = if (bytes == null) item.profile else item.profile.copy(
                iconType = Profile.ICON_TYPE_IMAGE,
                iconValue = ProfileIconManager.saveWebp(context, bytes)
            )
            val background = item.backgroundBytes
            if (background == null) withIcon else withIcon.copy(
                backgroundType = Profile.BACKGROUND_TYPE_IMAGE,
                backgroundImageHash = ProfileBackgroundManager.saveWebp(context, background)
            )
        }
    }

    private fun extractProfiles(root: JsonElement): List<JsonObject> {
        val payload = if (root.isJsonObject) {
            val obj = root.asJsonObject
            when {
                obj.has("profiles") -> obj.get("profiles")
                obj.has("nodes") -> obj.get("nodes")
                obj.has("data") -> obj.get("data")
                else -> root
            }
        } else root

        return when {
            payload.isJsonArray -> payload.asJsonArray.map {
                require(it.isJsonObject) { "Profile entry must be an object" }
                it.asJsonObject
            }
            payload.isJsonObject -> listOf(payload.asJsonObject)
            else -> throw IllegalArgumentException("Unsupported profile transfer JSON")
        }
    }
}
