package app.fjj.stun.util

/**
 * Compatibility home for the existing version-tag comparison contract.
 *
 * Release retrieval, caching, metadata parsing and asset selection now belong to [UpdateManager].
 */
@Deprecated("Use UpdateManager for release checks; this object remains for version-comparison compatibility.")
object ReleaseUpdateChecker {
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
}
