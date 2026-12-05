package app.fjj.stun.geo

import android.content.Context
import android.os.SystemClock
import com.google.gson.JsonParser
import app.fjj.stun.repo.SettingsManager
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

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
    val asnNumber: Long? = null,
    val asnOrganization: String? = null,
    val asnDatabaseAvailable: Boolean = false,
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
    private val asnDownloadLock = Any()
    @Volatile private var asnDownloadInFlight = false
    @Volatile private var asnLastAttemptAt = 0L
    private const val ASN_DOWNLOAD_RETRY_INTERVAL_MS = 15 * 60 * 1_000L

    @Volatile
    private var resolver: GeoResolver = NullGeoResolver

    @Volatile
    private var resolverSignature: String = ""

    @Volatile
    private var asnResolver: MmdbAsnResolver = MmdbAsnResolver.open(null, null)

    @Volatile
    private var asnResolverSignature: String = ""

    fun invalidate() = cache.clear()

    /**
     * Ensure the optional ASN database is fetched without blocking active-connection
     * polling or the TV WebUI request thread. Failed downloads are retried at most
     * once every 15 minutes; partial downloads are retained and retried selectively.
     */
    private fun ensureAsnDatabase(context: Context) {
        if (SettingsManager.missingGeoAsnDbs(context).isEmpty()) return
        synchronized(asnDownloadLock) {
            val now = SystemClock.elapsedRealtime()
            if (asnDownloadInFlight || (asnLastAttemptAt > 0L && now - asnLastAttemptAt < ASN_DOWNLOAD_RETRY_INTERVAL_MS)) return
            asnDownloadInFlight = true
            asnLastAttemptAt = now
        }
        thread(name = "stun-asn-db-download") {
            try {
                SettingsManager.downloadGeoAsnSync(context)
            } catch (error: Exception) {
                android.util.Log.w("ActiveConnectionGeo", "ASN database update failed", error)
            } finally {
                invalidate()
                synchronized(asnDownloadLock) { asnDownloadInFlight = false }
            }
        }
    }

    fun lookup(context: Context, host: String): ActiveConnectionGeoInfo {
        val key = host.trim().lowercase()
        if (key.isEmpty()) return ActiveConnectionGeoInfo()

        ensureAsnDatabase(context.applicationContext)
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
        val asnDb = asnResolver(context.applicationContext)
        val asn = lookupIp.takeIf { it.isNotBlank() }?.let(asnDb::resolve)

        val value = ActiveConnectionGeoInfo(
            geoSiteTags = siteTags,
            geoIpTags = ipTags,
            resolvedIp = resolvedIp,
            location = location,
            locationDatabaseAvailable = geoResolver.available,
            asnNumber = asn?.number ?: location?.asnNumber,
            asnOrganization = asn?.organization ?: location?.asnOrganization,
            asnDatabaseAvailable = asnDb.available,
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

    private fun asnResolver(context: Context): MmdbAsnResolver {
        val files = SettingsManager.GeoAsnDb.entries.map { db ->
            SettingsManager.geoAsnFile(context, db)
        }
        val signature = files.joinToString("|") { file ->
            "${file.absolutePath}:${file.isFile}:${file.length()}:${file.lastModified()}"
        }
        asnResolver.takeIf { asnResolverSignature == signature }?.let { return it }
        synchronized(resolverLock) {
            asnResolver.takeIf { asnResolverSignature == signature }?.let { return it }
            runCatching { asnResolver.close() }
            val v4 = SettingsManager.GeoAsnDb.IPV4.let { db ->
                SettingsManager.geoAsnFile(context, db).takeIf { SettingsManager.geoAsnReady(context, db) }
            }
            val v6 = SettingsManager.GeoAsnDb.IPV6.let { db ->
                SettingsManager.geoAsnFile(context, db).takeIf { SettingsManager.geoAsnReady(context, db) }
            }
            asnResolver = MmdbAsnResolver.open(v4, v6)
            asnResolverSignature = signature
            return asnResolver
        }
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
