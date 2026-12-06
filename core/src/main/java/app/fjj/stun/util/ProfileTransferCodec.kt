package app.fjj.stun.util

import android.content.Context
import android.util.Base64
import app.fjj.stun.repo.Profile
import app.fjj.stun.repo.ProfileIconManager
import app.fjj.stun.repo.ProfileValidation
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.nio.charset.StandardCharsets

/**
 * Converts profile icon references to portable share data and restores them on import.
 *
 * The normal Profile JSON fields remain intact for older clients. The additional
 * "icon" object is ignored by older Gson models, while new clients use it to restore
 * the actual image bytes rather than a sender-local file/hash reference.
 */
object ProfileTransferCodec {
    const val MAX_TRANSFER_JSON_BYTES = 4 * 1024 * 1024
    const val MAX_PROFILE_COUNT = 500
    const val MAX_TOTAL_ICON_BYTES = 2 * 1024 * 1024
    private const val MAX_ENCODED_ICON_CHARS = ((ProfileIconManager.MAX_IMAGE_BYTES + 2) / 3) * 4
    private val gson = Gson()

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
            Profile.ICON_TYPE_IMAGE -> {
                require(ProfileValidation.isValidIconHash(profile.iconValue)) { "Invalid profile icon reference" }
                val bytes = ProfileIconManager.loadWebp(context, profile.iconValue)
                    ?: throw IllegalStateException("Profile image icon is missing or invalid")
                require(ProfileIconManager.isValidWebp(bytes)) {
                    "Profile image icon has an invalid WebP structure"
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

        data class Pending(val profile: Profile, val imageBytes: ByteArray?)
        var totalIconBytes = 0
        val pending = objects.map { source ->
            val objectCopy = source.deepCopy()
            val iconElement = objectCopy.remove("icon")
            var imageBytes: ByteArray? = null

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
                    Profile.ICON_TYPE_IMAGE -> {
                        require(icon.get("format")?.asString == "webp") { "Unsupported profile icon format" }
                        require(icon.get("encoding")?.asString == "base64") { "Unsupported profile icon encoding" }
                        val encoded = icon.get("data")?.asString.orEmpty()
                        require(encoded.isNotEmpty() && encoded.length <= MAX_ENCODED_ICON_CHARS) {
                            "Profile icon data exceeds the size limit"
                        }
                        val bytes = Base64.decode(encoded, Base64.DEFAULT)
                        require(ProfileIconManager.isDecodableWebp(bytes)) { "Invalid or undecodable WebP profile icon" }
                        totalIconBytes += bytes.size
                        require(totalIconBytes <= MAX_TOTAL_ICON_BYTES) { "Profile icons exceed the transfer budget" }
                        imageBytes = bytes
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
                    Profile.ICON_TYPE_IMAGE -> if (ProfileIconManager.loadWebp(context, value) == null) {
                        objectCopy.addProperty("iconType", Profile.ICON_TYPE_DEFAULT)
                        objectCopy.addProperty("iconValue", "")
                    }
                    Profile.ICON_TYPE_DEFAULT -> objectCopy.addProperty("iconValue", "")
                    else -> throw IllegalArgumentException("Unsupported profile icon type")
                }
            }

            Pending(gson.fromJson(objectCopy, Profile::class.java), imageBytes)
        }

        return pending.map { item ->
            val bytes = item.imageBytes
            if (bytes == null) item.profile
            else item.profile.copy(
                iconType = Profile.ICON_TYPE_IMAGE,
                iconValue = ProfileIconManager.saveWebp(context, bytes)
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
