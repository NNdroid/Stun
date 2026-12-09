package app.fjj.stun.util

import android.graphics.Color
import kotlin.math.roundToInt

/** A rolling, multi-metric connection quality score. */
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

    private const val LATENCY_WEIGHT = 0.35
    private const val JITTER_WEIGHT = 0.25
    private const val LOSS_WEIGHT = 0.30
    private const val ROUTE_STABILITY_WEIGHT = 0.10

    /**
     * Score the rolling window rather than the newest RTT alone.
     *
     * P95 RTT: 50ms or less is full credit; 500ms or more is zero.
     * Jitter: 5ms or less is full credit; 150ms or more is zero.
     * Loss: 0.5% or less is full credit; 10% or more is zero.
     * Exit changes reduce only the route-stability component (10% of the total).
     * A missing jitter sample is neutral; a window with no successful probe is bad.
     */
    fun compute(
        p95Ms: Long,
        jitterMs: Long,
        lossPercent: Double,
        exitChanges: Int,
    ): QualityScore {
        if (p95Ms < 0L) {
            if (lossPercent < 100.0) return QualityScore.unknown
            return QualityScore(1, COLOR_BAD, 0)
        }

        val latency = descendingScore(p95Ms.toDouble(), good = 50.0, bad = 500.0)
        val jitter = if (jitterMs < 0L) 100.0 else
            descendingScore(jitterMs.toDouble(), good = 5.0, bad = 150.0)
        val loss = descendingScore(lossPercent.coerceIn(0.0, 100.0), good = 0.5, bad = 10.0)
        val routeStability = (100.0 - exitChanges.coerceAtLeast(0) * 10.0).coerceAtLeast(0.0)

        val score = (
            latency * LATENCY_WEIGHT +
                jitter * JITTER_WEIGHT +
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

    /** Mean absolute difference between adjacent successful RTT samples. */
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
