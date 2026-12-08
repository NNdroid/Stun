package app.fjj.stun.repo

import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ProfileBackgroundContrastTest {
    @Test
    fun `dark solid backgrounds select white text`() {
        assertEquals(Color.WHITE, ProfileBackgroundContrast.textColor(Color.rgb(18, 28, 42)))
    }

    @Test
    fun `light solid backgrounds select black text`() {
        assertEquals(Color.BLACK, ProfileBackgroundContrast.textColor(Color.rgb(242, 242, 242)))
    }

    @Test
    fun `gradient contrast considers the full range instead of only the midpoint`() {
        assertEquals(Color.BLACK, ProfileBackgroundContrast.textColor(Color.rgb(238, 238, 238), Color.rgb(184, 184, 184), true))
        assertEquals(Color.WHITE, ProfileBackgroundContrast.textColor(Color.rgb(24, 32, 44), Color.rgb(72, 82, 96), true))
    }


    @Test
    fun `focus ring chooses a high contrast color for custom solid backgrounds`() {
        val backgrounds = intArrayOf(Color.rgb(255, 152, 0), Color.rgb(255, 235, 59))
        val ring = ProfileBackgroundContrast.focusColor(backgrounds)
        assertTrue(backgrounds.all { ProfileBackgroundContrast.contrastRatio(ring, it) >= 4.5 })
    }

    @Test
    fun `focus ring considers every gradient stop sample instead of only one endpoint`() {
        val start = Color.rgb(18, 28, 42)
        val end = Color.rgb(245, 190, 72)
        val ring = ProfileBackgroundContrast.focusColor(start, end, gradient = true)
        val samples = (0..16).map { index ->
            val fraction = index / 16f
            Color.rgb(
                (Color.red(start) + (Color.red(end) - Color.red(start)) * fraction).toInt(),
                (Color.green(start) + (Color.green(end) - Color.green(start)) * fraction).toInt(),
                (Color.blue(start) + (Color.blue(end) - Color.blue(start)) * fraction).toInt()
            )
        }
        val ringWorstCase = samples.minOf { ProfileBackgroundContrast.contrastRatio(ring, it) }
        val bestBlackOrWhite = maxOf(
            samples.minOf { ProfileBackgroundContrast.contrastRatio(Color.BLACK, it) },
            samples.minOf { ProfileBackgroundContrast.contrastRatio(Color.WHITE, it) }
        )
        assertTrue(ringWorstCase >= bestBlackOrWhite)
    }

    @Test
    fun `image focus ring evaluates image colors after the TV scrim`() {
        val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.rgb(255, 220, 40))
        val ring = ProfileBackgroundContrast.imageFocusColor(bitmap)
        val remaining = 1f - ProfileBackgroundContrast.IMAGE_SCRIM_ALPHA / 255f
        val scrimmed = Color.rgb((255 * remaining).toInt(), (220 * remaining).toInt(), (40 * remaining).toInt())
        assertTrue(ProfileBackgroundContrast.contrastRatio(ring, scrimmed) >= 4.5)
        bitmap.recycle()
    }

    @Test
    fun `transparent image pixels are sampled over the TV card surface`() {
        val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.TRANSPARENT)
        val ring = ProfileBackgroundContrast.imageFocusColor(bitmap)
        val remaining = 1f - ProfileBackgroundContrast.IMAGE_SCRIM_ALPHA / 255f
        val visibleSurface = Color.rgb(
            (255 * remaining).toInt(),
            (255 * remaining).toInt(),
            (255 * remaining).toInt()
        )
        assertEquals(ProfileBackgroundContrast.focusColor(visibleSurface), ring)
        bitmap.recycle()
    }

    @Test
    fun `image scrim is strong enough for white foreground text`() {
        assertEquals(148, ProfileBackgroundContrast.IMAGE_SCRIM_ALPHA)
    }
}
