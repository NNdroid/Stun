package app.fjj.stun.util

import org.junit.Assert.assertEquals
import org.junit.Test

class LatencyQualityTest {
    @Test
    fun classifiesThresholdBoundariesConsistently() {
        assertEquals(LatencyQuality.Level.GOOD, LatencyQuality.classify("1 ms"))
        assertEquals(LatencyQuality.Level.GOOD, LatencyQuality.classify("199 ms"))
        assertEquals(LatencyQuality.Level.FAIR, LatencyQuality.classify("200 ms"))
        assertEquals(LatencyQuality.Level.FAIR, LatencyQuality.classify("499 ms"))
        assertEquals(LatencyQuality.Level.POOR, LatencyQuality.classify("500 ms"))
        assertEquals(LatencyQuality.Level.POOR, LatencyQuality.classify("1200 ms"))
    }

    @Test
    fun acceptsSimplifiedChineseLatencyFormat() {
        assertEquals(LatencyQuality.Level.GOOD, LatencyQuality.classify("199 毫秒"))
        assertEquals(LatencyQuality.Level.FAIR, LatencyQuality.classify("200 毫秒"))
        assertEquals(LatencyQuality.Level.POOR, LatencyQuality.classify("500 毫秒"))
    }

    @Test
    fun rejectsPlaceholdersAndErrorMessagesWithNumbers() {
        listOf(null, "", "—", "...", "timeout", "HTTP 200", "0 ms", "-1 ms", "500ms error")
            .forEach {
                assertEquals("input=$it", LatencyQuality.Level.UNKNOWN, LatencyQuality.classify(it))
            }
    }
}
