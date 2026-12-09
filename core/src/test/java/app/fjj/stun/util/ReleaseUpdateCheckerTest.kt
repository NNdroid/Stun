package app.fjj.stun.util

import org.junit.Assert.assertEquals
import org.junit.Test

class ReleaseUpdateCheckerTest {
    @Test
    fun comparesGeneratedReleaseVersionsByDateAndCommitCount() {
        assertEquals(true, ReleaseUpdateChecker.isNewerRelease(
            "v1.0.20261125.238-64f7ea7",
            "v1.0.20261201.241-1234567",
        ))
        assertEquals(true, ReleaseUpdateChecker.isNewerRelease(
            "v1.0.20261201.241-1234567",
            "v1.0.20261201.242-abcdef0",
        ))
        assertEquals(false, ReleaseUpdateChecker.isNewerRelease(
            "v1.0.20261201.242-abcdef0",
            "v1.0.20261201.242-abcdef1",
        ))
        assertEquals(false, ReleaseUpdateChecker.isNewerRelease(
            "v1.0.20261201.242-abcdef0",
            "v1.0.20261201.241-abcdef0",
        ))
    }

    @Test
    fun comparesManuallySpecifiedSemanticVersions() {
        assertEquals(true, ReleaseUpdateChecker.isNewerRelease("1.12", "v1.13"))
        assertEquals(true, ReleaseUpdateChecker.isNewerRelease("v1.12.9", "1.13.0"))
        assertEquals(false, ReleaseUpdateChecker.isNewerRelease("1.13", "v1.13.0"))
        assertEquals(true, ReleaseUpdateChecker.isNewerRelease("1.12-debug+abcdef0", "1.13"))
    }

    @Test
    fun mixedVersionSchemesAreNotGuessed() {
        assertEquals(null, ReleaseUpdateChecker.isNewerRelease("1.12", "v1.0.20261201.242-abcdef0"))
        assertEquals(null, ReleaseUpdateChecker.isNewerRelease(
            "v1.0.20261201.242-abcdef0",
            "v2.0.20261201.242-abcdef0",
        ))
    }
}
