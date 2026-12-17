package app.fjj.stun.repo

import android.graphics.Bitmap
import android.graphics.Color
import java.util.WeakHashMap

/**
 * Selects foreground colors that remain legible across a solid background,
 * sampled gradient, or custom image with its TV readability scrim applied.
 */
object ProfileBackgroundContrast {
    const val IMAGE_SCRIM_ALPHA = 148 // 58%; keeps white text legible over bright photos.

    private val focusPalette = intArrayOf(
        Color.WHITE,
        Color.BLACK,
        Color.rgb(0, 229, 255),   // cyan
        Color.rgb(255, 234, 0),   // yellow
        Color.rgb(255, 61, 154),  // magenta
        Color.rgb(124, 255, 0),   // lime
        Color.rgb(255, 145, 0),   // amber
        Color.rgb(41, 98, 255),   // vivid blue
    )

    fun textColor(startColor: Int, endColor: Int = startColor, gradient: Boolean = false): Int {
        val samples = if (gradient) sampleGradient(startColor, endColor) else intArrayOf(startColor)
        val worstWhite = samples.minOf { contrastRatio(Color.WHITE, it) }
        val worstBlack = samples.minOf { contrastRatio(Color.BLACK, it) }
        return if (worstWhite >= worstBlack) Color.WHITE else Color.BLACK
    }

    /**
     * Picks the focus/selection ring from a color-vision-independent high-contrast palette.
     * The winner maximizes its *minimum* WCAG contrast against every supplied background
     * sample, rather than matching only an average color or hard-coding the brand amber.
     */
    fun focusColor(backgroundSamples: IntArray): Int {
        if (backgroundSamples.isEmpty()) return Color.WHITE
        val opaqueSamples = backgroundSamples.map(::compositeOverCardSurface).toIntArray()
        return focusPalette.maxByOrNull { candidate ->
            opaqueSamples.minOf { contrastRatio(candidate, it) }
        } ?: Color.WHITE
    }

    fun focusColor(startColor: Int, endColor: Int = startColor, gradient: Boolean = false): Int =
        focusColor(if (gradient) sampleGradient(startColor, endColor) else intArrayOf(startColor))

    private val imageFocusCache = WeakHashMap<Bitmap, Int>()

    /**
     * Samples the source image across its full area and applies the same black scrim used by
     * the TV ImageView before choosing a ring color. A small fixed grid avoids scanning large
     * user images on the UI thread while still covering bright/dark regions.
     */
    fun imageFocusColor(bitmap: Bitmap): Int {
        if (bitmap.width <= 0 || bitmap.height <= 0) return Color.WHITE
        synchronized(imageFocusCache) {
            imageFocusCache[bitmap]?.let { return it }
        }
        val samples = IntArray(9 * 9)
        var index = 0
        for (row in 0 until 9) {
            val y = ((row + 0.5f) * bitmap.height / 9f).toInt().coerceIn(0, bitmap.height - 1)
            for (column in 0 until 9) {
                val x = ((column + 0.5f) * bitmap.width / 9f).toInt().coerceIn(0, bitmap.width - 1)
                samples[index++] = applyBlackScrim(bitmap.getPixel(x, y), IMAGE_SCRIM_ALPHA)
            }
        }
        return focusColor(samples).also { resolved ->
            synchronized(imageFocusCache) {
                imageFocusCache[bitmap] = resolved
            }
        }
    }

    fun contrastRatio(firstColor: Int, secondColor: Int): Double {
        val first = luminance(firstColor)
        val second = luminance(secondColor)
        val lighter = maxOf(first, second)
        val darker = minOf(first, second)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun sampleGradient(startColor: Int, endColor: Int): IntArray =
        IntArray(17) { index ->
            val fraction = index / 16f
            Color.rgb(
                (Color.red(startColor) + (Color.red(endColor) - Color.red(startColor)) * fraction).toInt(),
                (Color.green(startColor) + (Color.green(endColor) - Color.green(startColor)) * fraction).toInt(),
                (Color.blue(startColor) + (Color.blue(endColor) - Color.blue(startColor)) * fraction).toInt()
            )
        }

    private fun compositeOverCardSurface(color: Int): Int {
        // The TV card surface is white; transparent custom colors reveal it underneath.
        val imageAlpha = Color.alpha(color) / 255f
        return Color.rgb(
            (Color.red(color) * imageAlpha + 255f * (1f - imageAlpha)).toInt(),
            (Color.green(color) * imageAlpha + 255f * (1f - imageAlpha)).toInt(),
            (Color.blue(color) * imageAlpha + 255f * (1f - imageAlpha)).toInt()
        )
    }

    private fun applyBlackScrim(color: Int, alpha: Int): Int {
        val opaqueColor = compositeOverCardSurface(color)
        val remaining = 1f - alpha.coerceIn(0, 255) / 255f
        return Color.rgb(
            (Color.red(opaqueColor) * remaining).toInt(),
            (Color.green(opaqueColor) * remaining).toInt(),
            (Color.blue(opaqueColor) * remaining).toInt()
        )
    }

    private fun luminance(color: Int): Double {
        fun linear(channel: Int): Double {
            val value = channel / 255.0
            return if (value <= 0.04045) value / 12.92 else Math.pow((value + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * linear(Color.red(color)) +
            0.7152 * linear(Color.green(color)) +
            0.0722 * linear(Color.blue(color))
    }
}
