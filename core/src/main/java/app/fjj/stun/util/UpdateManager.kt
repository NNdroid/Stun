package app.fjj.stun.util

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import java.security.MessageDigest
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Shared update metadata and release selection for every Stun Android form factor.
 *
 * This class owns release metadata and verified APK download. The durable WorkManager worker
 * owns the download-to-PackageInstaller-session handoff; Android retains the final user confirmation.
 */
object UpdateManager {
    const val RELEASES_URL = "https://github.com/NNdroid/Stun/releases"
    private const val LATEST_API_URL = "https://api.github.com/repos/NNdroid/Stun/releases/latest"
    private const val CACHE_TTL_MS = 6 * 60 * 60 * 1000L
    private const val MAX_APK_SIZE_BYTES = 250L * 1024L * 1024L
    private const val MAX_REDIRECTS = 5
    private const val PREFS = "release_update_checker"

    enum class Product(val assetPrefix: String) {
        APP("app"),
        TV("tv"),
        CAR("car"),
        WEAR("wear"),
        XR("xr"),
    }

    data class Asset(
        val name: String,
        val downloadUrl: String,
        val sizeBytes: Long,
        val contentType: String,
        val sha256: String? = null,
    )

    data class Release(
        val tagName: String,
        val title: String,
        val notes: String,
        val pageUrl: String,
        val publishedAt: String,
        val prerelease: Boolean,
        val assets: List<Asset>,
    )

    data class Result(
        val release: Release,
        val updateAvailable: Boolean?,
        val selectedAsset: Asset?,
        val fromCache: Boolean = false,
    )

