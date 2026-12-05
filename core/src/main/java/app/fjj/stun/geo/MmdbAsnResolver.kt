package app.fjj.stun.geo

import java.io.File

data class AsnInfo(
    val number: Long? = null,
    val organization: String? = null,
)

/** Offline ASN MMDB lookup. Uses the same mmap reader and never performs DNS. */
class MmdbAsnResolver private constructor(
    private val ipv4Reader: MmdbReader?,
    private val ipv6Reader: MmdbReader?,
) : AutoCloseable {
    @Volatile private var closed = false

    val available: Boolean get() = !closed && (ipv4Reader != null || ipv6Reader != null)

    fun resolve(ip: String): AsnInfo? {
        if (closed) return null
        return runCatching {
            val packed = MmdbReader.packIp(ip) ?: return@runCatching null
            val reader = if (packed.size == 4) (ipv4Reader ?: ipv6Reader) else ipv6Reader
            val record = reader?.lookup(ip) ?: return@runCatching null
            val number = record.asnNumberOf()
            val organization = record.asnOrganizationOf()
            if (number == null && organization == null) null else AsnInfo(number, organization)
        }.getOrNull()
    }

    override fun close() {
        closed = true
        runCatching { ipv4Reader?.close() }
        if (ipv6Reader !== ipv4Reader) runCatching { ipv6Reader?.close() }
    }

    companion object {
        fun open(ipv4File: File?, ipv6File: File?): MmdbAsnResolver {
            val sameFile = ipv4File != null && ipv4File == ipv6File
            val v4 = ipv4File?.let(MmdbReader::open)
            val v6 = if (sameFile) v4 else ipv6File?.let(MmdbReader::open)
            return MmdbAsnResolver(v4, v6)
        }
    }
}
