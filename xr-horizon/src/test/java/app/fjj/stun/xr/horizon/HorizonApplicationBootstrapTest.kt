package app.fjj.stun.xr.horizon

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HorizonApplicationBootstrapTest {
    @Test
    fun keystoreContextIsRegisteredBeforeAsynchronousWarmupAndAssetDeployment() {
        var directory = File(System.getProperty("user.dir") ?: ".")
        val source = generateSequence(directory) { it.parentFile }
            .map { File(it, "xr-horizon/src/main/java/app/fjj/stun/xr/horizon/HorizonApp.kt") }
            .firstOrNull { it.isFile }
            ?.readText()
            ?: error("HorizonApp.kt not found")

        val warmup = source.indexOf("AppBootstrap.warmUpKeystore(this)")
        val assets = source.indexOf("AppBootstrap.start(this)")
        assertTrue("Keystore warm-up must be scheduled before asset deployment", warmup >= 0 && assets > warmup)
        assertFalse("Horizon must use the shared helper that synchronously remembers the app context", source.contains("KeystoreUtils.init(this)"))
        assertFalse("Do not create an untracked Keystore thread without registering context first", source.contains("Thread { runCatching"))
    }
}