    /** Product selection is explicit when supplied, otherwise inferred from Android features. */
    fun detectProduct(context: Context): Product =
        if (context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)) Product.TV else Product.APP

    /** Select the exact product/ABI APK; only fall back to that product's universal APK. */
    fun selectApk(release: Release, product: Product, supportedAbis: List<String> = Build.SUPPORTED_ABIS.toList()): Asset? {
        val apkAssets = release.assets.filter {
            it.contentType == "application/vnd.android.package-archive" ||
                it.name.endsWith(".apk", ignoreCase = true)
        }
        for (abi in supportedAbis) {
            apkAssets.firstOrNull { it.name == "${product.assetPrefix}-${abi}-release.apk" }?.let { return it }
        }
        return apkAssets.firstOrNull { it.name == "${product.assetPrefix}-universal-release.apk" }
    }

    /**
     * Downloads a selected Release APK into app cache and verifies GitHub's SHA-256 digest
     * when the Release API provides one. Call from a worker thread.
     *
     * Redirects are followed manually and restricted to GitHub's release asset hosts.
     * The destination is an app-private cache file, never a shared/public path.
     */
    @Throws(Exception::class)
    fun downloadApk(
        context: Context,
        asset: Asset,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): File {
        require(asset.name.matches(Regex("[A-Za-z0-9._-]+\\.apk", RegexOption.IGNORE_CASE))) {
            "Invalid APK asset name"
        }
        require(asset.downloadUrl.startsWith("https://github.com/NNdroid/Stun/releases/download/")) {
            "Untrusted APK download URL"
        }
        require(asset.sizeBytes in 1..MAX_APK_SIZE_BYTES) { "Invalid APK size" }

        // Keep a completed APK available across process death and cache eviction until
        // PackageInstaller has consumed it. noBackupFilesDir is private and not user-visible.
        val directory = File(context.noBackupFilesDir, "updates").apply { mkdirs() }
        val destination = File(directory, asset.name)
        val temporary = File(directory, "${asset.name}.download")
        var currentUrl = URI(asset.downloadUrl).toURL()
        var connection: HttpURLConnection? = null
        try {
            var responseCode = -1
            var redirects = 0
            while (true) {
                require(isAllowedDownloadHost(currentUrl.host)) { "Untrusted redirect host" }
                connection = (currentUrl.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", "Stun-Android-UpdateManager")
                    setRequestProperty("Accept", "application/vnd.android.package-archive")
                }
                responseCode = connection!!.responseCode
                if (responseCode in 200..299) break
                if (responseCode in 300..399) {
                    val location = connection!!.getHeaderField("Location")
                        ?: throw IllegalStateException("Missing redirect location")
                    if (redirects >= MAX_REDIRECTS) throw IllegalStateException("Too many redirects")
                    currentUrl = URI(currentUrl.toString()).resolve(location).toURL()
                    connection!!.disconnect()
                    connection = null
                    redirects++
                } else {
                    if (responseCode in 500..599) throw java.io.IOException("APK download HTTP $responseCode")
                    throw IllegalStateException("APK download HTTP $responseCode")
                }
            }
            val response = connection ?: throw IllegalStateException("APK download did not connect")
            require(responseCode in 200..299 && isAllowedDownloadHost(response.url.host)) {
                "APK download ended at an untrusted host"
            }
            val responseLength = response.getHeaderFieldLong("Content-Length", -1L)
            if (responseLength > 0) require(responseLength <= MAX_APK_SIZE_BYTES) { "APK exceeds size limit" }
            val total = asset.sizeBytes.takeIf { it > 0 } ?: responseLength
            val digest = MessageDigest.getInstance("SHA-256")
            var downloaded = 0L
            response.inputStream.use { input ->
                FileOutputStream(temporary).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        downloaded += count
                        require(downloaded <= MAX_APK_SIZE_BYTES) { "APK exceeds size limit" }
                        output.write(buffer, 0, count)
                        digest.update(buffer, 0, count)
                        onProgress(downloaded, total)
                    }
                    output.fd.sync()
                }
            }
            require(downloaded > 0L) { "Downloaded APK is empty" }
            if (asset.sizeBytes > 0) require(downloaded == asset.sizeBytes) { "APK size mismatch" }
            asset.sha256?.let { expected ->
                val actual = digest.digest().joinToString("") { "%02x".format(it) }
                require(actual.equals(expected, ignoreCase = true)) { "APK SHA-256 mismatch" }
            }
            if (destination.exists()) destination.delete()
            check(temporary.renameTo(destination)) { "Unable to finalize APK download" }
            return destination
        } catch (error: Exception) {
            temporary.delete()
            throw error
        } finally {
            connection?.disconnect()
        }
    }

    private fun isAllowedDownloadHost(host: String?): Boolean =
        host == "github.com" ||
            host == "release-assets.githubusercontent.com" ||
            host == "objects.githubusercontent.com"

    private data class ParsedVersion(val scheme: String, val parts: List<Long>)

    /** Supports CI tags and semantic versions; mixed schemes are never guessed. */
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
    fun check(
        context: Context,
        currentVersion: String,
        forceNetwork: Boolean = false,
        product: Product = detectProduct(context),
        supportedAbis: List<String> = Build.SUPPORTED_ABIS.toList(),
    ): Result {
        val preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val cachedJson = preferences.getString("latest_release_json", null)
        val lastSuccessAt = preferences.getLong("last_success_at", 0L)
        if (!forceNetwork && cachedJson != null &&
            System.currentTimeMillis() - lastSuccessAt < CACHE_TTL_MS
        ) {
            return parseRelease(cachedJson, currentVersion, product, supportedAbis, fromCache = true)
        }
        return try {
            val connection = URL(LATEST_API_URL).openConnection() as HttpURLConnection
            val json = try {
                connection.requestMethod = "GET"
                connection.connectTimeout = 10_000
                connection.readTimeout = 10_000
                connection.instanceFollowRedirects = false
                connection.setRequestProperty("Accept", "application/vnd.github+json")
                connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                connection.setRequestProperty("User-Agent", "Stun-Android-UpdateManager")
                val code = connection.responseCode
                if (code !in 200..299) throw IllegalStateException("GitHub API HTTP $code")
                connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } finally {
                connection.disconnect()
            }
            val result = parseRelease(json, currentVersion, product, supportedAbis, fromCache = false)
            preferences.edit()
                .putString("latest_release_json", json)
                .putLong("last_success_at", System.currentTimeMillis())
                .apply()
            result
        } catch (error: Exception) {
            val cached = cachedJson ?: throw error
            runCatching {
                parseRelease(cached, currentVersion, product, supportedAbis, fromCache = true)
            }.getOrElse { throw error }
        }
    }

    private fun parseRelease(
        json: String,
        currentVersion: String,
        product: Product,
        supportedAbis: List<String>,
        fromCache: Boolean,
    ): Result {
        val root = JSONObject(json)
        val tag = root.getString("tag_name")
        val page = root.optString("html_url")
            .takeIf { it.startsWith("https://github.com/NNdroid/Stun/releases/") }
            ?: RELEASES_URL
        val assetsJson = root.optJSONArray("assets")
        val assets = buildList {
            if (assetsJson != null) {
                for (index in 0 until assetsJson.length()) {
                    val item = assetsJson.optJSONObject(index) ?: continue
                    val name = item.optString("name")
                    val url = item.optString("browser_download_url")
                    if (name.isBlank() || !url.startsWith("https://github.com/NNdroid/Stun/releases/download/")) continue
                    add(
                        Asset(
                            name = name,
                            downloadUrl = url,
                            sizeBytes = item.optLong("size", 0L).coerceAtLeast(0L),
                            contentType = item.optString("content_type"),
                            sha256 = item.optString("digest")
                                .takeIf { it.startsWith("sha256:", ignoreCase = true) }
                                ?.substringAfter(':')
                                ?.takeIf { it.matches(Regex("[0-9a-fA-F]{64}")) },
                        ),
                    )
                }
            }
        }
        val release = Release(
            tagName = tag,
            title = root.optString("name").ifBlank { tag },
            notes = root.optString("body"),
            pageUrl = page,
            publishedAt = root.optString("published_at"),
            prerelease = root.optBoolean("prerelease", false),
            assets = assets,
        )
        return Result(
            release = release,
            updateAvailable = isNewerRelease(currentVersion, tag),
            selectedAsset = selectApk(release, product, supportedAbis),
            fromCache = fromCache,
        )
    }
}
