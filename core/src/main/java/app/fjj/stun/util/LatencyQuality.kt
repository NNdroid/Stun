package app.fjj.stun.util

/**
 * Shared latency quality thresholds for every client surface.
 *
 * The displayed text is localized, so parse only the complete numeric latency
 * form ("123 ms" or "123 毫秒"). Error messages containing digits must remain
 * UNKNOWN rather than accidentally receiving a latency color.
 */
object LatencyQuality {
    enum class Level { GOOD, FAIR, POOR, UNKNOWN }

    private val formattedLatency = Regex("""^\s*(\d+)\s*(?:ms|毫秒)\s*$""", RegexOption.IGNORE_CASE)

    fun classify(display: String?): Level {
        if (display.isNullOrBlank()) return Level.UNKNOWN
        val match = formattedLatency.matchEntire(display) ?: return Level.UNKNOWN
        val millis = match.groupValues[1].toLongOrNull() ?: return Level.UNKNOWN
        if (millis <= 0L) return Level.UNKNOWN
        return when {
            millis < 200L -> Level.GOOD
            millis < 500L -> Level.FAIR
            else -> Level.POOR
        }
    }
}
