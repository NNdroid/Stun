package app.fjj.stun.util

import org.junit.Assert.assertEquals
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [36])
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
    fun committedSessionRemainsPendingUntilTerminalCallback() {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("stun_update_install_result", Context.MODE_PRIVATE)
            .edit().clear().commit()

        UpdateInstallStatusReceiver.recordSession(context, 101)
        UpdateInstallStatusReceiver.markCommitRequested(context, 101)
        assertTrue(UpdateInstallStatusReceiver.hasPendingSession(context))

        UpdateInstallStatusReceiver.markCommitReturned(context, 101)
        assertTrue(UpdateInstallStatusReceiver.hasPendingSession(context))

        UpdateInstallStatusReceiver.markSessionFailed(context, 101)
        assertFalse(UpdateInstallStatusReceiver.hasPendingSession(context))
    }

    @Test
    fun terminalCallbackIsSessionScopedAndDuplicateSafe() {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("stun_update_install_result", Context.MODE_PRIVATE)
            .edit().clear().commit()

        UpdateInstallStatusReceiver.recordSession(context, 201)
        UpdateInstallStatusReceiver.recordSession(context, 202)

        val receiver = UpdateInstallStatusReceiver()
        receiver.onReceive(
            context,
            Intent(UpdateInstaller.ACTION_INSTALL_STATUS)
                .putExtra(UpdateInstaller.EXTRA_SESSION_ID, 201)
                .putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_SUCCESS),
        )
        // A delayed result for an older session must not become the current UI result.
        assertNull(UpdateInstallStatusReceiver.consumePendingResult(context))

        receiver.onReceive(
            context,
            Intent(UpdateInstaller.ACTION_INSTALL_STATUS)
                .putExtra(UpdateInstaller.EXTRA_SESSION_ID, 202)
                .putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_SUCCESS),
        )
        assertEquals(
            PackageInstaller.STATUS_SUCCESS,
            UpdateInstallStatusReceiver.consumePendingResult(context)?.status,
        )

        // A duplicate failure callback cannot overwrite the first terminal success.
        receiver.onReceive(
            context,
            Intent(UpdateInstaller.ACTION_INSTALL_STATUS)
                .putExtra(UpdateInstaller.EXTRA_SESSION_ID, 202)
                .putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE),
        )
        assertNull(UpdateInstallStatusReceiver.consumePendingResult(context))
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
