package app.fjj.stun.util

/**
 * Compatibility facade for callers that used the original version comparison helper.
 * New code should use [UpdateManager] for all update operations.
 */
@Deprecated("Use UpdateManager.")
object ReleaseUpdateChecker {
    fun isNewerRelease(currentVersion: String, releaseTag: String): Boolean? =
        UpdateManager.isNewerRelease(currentVersion, releaseTag)
}
