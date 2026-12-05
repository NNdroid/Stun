package app.fjj.stun.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ManualLatencyProbeFlowTest {
    private val repoRoot: File by lazy {
        generateSequence(File(".").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle").isFile || File(it, "settings.gradle.kts").isFile }
            ?: throw AssertionError("Cannot locate the repository root")
    }

    private val homeSource: String by lazy {
        File(repoRoot, "app/src/main/java/app/fjj/stun/ui/HomeFragment.kt").readText()
    }

    private fun methodBody(startMarker: String, endMarker: String): String {
        val start = homeSource.indexOf(startMarker)
        val end = homeSource.indexOf(endMarker, start)
        assertTrue("Missing method: $startMarker", start >= 0)
        assertTrue("Missing method boundary: $endMarker", end > start)
        return homeSource.substring(start, end)
    }

    @Test
    fun manualLatencyActionAlwaysRunsTheRealLatencyProbe() {
        val manual = methodBody(
            "private fun testSelectedProfileLatency()",
            "private fun testAllProfilesLatency()",
        )
        assertTrue("Manual latency testing must call Go pingNodes", manual.contains(".pingNodes("))
        assertTrue("Connected and disconnected states must share the latency path", manual.contains("testConnected"))
        assertTrue("Stale results must be rejected", manual.contains("canApplyResult()"))
        assertFalse("Exit-IP lookup must not be mistaken for latency", manual.contains("ExitIpProbe"))
    }

    @Test
    fun automaticExitIpLookupRemainsASeparateOperation() {
        val exitProbe = methodBody(
            "private fun probeExitIp(",
            "private fun testSelectedProfileLatency()",
        )
        assertTrue(exitProbe.contains("ExitIpProbe"))
        assertTrue(exitProbe.contains("exitProbeGeneration"))
    }
}
