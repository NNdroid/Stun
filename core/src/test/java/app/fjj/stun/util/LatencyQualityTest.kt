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
    fun computesMeanAbsoluteAdjacentRttVariation() {
        assertEquals(15L, QualityCalculator.jitter(listOf(40L, 50L, 70L)))
    }

    @Test
    fun jitterNeedsAtLeastTwoSuccessfulSamples() {
        assertEquals(0L, QualityCalculator.jitter(emptyList()))
        assertEquals(0L, QualityCalculator.jitter(listOf(42L)))
    }

    @Test
    fun rejectsPlaceholdersAndErrorMessagesWithNumbers() {
        listOf(null, "", "—", "...", "timeout", "HTTP 200", "0 ms", "-1 ms", "500ms error")
            .forEach {
                assertEquals("input=$it", LatencyQuality.Level.UNKNOWN, LatencyQuality.classify(it))
            }
    }

    @Test
    fun distinguishesPlaceholdersFromLatencyErrors() {
        listOf(null, "", "  ", "...", "…", "—", "-", "--").forEach {
            assertEquals("placeholder=$it", true, LatencyQuality.isPendingOrPlaceholder(it))
            assertEquals("notError=$it", false, LatencyQuality.isErrorDisplay(it))
        }
        listOf("42 ms", "250 毫秒").forEach {
            assertEquals("ok=$it", false, LatencyQuality.isErrorDisplay(it))
        }
        listOf("超时", "Timeout", "Connection Refused", "HTTP 502", "认证失败").forEach {
            assertEquals("err=$it", true, LatencyQuality.isErrorDisplay(it))
        }
    }
    @Test
    fun qualityUsesP95JitterLossAndRouteStabilityTogether() {
        val clean = QualityCalculator.compute(p95Ms = 145L, httpP95Ms = 45L, totalJitterMs = 12L, httpJitterMs = 3L, lossPercent = 0.0, exitChanges = 0)
        val degraded = QualityCalculator.compute(p95Ms = 700L, httpP95Ms = 350L, totalJitterMs = 100L, httpJitterMs = 80L, lossPercent = 5.0, exitChanges = 4)

        assertEquals(5, clean.stars)
        assertEquals(100, clean.score)
        assertEquals(2, degraded.stars)
        assertEquals(0xFFF59E0B.toInt(), degraded.colorInt)
        assertEquals(true, degraded.score in 40..59)
    }

    @Test
    fun allFailedProbesAreBadRatherThanUnknown() {
        val score = QualityCalculator.compute(p95Ms = -1L, httpP95Ms = -1L, totalJitterMs = -1L, httpJitterMs = -1L, lossPercent = 100.0, exitChanges = 0)

        assertEquals(1, score.stars)
        assertEquals(0, score.score)
        assertEquals(0xFFEF4444.toInt(), score.colorInt)
    }

    @Test
    fun missingJitterDoesNotPenalizeSingleSuccessfulProbe() {
        val score = QualityCalculator.compute(p95Ms = 40L, httpP95Ms = 20L, totalJitterMs = -1L, httpJitterMs = -1L, lossPercent = 0.0, exitChanges = 0)

        assertEquals(5, score.stars)
        assertEquals(100, score.score)
    }

    @Test
    fun noMeasurementsRemainUnknown() {
        val score = QualityCalculator.compute(
            p95Ms = -1L,
            httpP95Ms = -1L,
            totalJitterMs = -1L,
            httpJitterMs = -1L,
            lossPercent = 0.0,
            exitChanges = 0,
        )
        assertEquals(0, score.stars)
        assertEquals(-1, score.score)
    }

}
