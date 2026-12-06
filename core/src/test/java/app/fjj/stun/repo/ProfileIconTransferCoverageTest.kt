package app.fjj.stun.repo

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ProfileIconTransferCoverageTest {
    @Test
    fun allProfileTransferEntrypointsUseTheSharedCodec() {
        val sourceFiles = listOf(
            "core/src/main/java/app/fjj/stun/backup/WebDavBackupManager.kt",
            "core/src/main/java/app/fjj/stun/repo/SubscriptionManager.kt",
            "core/src/main/java/app/fjj/stun/remote/StunMcpServer.kt",
            "core/src/main/java/app/fjj/stun/remote/BluetoothSyncManager.kt",
            "core/src/main/java/app/fjj/stun/remote/RemoteSyncManager.kt",
            "core/src/main/java/app/fjj/stun/remote/WebServer.kt",
            "app/src/main/java/app/fjj/stun/ui/HomeFragment.kt",
            "app/src/main/java/app/fjj/stun/ui/TvDevicePickerBottomSheet.kt"
        )
        for (path in sourceFiles) {
            val file = listOf(File(path), File("../$path")).firstOrNull { it.isFile }
                ?: error("Unable to locate transfer source: $path")
            assertTrue("$path must use ProfileTransferCodec", file.readText().contains("ProfileTransferCodec"))
        }
    }

    @Test
    fun profileManagerValidatesAndCollectsIconResources() {
        val path = listOf(
            File("src/main/java/app/fjj/stun/repo/ProfileManager.kt"),
            File("core/src/main/java/app/fjj/stun/repo/ProfileManager.kt")
        ).firstOrNull { it.isFile } ?: error("ProfileManager source missing")
        val source = path.readText()
        assertTrue(source.contains("ProfileIconManager.loadWebp"))
        assertTrue(source.contains("ProfileIconManager.collectUnreferenced"))
    }
}
