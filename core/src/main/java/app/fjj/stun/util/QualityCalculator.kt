package app.fjj.stun.util

import android.graphics.Color
import kotlin.math.roundToInt

/** A rolling score that accounts for end-to-end setup time and tunneled HTTP quality. */
data class QualityScore(
    val stars: Int,
    val colorInt: Int,
    /** 0..100 composite score; -1 means there is not enough measurement data. */
    val score: Int = -1,
) {
    companion object {
        val unknown = QualityScore(0, Color.GRAY, -1)
    }
}

object QualityCalculator {
    private const val COLOR_GOOD = 0xFF10B981.toInt()
    private const val COLOR_WARN = 0xFFF59E0B.toInt()
    private const val COLOR_BAD = 0xFFEF4444.toInt()

    // End-to-end time captures what users wait for; HTTP metrics independently detect
    // a slow established tunnel. Handshake is reported separately, not double-counted.
    private const val TOTAL_P95_WEIGHT = 0.30
    private const val HTTP_P95_WEIGHT = 0.25
    private const val HTTP_JITTER_WEIGHT = 0.15
    private const val TOTAL_JITTER_WEIGHT = 0.10
    private const val LOSS_WEIGHT = 0.10
    private const val ROUTE_STABILITY_WEIGHT = 0.10

    /**
     * Total P95: full credit <=150ms, zero >=1200ms (includes SSH setup + HTTP).
     * HTTP P95: full credit <=80ms, zero >=800ms.
     * HTTP jitter: full credit <=10ms, zero >=200ms.
     * Total jitter: full credit <=15ms, zero >=250ms.
     * Loss: full credit <=0.5%, zero >=10%.
     * SSH handshake is also reported as its own P95/average/jitter diagnostic.
     * Missing jitter is neutral until at least two successful samples exist.
     */
    fun compute(
        p95Ms: Long,
        httpP95Ms: Long,
        totalJitterMs: Long,
        httpJitterMs: Long,
        lossPercent: Double,
        exitChanges: Int,
    ): QualityScore {
        if (p95Ms < 0L) {
            if (lossPercent < 100.0) return QualityScore.unknown
            return QualityScore(1, COLOR_BAD, 0)
        }

        val total = descendingScore(p95Ms.toDouble(), good = 150.0, bad = 1200.0)
        val http = if (httpP95Ms < 0L) 100.0 else
            descendingScore(httpP95Ms.toDouble(), good = 80.0, bad = 800.0)
        val httpJitter = if (httpJitterMs < 0L) 100.0 else
            descendingScore(httpJitterMs.toDouble(), good = 10.0, bad = 200.0)
        val totalJitter = if (totalJitterMs < 0L) 100.0 else
            descendingScore(totalJitterMs.toDouble(), good = 15.0, bad = 250.0)
        val loss = descendingScore(lossPercent.coerceIn(0.0, 100.0), good = 0.5, bad = 10.0)
        val routeStability = (100.0 - exitChanges.coerceAtLeast(0) * 10.0).coerceAtLeast(0.0)

        val score = (
            total * TOTAL_P95_WEIGHT +
                http * HTTP_P95_WEIGHT +
                httpJitter * HTTP_JITTER_WEIGHT +
                totalJitter * TOTAL_JITTER_WEIGHT +
                loss * LOSS_WEIGHT +
                routeStability * ROUTE_STABILITY_WEIGHT
            ).roundToInt().coerceIn(0, 100)

        val stars = when {
            score >= 90 -> 5
            score >= 75 -> 4
            score >= 60 -> 3
            score >= 40 -> 2
            else -> 1
        }
        val color = when (stars) {
            in 4..5 -> COLOR_GOOD
            in 2..3 -> COLOR_WARN
            else -> COLOR_BAD
        }
        return QualityScore(stars, color, score)
    }

    private fun descendingScore(value: Double, good: Double, bad: Double): Double {
        if (!value.isFinite()) return 0.0
        if (value <= good) return 100.0
        if (value >= bad) return 0.0
        return (bad - value) * 100.0 / (bad - good)
    }

    /** Mean absolute difference between adjacent successful samples. */
    fun jitter(samples: List<Long>): Long {
        if (samples.size < 2) return 0L
        var sum = 0L
        var prev = samples[0]
        for (i in 1 until samples.size) {
            sum += kotlin.math.abs(samples[i] - prev)
            prev = samples[i]
        }
        return sum / (samples.size - 1)
    }
}
