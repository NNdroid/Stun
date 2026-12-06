package app.fjj.stun.ui

import kotlin.math.roundToInt

/**
 * Window-aware sizing for the main navigation side sheet.
 *
 * Keep the compact two-column content on phone-sized windows, but let it use
 * more horizontal room in landscape and multi-window layouts instead of
 * clipping at the old fixed 320dp root width.
 */
internal object MainMenuLayout {
    private const val MIN_WIDTH_DP = 320
    private const val MAX_WIDTH_DP = 680
    private const val WINDOW_WIDTH_FRACTION = 0.64f
    private const val HORIZONTAL_SAFE_MARGIN_DP = 24

    fun sideSheetWidthPx(windowWidthDp: Int, density: Float): Int {
        val safeDensity = density.coerceAtLeast(0.1f)
        val availableWidthDp = (windowWidthDp - HORIZONTAL_SAFE_MARGIN_DP).coerceAtLeast(1)
        val preferredWidthDp = (windowWidthDp * WINDOW_WIDTH_FRACTION)
            .roundToInt()
            .coerceAtLeast(MIN_WIDTH_DP)
        val widthDp = minOf(MAX_WIDTH_DP, availableWidthDp, preferredWidthDp)
        return (widthDp * safeDensity).roundToInt()
    }
}
