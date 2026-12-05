package app.fjj.stun.geo

import android.content.Context
import android.os.SystemClock
import com.google.gson.JsonParser
import app.fjj.stun.repo.SettingsManager
import java.util.concurrent.ConcurrentHashMap

/**
 * Enriches active proxy targets with the currently configured routing-tag matches
 * and optional offline City-MMDB location data.
 *
 * This lookup is deliberately DNS-free. GeoIP labels use the Go engine's existing
 * DNS cache, and City-MMDB lookup uses only the resulting IP literal. A domain
 * without a cached address still gets GeoSite matches but no fabricated IP/location.
 */
data class ActiveConnectionGeoInfo(
    val geoSiteTags: List<String> = emptyList(),
    val geoIpTags: List<String> = emptyList(),
    val resolvedIp: String = "",
    val location: GeoPoint? = null,
    val locationDatabaseAvailable: Boolean = false,
)

object ActiveConnectionGeoLookup {
    private const val CACHE_TTL_MS = 60_000L
    private const val CACHE_MAX_ENTRIES = 4096

    private data class CacheEntry(
        val cachedAt: Long,
        val value: ActiveConnectionGeoInfo,
    )

    private val cache = ConcurrentHashMap<String, CacheEntry>()
    private val resolverLock = Any()

    @Volatile
    private var resolver: GeoResolver = NullGeoResolver

    @Volatile
    private var resolverSignature: String = ""

    fun lookup(context: Context, host: String): ActiveConnectionGeoInfo {
        val key = host.trim().lowercase()
        if (key.isEmpty()) return ActiveConnectionGeoInfo()

        val now = SystemClock.elapsedRealtime()
        cache[key]?.let { entry ->
            if (now - entry.cachedAt < CACHE_TTL_MS) return entry.value
        }

        val match = runCatching {
            JsonParser.parseString(myssh.Myssh.getGeoMatchJSON(host)).asJsonObject
        }.getOrNull()

        val siteTags = match?.getAsJsonArray("geosite_tags")
            ?.mapNotNull { runCatching { it.asString }.getOrNull() }
            .orEmpty()
        val ipTags = match?.getAsJsonArray("geoip_tags")
            ?.mapNotNull { runCatching { it.asString }.getOrNull() }
            .orEmpty()
        val resolvedIp = match?.get("resolved_ip")
            ?.takeIf { it.isJsonPrimitive }
            ?.let { runCatching { it.asString }.getOrNull() }
            .orEmpty()

        val geoResolver = cityResolver(context.applicationContext)
        val lookupIp = resolvedIp.ifBlank {
            host.takeIf { MmdbReader.packIp(it) != null }.orEmpty()
        }
        val location = lookupIp.takeIf { it.isNotBlank() }?.let(geoResolver::resolve)

        val value = ActiveConnectionGeoInfo(
            geoSiteTags = siteTags,
            geoIpTags = ipTags,
            resolvedIp = resolvedIp,
            location = location,
            locationDatabaseAvailable = geoResolver.available,
        )
        if (cache.size >= CACHE_MAX_ENTRIES) cache.clear()
        cache[key] = CacheEntry(now, value)
        return value
    }

    fun lookupAll(context: Context, hosts: Collection<String>): Map<String, ActiveConnectionGeoInfo> {
        val result = HashMap<String, ActiveConnectionGeoInfo>(hosts.size * 2)
        hosts.filter { it.isNotBlank() }.distinct().forEach { host ->
            result[host] = lookup(context, host)
        }
        return result
    }

    private fun cityResolver(context: Context): GeoResolver {
        val files = SettingsManager.GeoCityDb.entries.map { db ->
            SettingsManager.geoCityFile(context, db)
        }
        val signature = files.joinToString("|") { file ->
            "${file.absolutePath}:${file.isFile}:${file.length()}:${file.lastModified()}"
        }

        resolver.takeIf { resolverSignature == signature }?.let { return it }
        synchronized(resolverLock) {
            resolver.takeIf { resolverSignature == signature }?.let { return it }
            runCatching { resolver.close() }
            val v4 = SettingsManager.GeoCityDb.IPV4.let { db ->
                SettingsManager.geoCityFile(context, db).takeIf { SettingsManager.geoCityReady(context, db) }
            }
            val v6 = SettingsManager.GeoCityDb.IPV6.let { db ->
                SettingsManager.geoCityFile(context, db).takeIf { SettingsManager.geoCityReady(context, db) }
            }
            resolver = MmdbGeoResolver.open(v4, v6)
            resolverSignature = signature
            return resolver
        }
    }
}
