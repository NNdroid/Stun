package app.fjj.stun.repo

import android.graphics.Color
import org.junit.Assert.assertEquals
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
    fun `image scrim is strong enough for white foreground text`() {
        assertEquals(148, ProfileBackgroundContrast.IMAGE_SCRIM_ALPHA)
    }
}
