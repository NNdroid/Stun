package app.fjj.stun.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpdateManagerTest {
    private fun asset(name: String) = UpdateManager.Asset(
        name = name,
        downloadUrl = "https://github.com/NNdroid/Stun/releases/download/test/$name",
        sizeBytes = 1024,
        contentType = "application/vnd.android.package-archive",
    )

    private fun release(vararg names: String) = UpdateManager.Release(
        tagName = "v1.0.20261211.1-abcdef0",
        title = "Stun",
        notes = "",
        pageUrl = UpdateManager.RELEASES_URL,
        publishedAt = "",
        prerelease = false,
        assets = names.map(::asset),
    )

    @Test
    fun selectsProductSpecificApkForFirstSupportedAbi() {
        val result = UpdateManager.selectApk(
            release(
                "app-universal-release.apk",
                "app-armeabi-v7a-release.apk",
                "app-arm64-v8a-release.apk",
                "tv-arm64-v8a-release.apk",
            ),
            UpdateManager.Product.APP,
            listOf("arm64-v8a", "armeabi-v7a"),
        )
        assertEquals("app-arm64-v8a-release.apk", result?.name)
    }

    @Test
    fun fallsBackToMatchingUniversalApk() {
        val result = UpdateManager.selectApk(
            release("tv-universal-release.apk", "app-universal-release.apk"),
            UpdateManager.Product.TV,
            listOf("arm64-v8a"),
        )
        assertEquals("tv-universal-release.apk", result?.name)
    }

    @Test
    fun doesNotSelectAnotherProductsApk() {
        val result = UpdateManager.selectApk(
            release("app-arm64-v8a-release.apk"),
            UpdateManager.Product.TV,
            listOf("arm64-v8a"),
        )
        assertNull(result)
    }

    @Test
    fun keepsVersionComparisonCompatibleWithExistingReleaseTags() {
        assertEquals(
            true,
            UpdateManager.isNewerRelease(
                "v1.0.20261125.238-64f7ea7",
                "v1.0.20261211.241-1234567",
            ),
        )
    }
}
