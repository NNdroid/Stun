package app.fjj.stun.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Ensures every device target Application (Car, Wear, TV, XR, Horizon) matches Phone's
 * Direct Boot safety, WorkManager initialization, asynchronous Keystore warm-up, and
 * initial Go GlobalConfig synchronization.
 */
class TargetBootstrapParityTest {

    private fun readModuleFile(relativePath: String): String {
        val candidates = listOf(File(relativePath), File("../$relativePath"))
        return candidates.firstOrNull { it.isFile }?.readText()
            ?: error("Missing source file: $relativePath")
    }

    @Test
    fun allNonPhoneApplicationTargetsEnforceDirectBootAndAsyncWarmup() {
        val targets = listOf(
            "car/src/main/java/app/fjj/stun/car/CarApp.kt",
            "wear/src/main/java/app/fjj/stun/wear/WearApp.kt",
            "tv/src/main/java/app/fjj/stun/tv/TVApp.kt",
            "xr/src/main/java/app/fjj/stun/xr/XRApp.kt",
            "xr-horizon/src/main/java/app/fjj/stun/xr/horizon/HorizonApp.kt",
        )

        targets.forEach { path ->
            val src = readModuleFile(path)
            assertTrue("$path must implement UserUnlockAwareApplication", src.contains("UserUnlockAwareApplication"))
            assertTrue("$path must guard Direct Boot locked state", src.contains("UserUnlockState.isUserUnlocked(this)"))
            assertTrue("$path must initialize WorkManager after unlock", src.contains("AppRuntimeBootstrap.initializeWorkManagerIfUnlocked"))
            assertTrue("$path must warm Keystore via AppBootstrap.warmUpKeystore", src.contains("AppBootstrap.warmUpKeystore(this)"))
            assertTrue("$path must start asset bootstrap via AppBootstrap.start", src.contains("AppBootstrap.start(this)"))
            assertTrue("$path must push initial Go global config", src.contains("AppRuntimeBootstrap.pushInitialGlobalConfig"))
            assertFalse("$path must not initialize Keystore synchronously on main thread", src.contains("KeystoreUtils.init("))
        }
    }
}
