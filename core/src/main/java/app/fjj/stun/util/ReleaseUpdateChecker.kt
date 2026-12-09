package app.fjj.stun.util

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
    )

    /**
     * Stun's CI release versions are v1.0.YYYYMMDD.commitCount-shortHash.
     * Local/dev versions (currently 1.12) are intentionally incomparable rather than
     * being guessed from unrelated version-name components.
     */
    fun isNewerRelease(currentVersion: String, releaseTag: String): Boolean? {
        val current = parseCiVersion(currentVersion) ?: return null
        val latest = parseCiVersion(releaseTag) ?: return null
        for (i in current.indices) {
            if (latest[i] != current[i]) return latest[i] > current[i]
        }
        return false
    }

    private fun parseCiVersion(value: String): List<Long>? {
        val match = Regex("^v?1\\.0\\.(\\d{8})\\.(\\d+)-[0-9a-fA-F]{7,}$")
            .matchEntire(value.trim()) ?: return null
        return listOf(1L, 0L, match.groupValues[1].toLongOrNull() ?: return null,
            match.groupValues[2].toLongOrNull() ?: return null)
    }

    @Throws(Exception::class)
    fun check(currentVersion: String): Result {
        val connection = URL(LATEST_API_URL).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            connection.setRequestProperty("User-Agent", "Stun-Android-UpdateChecker")
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("GitHub API HTTP $code")
            val json = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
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
            return Result(release, isNewerRelease(currentVersion, tag))
        } finally {
            connection.disconnect()
        }
    }
}
