package app.fjj.stun.repo

import android.graphics.Color

/**
 * Selects the text color with the strongest worst-case WCAG contrast across a solid
 * background or sampled gradient. Image backgrounds use a fixed dark scrim instead.
 */
object ProfileBackgroundContrast {
    const val IMAGE_SCRIM_ALPHA = 148 // 58%; keeps white text legible over bright photos.

    fun textColor(startColor: Int, endColor: Int = startColor, gradient: Boolean = false): Int {
        val samples = if (gradient) {
            (0..8).map { index ->
                val fraction = index / 8f
                Color.rgb(
                    (Color.red(startColor) + (Color.red(endColor) - Color.red(startColor)) * fraction).toInt(),
                    (Color.green(startColor) + (Color.green(endColor) - Color.green(startColor)) * fraction).toInt(),
                    (Color.blue(startColor) + (Color.blue(endColor) - Color.blue(startColor)) * fraction).toInt()
                )
            }
        } else listOf(startColor)

        fun linear(channel: Int): Double {
            val value = channel / 255.0
            return if (value <= 0.04045) value / 12.92 else Math.pow((value + 0.055) / 1.055, 2.4)
        }
        fun luminance(color: Int): Double =
            0.2126 * linear(Color.red(color)) +
                0.7152 * linear(Color.green(color)) +
                0.0722 * linear(Color.blue(color))

        val values = samples.map(::luminance)
        val worstWhite = values.minOf { 1.05 / (it + 0.05) }
        val worstBlack = values.minOf { (it + 0.05) / 0.05 }
        return if (worstWhite >= worstBlack) Color.WHITE else Color.BLACK
    }
}
