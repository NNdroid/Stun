package app.fjj.stun.repo

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Base64
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.Request
import okhttp3.Dns
import java.util.concurrent.TimeUnit
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.URI
import java.security.MessageDigest
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap

/**
 * Subscription-level appearance metadata and bounded image cache.
 *
 * Subscription appearance is deliberately separate from Profile's per-node appearance.
 * The subscription payload is untrusted: remote images are HTTPS-only, redirects are
 * disabled, DNS results must be globally routable, and both encoded and decoded images
 * pass the existing content-addressed WebP import/size validators.
 */
object SubscriptionAppearanceManager {
    private const val PREFS = "subscription_appearance_v1"
    private const val MAX_CONFIG_CHARS = 1536 * 1024
    private const val MAX_SOURCE_BYTES = 512 * 1024
    private val hexColor = Regex("^#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?$")
    private data class CachedAppearance(
        val baseJson: String?,
        val localJson: String?,
        val value: Appearance?
    )
    private val appearanceCache = ConcurrentHashMap<String, CachedAppearance>()
    private val resolvedUrlHashes = ConcurrentHashMap<String, String>()
    private val inFlightLoads = ConcurrentHashMap<String, CompletableFuture<Bitmap?>>()
    private val failedCooldownUntil = ConcurrentHashMap<String, Long>()
    private const val FAILED_COOLDOWN_MS = 60_000L
    private val imageHashPattern = Regex("^[0-9a-f]{64}$")

    /**
     * Subscription icons share ProfileIconManager's content-addressed directory with node icons.
     * Include their persisted cache references when the profile collector sweeps orphaned files.
     */
    internal fun referencedIconHashes(context: Context, profileUrls: Set<String> = emptySet()): Set<String> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val subIds = prefs.all.keys.mapNotNull { key ->
            when {
                key.startsWith("config:") -> key.removePrefix("config:")
                key.startsWith("override:") -> key.removePrefix("override:")
                else -> null
            }
        }.filter { it.isNotBlank() }.toSet()

