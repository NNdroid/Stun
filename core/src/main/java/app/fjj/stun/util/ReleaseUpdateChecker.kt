package app.fjj.stun.util

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Reads the latest stable GitHub Release. A network failure is returned to the caller and
 * must never block normal app startup or tunnel operation.
 */
object ReleaseUpdateChecker {
    const val RELEASES_URL = "https://github.com/NNdroid/Stun/releases"
    private const val LATEST_API_URL = "https://api.github.com/repos/NNdroid/Stun/releases/latest"
    private const val CACHE_TTL_MS = 6 * 60 * 60 * 1000L

    data class Release(
        val tagName: String,
        val title: String,
        val notes: String,
        val pageUrl: String,
        val publishedAt: String,
    )

    data class Result(
        val release: Release,
        val updateAvailable: Boolean?,
        val fromCache: Boolean = false,
    )

    private data class ParsedVersion(val scheme: String, val parts: List<Long>)

    /**
     * Supports CI-generated tags and manually supplied semantic versions.
     * Mixed schemes are deliberately incomparable.
     */
    fun isNewerRelease(currentVersion: String, releaseTag: String): Boolean? {
        val current = parseVersion(currentVersion) ?: return null
        val latest = parseVersion(releaseTag) ?: return null
        if (current.scheme != latest.scheme) return null
        for (i in current.parts.indices) {
            if (latest.parts[i] != current.parts[i]) return latest.parts[i] > current.parts[i]
        }
        return false
    }

    private fun parseVersion(value: String): ParsedVersion? {
        val normalized = value.trim()
        val ci = Regex("^v?1\\.0\\.(\\d{8})\\.(\\d+)-[0-9a-fA-F]{7,}$")
            .matchEntire(normalized)
        if (ci != null) {
            return ParsedVersion(
                "ci",
                listOf(
                    ci.groupValues[1].toLongOrNull() ?: return null,
                    ci.groupValues[2].toLongOrNull() ?: return null,
                ),
            )
        }

        // Local debug/release suffixes do not change the underlying app version.
        val semantic = Regex(
            "^v?(\\d+)\\.(\\d+)(?:\\.(\\d+))?(?:-(?:debug|release)\\+[0-9a-fA-F]+)?$",
        ).matchEntire(normalized) ?: return null
        return ParsedVersion(
            "semver",
            listOf(
                semantic.groupValues[1].toLongOrNull() ?: return null,
                semantic.groupValues[2].toLongOrNull() ?: return null,
                semantic.groupValues[3].ifEmpty { "0" }.toLongOrNull() ?: return null,
            ),
        )
    }

    @Throws(Exception::class)
    fun check(context: Context, currentVersion: String, forceNetwork: Boolean = false): Result {
        val preferences = context.getSharedPreferences("release_update_checker", Context.MODE_PRIVATE)
        val cachedJson = preferences.getString("latest_release_json", null)
        val lastSuccessAt = preferences.getLong("last_success_at", 0L)
        if (!forceNetwork && cachedJson != null && System.currentTimeMillis() - lastSuccessAt < CACHE_TTL_MS) {
            return parseRelease(cachedJson, currentVersion, fromCache = true)
        }
        return try {
            val connection = URL(LATEST_API_URL).openConnection() as HttpURLConnection
            val json = try {
                connection.requestMethod = "GET"
                connection.connectTimeout = 10_000
                connection.readTimeout = 10_000
                connection.setRequestProperty("Accept", "application/vnd.github+json")
                connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                connection.setRequestProperty("User-Agent", "Stun-Android-UpdateChecker")
                val code = connection.responseCode
                if (code !in 200..299) throw IllegalStateException("GitHub API HTTP $code")
                connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } finally {
                connection.disconnect()
            }
            val result = parseRelease(json, currentVersion, fromCache = false)
            preferences.edit()
                .putString("latest_release_json", json)
                .putLong("last_success_at", System.currentTimeMillis())
                .apply()
            result
        } catch (error: Exception) {
            val cached = cachedJson ?: throw error
            runCatching { parseRelease(cached, currentVersion, fromCache = true) }.getOrElse { throw error }
        }
    }

    private fun parseRelease(json: String, currentVersion: String, fromCache: Boolean): Result {
        val releaseJson = JSONObject(json)
        val tag = releaseJson.getString("tag_name")
        val page = releaseJson.optString("html_url").takeIf { it.startsWith("https://github.com/") }
            ?: RELEASES_URL
        val release = Release(
            tagName = tag,
            title = releaseJson.optString("name").ifBlank { tag },
            notes = releaseJson.optString("body"),
            pageUrl = page,
            publishedAt = releaseJson.optString("published_at"),
        )
        return Result(release, isNewerRelease(currentVersion, tag), fromCache)
    }
}
