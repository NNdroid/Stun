package app.fjj.stun.ui

import android.net.Uri
import android.util.Base64
import app.fjj.stun.util.ShareCryptoUtils
import org.json.JSONArray
import org.json.JSONObject

/**
 * Versioned, bounded WebDAV configuration transfer envelope.
 *
 * Secret-bearing payloads are AES-GCM encrypted by ShareCryptoUtils. The transfer
 * password is deliberately kept outside the QR payload and must be communicated
 * through a separate channel. Public payloads never serialize password or backup PIN.
 */
internal object WebDavConfigQrCodec {
    private const val PREFIX = "stun://webdav/v1/"
    private const val MAX_QR_CHARS = 24_000
    private const val MAX_FIELD_LENGTH = 4096

    data class Config(
        val url: String,
        val user: String,
        val pass: String?,
        val pin: String?,
        val prefix: String,
        val intervalHours: Long,
        val autoBackup: Boolean,
        val syncMode: String,
        val sections: Set<String>,
    ) {
        val hasSecrets: Boolean get() = pass != null && pin != null
    }

    fun isEncrypted(payload: String): Boolean =
        payload.trim().startsWith(PREFIX + "e/")

    fun encode(config: Config, includeSecrets: Boolean, transferPassword: String?): String {
        validateForExport(config)
        val json = JSONObject()
            .put("schema", "stun.webdav.config")
            .put("version", 1)
            .put("url", config.url.trim())
            .put("user", config.user)
            .put("prefix", config.prefix)
            .put("intervalHours", config.intervalHours)
            .put("autoBackup", config.autoBackup)
            .put("syncMode", config.syncMode)
            .put("sections", JSONArray(config.sections.sorted()))

        if (includeSecrets) {
            require(!transferPassword.isNullOrBlank() && transferPassword.length >= 8) {
                "Transfer password must contain at least 8 characters"
            }
            json.put("pass", config.pass.orEmpty())
            json.put("pin", config.pin.orEmpty())
            val encrypted = ShareCryptoUtils.encrypt(json.toString(), transferPassword, ShareCryptoUtils.ITERATIONS_BACKUP)
            return PREFIX + "e/" + encrypted
        }

        val encoded = Base64.encodeToString(
            json.toString().toByteArray(Charsets.UTF_8),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
        )
        return PREFIX + "p/" + encoded
    }

    fun decode(payload: String, transferPassword: String?, knownSections: Set<String>): Config {
        val clean = payload.trim()
        require(clean.length <= MAX_QR_CHARS) { "QR payload is too large" }
        val jsonText = when {
            clean.startsWith(PREFIX + "e/") -> {
                require(!transferPassword.isNullOrBlank()) { "Transfer password required" }
                ShareCryptoUtils.decrypt(clean.removePrefix(PREFIX + "e/"), transferPassword)
                    ?: throw IllegalArgumentException("Unable to decrypt QR payload")
            }
            clean.startsWith(PREFIX + "p/") -> {
                val bytes = Base64.decode(
                    clean.removePrefix(PREFIX + "p/"),
                    Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
                )
                require(bytes.size <= 16 * 1024) { "QR payload is too large" }
                String(bytes, Charsets.UTF_8)
            }
            else -> throw IllegalArgumentException("Unsupported WebDAV QR format")
        }
        require(jsonText.toByteArray(Charsets.UTF_8).size <= 16 * 1024) { "Configuration is too large" }
        val json = JSONObject(jsonText)
        require(json.optString("schema") == "stun.webdav.config") { "Unknown configuration schema" }
        require(json.optInt("version", -1) == 1) { "Unsupported configuration version" }

        val url = boundedString(json, "url", required = true)
        val uri = Uri.parse(url)
        require(uri.scheme.equals("https", true) || uri.scheme.equals("http", true)) { "Unsupported WebDAV URL scheme" }
        require(!uri.host.isNullOrBlank()) { "WebDAV URL must include a host" }
        require(uri.userInfo.isNullOrEmpty() && uri.query.isNullOrEmpty() && uri.fragment.isNullOrEmpty()) { "Credentials and tokens must not be embedded in the WebDAV URL" }

        val mode = json.optString("syncMode", "upload")
        require(mode in setOf("upload", "download", "both")) { "Invalid sync mode" }
        val interval = json.optLong("intervalHours", 24L)
        require(interval in 1L..720L) { "Invalid backup interval" }

        val sectionsJson = json.optJSONArray("sections") ?: JSONArray()
        require(sectionsJson.length() <= 64) { "Too many sync sections" }
        val sections = buildSet {
            for (index in 0 until sectionsJson.length()) {
                val id = sectionsJson.optString(index)
                if (id in knownSections) add(id)
            }
        }
        val encrypted = clean.startsWith(PREFIX + "e/")
        return Config(
            url = url,
            user = boundedString(json, "user"),
            pass = if (encrypted) boundedString(json, "pass") else null,
            pin = if (encrypted) boundedString(json, "pin") else null,
            prefix = boundedString(json, "prefix"),
            intervalHours = interval,
            autoBackup = json.optBoolean("autoBackup", false),
            syncMode = mode,
            sections = sections,
        )
    }

    private fun boundedString(json: JSONObject, key: String, required: Boolean = false): String {
        val value = json.optString(key, "")
        require(!required || value.isNotBlank()) { "Missing $key" }
        require(value.length <= MAX_FIELD_LENGTH) { "Field $key is too long" }
        return value
    }

    private fun validateForExport(config: Config) {
        val uri = Uri.parse(config.url.trim())
        require(uri.scheme.equals("https", true) || uri.scheme.equals("http", true))
        require(!uri.host.isNullOrBlank())
        require(uri.userInfo.isNullOrEmpty() && uri.query.isNullOrEmpty() && uri.fragment.isNullOrEmpty())
        require(config.intervalHours in 1L..720L)
        require(config.syncMode in setOf("upload", "download", "both"))
        require(config.url.length <= MAX_FIELD_LENGTH && config.user.length <= MAX_FIELD_LENGTH)
        require(config.pass.orEmpty().length <= MAX_FIELD_LENGTH && config.pin.orEmpty().length <= MAX_FIELD_LENGTH)
        require(config.prefix.length <= 24)
    }
}