        // Resolve references from the current effective configuration rather than every historical
        // image cache entry. Removed/replaced subscription images can then become collectible.
        return subIds.mapNotNull { subId ->
            val effective = mergeAppearance(
                parse(prefs.getString("config:$subId", null)),
                parse(prefs.getString("override:$subId", null))
            )
            val source = effective?.icon ?: return@mapNotNull null
            val identity = if (source.url.isNotBlank()) source.url else source.data
            if (identity.isBlank()) return@mapNotNull null
            val cacheKey = "image:icon:" + sha256(identity.toByteArray())
            prefs.getString(cacheKey, null)?.takeIf { imageHashPattern.matches(it) }
        }.toSet() + profileUrls.mapNotNull { url ->
            val key = "image:icon:" + sha256(url.toByteArray())
            prefs.getString(key, null)?.takeIf(imageHashPattern::matches)
        }.toSet()
    }

    /**
     * Backgrounds use a separate content-addressed directory from node/subscription icons.
     * Keep active subscription background cache entries alive during profile asset collection.
     */
    internal fun referencedBackgroundHashes(context: Context, profileUrls: Set<String> = emptySet()): Set<String> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val subIds = prefs.all.keys.mapNotNull { key ->
            when {
                key.startsWith("config:") -> key.removePrefix("config:")
                key.startsWith("override:") -> key.removePrefix("override:")
                else -> null
            }
        }.filter { it.isNotBlank() }.toSet()

        return subIds.mapNotNull { subId ->
            val effective = mergeAppearance(
                parse(prefs.getString("config:$subId", null)),
                parse(prefs.getString("override:$subId", null))
            )
            val source = effective?.background ?: return@mapNotNull null
            val identity = if (source.url.isNotBlank()) source.url else source.data
            if (identity.isBlank()) return@mapNotNull null
            val cacheKey = "image:background:" + sha256(identity.toByteArray())
            prefs.getString(cacheKey, null)?.takeIf { imageHashPattern.matches(it) }
        }.toSet() + profileUrls.mapNotNull { url ->
            val key = "image:background:" + sha256(url.toByteArray())
            prefs.getString(key, null)?.takeIf(imageHashPattern::matches)
        }.toSet()
    }

    data class ImageSource(
        val url: String = "",
        val data: String = "",
        val format: String = ""
    ) {
        val isEmpty: Boolean get() = url.isBlank() && data.isBlank()
    }

    data class Appearance(
        val background: ImageSource? = null,
        val icon: ImageSource? = null,
        val backgroundColor: String = "",
        val gradientStart: String = "",
        val gradientEnd: String = "",
        val gradientAngle: Int = 0,
        val focusX: Float? = null,
        val focusY: Float? = null
    )

    /** Parse a bounded JSON appearance object; unknown fields are intentionally ignored. */
    fun parse(raw: String?): Appearance? {
        if (raw.isNullOrBlank() || raw.length > MAX_CONFIG_CHARS) return null
        return runCatching {
            val root = JsonParser.parseString(raw)
            if (!root.isJsonObject) return null
            val obj = root.asJsonObject
            val background = parseImage(obj.getAsJsonObject("background"))
            val icon = parseImage(obj.getAsJsonObject("icon"))
            val color = safeColor(obj, "backgroundColor")
            val gradientStart = safeColor(obj, "gradientStart")
            val gradientEnd = safeColor(obj, "gradientEnd")
            val angle = obj.get("gradientAngle")?.asInt?.coerceIn(0, 360) ?: 0
            val focusX = obj.get("focusX")?.asFloat?.takeIf { it.isFinite() }?.coerceIn(0f, 1f)
            val focusY = obj.get("focusY")?.asFloat?.takeIf { it.isFinite() }?.coerceIn(0f, 1f)
            if (background == null && icon == null && color.isBlank() &&
                (gradientStart.isBlank() || gradientEnd.isBlank())
            ) return null
            Appearance(background, icon, color, gradientStart, gradientEnd, angle, focusX, focusY)
        }.getOrNull()
    }

    private fun parseImage(obj: JsonObject?): ImageSource? {
        if (obj == null) return null
        val type = obj.get("type")?.asString?.lowercase().orEmpty()
        if (type.isNotBlank() && type != "image") return null
        val url = obj.get("url")?.asString?.trim().orEmpty()
        val data = obj.get("data")?.asString?.trim().orEmpty()
        val format = obj.get("format")?.asString?.lowercase().orEmpty()
        val encoding = obj.get("encoding")?.asString?.lowercase().orEmpty()
        if (encoding.isNotBlank() && encoding != "base64") return null
        val safeUrl = url.takeIf { it.isNotBlank() && isSafeImageUrl(it) }.orEmpty()
        if (data.isNotBlank() && data.length > ((MAX_SOURCE_BYTES + 2) / 3) * 4 + 128) return null
        if (safeUrl.isBlank() && data.isBlank()) return null
        if (format.isNotBlank() && format !in setOf("png", "jpg", "jpeg", "webp")) return null
        return ImageSource(safeUrl, data, format)
    }

    private fun safeColor(obj: JsonObject, key: String): String =
        obj.get(key)?.asString?.trim()?.takeIf { hexColor.matches(it) }.orEmpty()

    fun isSafeImageUrl(raw: String): Boolean = runCatching {
        val uri = URI(raw.trim())
        val host = uri.host ?: return false
        val looksLikeIp = host.contains(':') || host.matches(Regex("[0-9.]+"))
        val literalIsPublic = if (looksLikeIp) {
            isGloballyRoutable(InetAddress.getByName(host.trim('[', ']')))
        } else true
        uri.scheme.equals("https", true) &&
            uri.userInfo == null &&
            (uri.port == -1 || uri.port == 443) &&
            !host.equals("localhost", true) &&
            !host.endsWith(".localhost", true) &&
            !host.endsWith(".local", true) &&
            !host.endsWith(".lan", true) &&
            !host.endsWith(".home.arpa", true) &&
            !host.endsWith(".internal", true) &&
            literalIsPublic
    }.getOrDefault(false)

    private fun isReset(root: JsonObject): Boolean =
        runCatching { root.get("reset")?.asBoolean == true }.getOrDefault(false)

    fun isValidConfig(raw: String): Boolean {
        if (raw.length > MAX_CONFIG_CHARS) return false
        val root = runCatching { JsonParser.parseString(raw).asJsonObject }.getOrNull() ?: return false
        return isReset(root) || parse(raw) != null
    }

    /** Persist subscription-provided metadata by stable subId (not by mutable URL). */
    fun saveConfig(context: Context, subId: String, raw: String): Boolean {
        if (subId.isBlank() || raw.length > MAX_CONFIG_CHARS) return false
        val root = runCatching { JsonParser.parseString(raw).asJsonObject }.getOrNull() ?: return false
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val localJson = prefs.getString("override:$subId", null)
        if (isReset(root)) {
            prefs.edit().remove("config:$subId").apply()
            appearanceCache[subId] = CachedAppearance(null, localJson, mergeAppearance(null, parse(localJson)))
            return true
        }
        val parsed = parse(raw) ?: return false
        prefs.edit().putString("config:$subId", raw).apply()
        appearanceCache[subId] = CachedAppearance(raw, localJson, mergeAppearance(parsed, parse(localJson)))
        return true
    }
    fun getConfig(context: Context, subId: String): String =
        if (subId.isBlank()) "" else context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("config:$subId", "").orEmpty()

    /** Local override is stored separately and always wins over subscription-provided style. */
    fun saveLocalOverride(context: Context, subId: String, raw: String): Boolean {
        if (subId.isBlank()) return false
        val local = parse(raw) ?: return false
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val baseJson = prefs.getString("config:$subId", null)
        prefs.edit().putString("override:$subId", raw).apply()
        appearanceCache[subId] = CachedAppearance(baseJson, raw, mergeAppearance(parse(baseJson), local))
        return true
    }

    fun getEffectiveAppearance(context: Context, subId: String, subscriptionJson: String): Appearance? {
        if (subId.isBlank()) return parse(subscriptionJson)
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val baseJson = subscriptionJson.takeIf { it.isNotBlank() } ?: prefs.getString("config:$subId", null)
        val localJson = prefs.getString("override:$subId", null)
        val cached = appearanceCache[subId]
        if (cached != null &&
            (cached.baseJson === baseJson || cached.baseJson == baseJson) &&
            (cached.localJson === localJson || cached.localJson == localJson)
        ) return cached.value
        val effective = mergeAppearance(parse(baseJson), parse(localJson))
        appearanceCache[subId] = CachedAppearance(baseJson, localJson, effective)
        return effective
    }

    private fun mergeAppearance(base: Appearance?, local: Appearance?): Appearance? {
        if (base == null) return local
        if (local == null) return base
        val localSolid = local.backgroundColor.isNotBlank()
        val localGradient = local.gradientStart.isNotBlank() && local.gradientEnd.isNotBlank()
        return Appearance(
            background = local.background ?: base.background,
            icon = local.icon ?: base.icon,
            backgroundColor = when {
                localSolid -> local.backgroundColor
                localGradient -> ""
                else -> base.backgroundColor
            },
            gradientStart = if (localSolid) "" else local.gradientStart.ifBlank { base.gradientStart },
            gradientEnd = if (localSolid) "" else local.gradientEnd.ifBlank { base.gradientEnd },
            gradientAngle = if (localGradient) local.gradientAngle else base.gradientAngle,
            focusX = local.focusX ?: base.focusX,
            focusY = local.focusY ?: base.focusY
        )
    }

    fun remove(context: Context, subId: String) {
        if (subId.isBlank()) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit().remove("config:$subId").remove("override:$subId").apply()
        appearanceCache.remove(subId)
    }

    fun loadBackgroundBitmap(context: Context, subId: String, subscriptionJson: String): Bitmap? {
        val appearance = getEffectiveAppearance(context, subId, subscriptionJson) ?: return null
        val source = appearance.background ?: return null
        return loadImage(context, source, background = true, focusX = appearance.focusX ?: 0.5f, focusY = appearance.focusY ?: 0.5f)
    }

    fun loadIconBitmap(context: Context, subId: String, subscriptionJson: String): Bitmap? {
        val appearance = getEffectiveAppearance(context, subId, subscriptionJson) ?: return null
        val source = appearance.icon ?: return null
        return loadImage(context, source, background = false)
    }

    /** Non-blocking memory cache lookup for a remote node icon URL. */
    fun peekProfileIconBitmap(url: String): Bitmap? {
        if (url.isBlank()) return null
        val cacheKey = "icon:" + sha256(url.toByteArray())
        val hash = resolvedUrlHashes[cacheKey] ?: return null
        return ProfileIconManager.peekCachedBitmap(hash)
    }

    /** Non-blocking memory cache lookup for a remote node background URL. */
    fun peekProfileBackgroundBitmap(url: String): Bitmap? {
        if (url.isBlank()) return null
        val cacheKey = "background:" + sha256(url.toByteArray())
        val hash = resolvedUrlHashes[cacheKey] ?: return null
        return ProfileBackgroundManager.peekCachedBitmap(hash)
    }

    /** Load a node-level HTTPS image URL through the same bounded downloader and cache. */
    fun loadProfileIconBitmap(context: Context, url: String): Bitmap? =
        if (isSafeImageUrl(url)) loadImage(context, ImageSource(url = url), background = false) else null

    /** Load a node-level HTTPS background URL through the same bounded downloader and cache. */
    fun loadProfileBackgroundBitmap(context: Context, url: String, focusX: Float = 0.5f, focusY: Float = 0.5f): Bitmap? =
        if (isSafeImageUrl(url)) loadImage(
            context, ImageSource(url = url), background = true, focusX = focusX, focusY = focusY
        ) else null

    /** Resolve a node-level HTTPS icon URL to verified WebP bytes for WebUI serving. */
    fun loadProfileIconWebp(context: Context, url: String): ByteArray? {
        if (!isSafeImageUrl(url) || loadProfileIconBitmap(context, url) == null) return null
        val hash = resolvedUrlHashes["icon:" + sha256(url.toByteArray())] ?: return null
        return ProfileIconManager.loadWebp(context, hash)
    }

    /** Resolve a node-level HTTPS background URL to verified WebP bytes for WebUI serving. */
    fun loadProfileBackgroundWebp(context: Context, url: String): ByteArray? {
        if (!isSafeImageUrl(url) || loadProfileBackgroundBitmap(context, url) == null) return null
        val hash = resolvedUrlHashes["background:" + sha256(url.toByteArray())] ?: return null
        return ProfileBackgroundManager.loadWebp(context, hash)
    }

    private fun loadImage(
        context: Context,
        source: ImageSource,
        background: Boolean,
        focusX: Float = 0.5f,
        focusY: Float = 0.5f
    ): Bitmap? {
        val sourceIdentity = if (source.url.isNotBlank()) source.url else source.data
        if (sourceIdentity.isBlank()) return null
        val cacheKey = (if (background) "background:" else "icon:") + sha256(sourceIdentity.toByteArray())
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val key = "image:$cacheKey"
        val savedHash = prefs.getString(key, null)
        if (savedHash != null && imageHashPattern.matches(savedHash)) {
            resolvedUrlHashes[cacheKey] = savedHash
        }
        val cached = savedHash?.let {
            if (background) ProfileBackgroundManager.loadBitmap(context, it)
            else ProfileIconManager.loadBitmap(context, it)
        }
        val now = System.currentTimeMillis()
        val cacheFresh = source.url.isBlank() ||
            (now - prefs.getLong("image-time:$cacheKey", 0L)) < 6L * 60 * 60 * 1000
        if (cached != null && cacheFresh) return cached
        if (cached == null && (failedCooldownUntil[cacheKey] ?: 0L) > now) return null

        // Deduplicate concurrent fetches of the same remote image URL across multiple node cards.
        val future = CompletableFuture<Bitmap?>()
        val existing = inFlightLoads.putIfAbsent(cacheKey, future)
        if (existing != null) {
            return runCatching { existing.get() }.getOrDefault(cached)
        }
        return try {
            val result = fetchAndCacheImage(context, prefs, source, cacheKey, key, cached, background, focusX, focusY)
            future.complete(result)
            result
        } catch (t: Throwable) {
            future.complete(cached)
            cached
        } finally {
            inFlightLoads.remove(cacheKey, future)
        }
    }

    private fun fetchAndCacheImage(
        context: Context,
        prefs: android.content.SharedPreferences,
        source: ImageSource,
        cacheKey: String,
        prefKey: String,
        cached: Bitmap?,
        background: Boolean,
        focusX: Float,
        focusY: Float
    ): Bitmap? {
        // Do not fetch remote images on every RecyclerView bind. Refresh URL sources at most
        // every six hours; retain the last verified local image if a refresh temporarily fails.
        val bytes = (if (source.url.isNotBlank()) downloadImage(context, source.url) else null)
            ?: (if (source.data.isNotBlank()) decodeData(source.data) else null)
        if (bytes == null || bytes.size !in 1..MAX_SOURCE_BYTES) {
            if (source.url.isNotBlank()) {
                failedCooldownUntil[cacheKey] = System.currentTimeMillis() + FAILED_COOLDOWN_MS
            }
            return cached
        }

        val temp = File.createTempFile("subscription-image-", ".img", context.cacheDir)
        return try {
            temp.writeBytes(bytes)
            val hash = if (background) {
                ProfileBackgroundManager.importImage(context, Uri.fromFile(temp), focusX, focusY)
            } else {
                ProfileIconManager.importImage(context, Uri.fromFile(temp))
            }
            resolvedUrlHashes[cacheKey] = hash
            failedCooldownUntil.remove(cacheKey)
            prefs.edit()
                .putString(prefKey, hash)
                .putLong("image-time:$cacheKey", System.currentTimeMillis())
                .apply()
            if (background) ProfileBackgroundManager.loadBitmap(context, hash)
            else ProfileIconManager.loadBitmap(context, hash)
        } catch (_: Exception) {
            if (source.url.isNotBlank()) {
                failedCooldownUntil[cacheKey] = System.currentTimeMillis() + FAILED_COOLDOWN_MS
            }
            cached
        } finally {
            temp.delete()
        }
    }

    private fun decodeData(raw: String): ByteArray? = runCatching {
        val payload = raw.substringAfter("base64,", raw).replace("\\s".toRegex(), "")
        if (payload.length > ((MAX_SOURCE_BYTES + 2) / 3) * 4) return null
        Base64.decode(payload, Base64.DEFAULT).takeIf { it.size in 1..MAX_SOURCE_BYTES }
    }.getOrNull()

    private fun downloadImage(context: Context, raw: String): ByteArray? {
        if (!isSafeImageUrl(raw)) return null
        val uri = URI(raw.trim())
        val host = uri.host ?: return null
        // Resolve before requesting and reject every non-global address. Redirects remain disabled,
        // so a trusted image host cannot redirect the client to an internal service.
        val addresses = runCatching { InetAddress.getAllByName(host) }.getOrNull() ?: return null
        if (addresses.isEmpty() || addresses.any { !isGloballyRoutable(it) }) return null
        val request = Request.Builder().url(raw).get()
            .header("User-Agent", app.fjj.stun.util.StunHttpClient.userAgent)
            .header("Accept", "image/webp,image/png,image/jpeg")
            .build()
        // A SOCKS route delegates DNS to the proxy and bypasses OkHttp's Dns interface.
        // When the tunnel is active, use a loopback bridge that forwards CONNECT with a
        // validated numeric address while preserving the original URL host for TLS SNI.
        val tunnelActive = app.fjj.stun.repo.StunRepository.vpnState.value ==
            app.fjj.stun.repo.VpnState.CONNECTED
        val relay = if (tunnelActive) {
            val socksPort = if (SettingsManager.getServiceMode(context) == SettingsManager.SERVICE_MODE_TPROXY) {
                app.fjj.stun.service.TProxyPorts.TProxy.SOCKS
            } else {
                app.fjj.stun.service.TProxyPorts.VPN.SOCKS
            }
            val authEnabled = SettingsManager.isSocks5AuthEnabled(context)
            runCatching {
                app.fjj.stun.util.PinnedSocks5Relay.start(
                    upstreamPort = socksPort,
                    expectedHost = host,
                    expectedPort = if (uri.port == -1) 443 else uri.port,
                    addresses = addresses.toList(),
                    username = if (authEnabled) SettingsManager.getSocks5AuthUser(context) else null,
                    password = if (authEnabled) SettingsManager.getSocks5AuthPass(context) else null
                )
            }.getOrNull() ?: return null
        } else null
        val requestProxy = relay?.let {
            java.net.Proxy(
                java.net.Proxy.Type.SOCKS,
                java.net.InetSocketAddress("127.0.0.1", it.port)
            )
        } ?: java.net.Proxy.NO_PROXY
        // Never reuse a connection created through the shared client's original SOCKS route:
        // it may have performed remote DNS before this per-request pinning relay existed.
        val imageConnectionPool = okhttp3.ConnectionPool()
        val client = try {
            app.fjj.stun.util.StunHttpClient.client.newBuilder()
                .connectionPool(imageConnectionPool)
                .proxy(requestProxy)
                .followRedirects(false)
                .followSslRedirects(false)
                .callTimeout(12, TimeUnit.SECONDS)
                .dns(object : Dns {
                    override fun lookup(hostname: String): List<InetAddress> {
                        if (!hostname.equals(host, ignoreCase = true)) throw java.net.UnknownHostException(hostname)
                        return addresses.toList()
                    }
                })
                .build()
        } catch (_: Exception) {
            imageConnectionPool.evictAll()
            relay?.close()
            return null
        }
        return try {
            runCatching {
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return null
                    val type = response.header("Content-Type").orEmpty().substringBefore(';').trim().lowercase()
                    if (type !in setOf("image/png", "image/jpeg", "image/webp")) return null
                    val body = response.body ?: return null
                    if (body.contentLength() > MAX_SOURCE_BYTES) return null
                    body.byteStream().use { input ->
                        val out = ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        var total = 0
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            if (total > MAX_SOURCE_BYTES) return null
                            out.write(buffer, 0, count)
                        }
                        out.toByteArray().takeIf { it.isNotEmpty() }
                    }
                }
            }.getOrNull()
        } finally {
            imageConnectionPool.evictAll()
            relay?.close()
        }
    }

    private fun isGloballyRoutable(address: InetAddress): Boolean {
        val bytes = address.address
        val ipv6UniqueLocal = bytes.size == 16 && (bytes[0].toInt() and 0xFE) == 0xFC
        val ipv4Mapped = bytes.size == 16 && bytes.take(10).all { it.toInt() == 0 } &&
            bytes[10].toInt() == -1 && bytes[11].toInt() == -1
        if (bytes.size == 16) {
            val first = bytes[0].toInt() and 0xff
            val second = bytes[1].toInt() and 0xff
            val third = bytes[2].toInt() and 0xff
            val fourth = bytes[3].toInt() and 0xff

            // Only accept IPv6 global-unicast space (2000::/3). This also excludes
            // IPv4-compatible, unique-local, link-local, multicast and NAT64 prefixes
            // that can otherwise provide a path to private IPv4 destinations.
            if ((first and 0xe0) != 0x20) return false

            // Documentation, protocol-assignment and transition ranges are not ordinary
            // public image origins.
            if ((first == 0x20 && second == 0x01 &&
                    (((third and 0xfe) == 0x00) ||
                        (third == 0x0d && fourth == 0xb8))) ||
                (first == 0x20 && second == 0x02) ||
                // Well-known NAT64 (64:ff9b::/96) and local-use NAT64 (64:ff9b:1::/48).
                (first == 0x00 && second == 0x64 && third == 0xff && fourth == 0x9b &&
                    bytes.slice(4..11).all { it.toInt() == 0 }) ||
                (first == 0x00 && second == 0x64 && third == 0xff && fourth == 0x9b &&
                    bytes[4].toInt() == 0x00 && bytes[5].toInt() == 0x01)
            ) return false
        }
        if (bytes.size == 4) {
            val a = bytes[0].toInt() and 0xff
            val b = bytes[1].toInt() and 0xff
            val c = bytes[2].toInt() and 0xff
            if (a == 0 || a == 10 || a == 127 || a >= 224 ||
                (a == 100 && b in 64..127) ||
                (a == 169 && b == 254) ||
                (a == 172 && b in 16..31) ||
                (a == 192 && (b == 168 || (b == 0 && (c == 0 || c == 2)))) ||
                (a == 192 && b == 88 && c == 99) ||
                (a == 198 && (b == 18 || b == 19 || (b == 51 && c == 100))) ||
                (a == 203 && b == 0 && c == 113)
            ) return false
        }
        return !address.isAnyLocalAddress && !address.isLoopbackAddress &&
            !address.isLinkLocalAddress && !address.isSiteLocalAddress &&
            !address.isMulticastAddress && !ipv6UniqueLocal &&
            !(ipv4Mapped && !isGloballyRoutable(InetAddress.getByAddress(bytes.copyOfRange(12, 16))))
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 0xff) }
}
