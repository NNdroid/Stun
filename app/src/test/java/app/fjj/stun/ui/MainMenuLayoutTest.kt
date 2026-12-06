package app.fjj.stun.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class MainMenuLayoutTest {
    @Test
    fun `portrait phone keeps the compact menu width`() {
        assertEquals(320, MainMenuLayout.sideSheetWidthPx(windowWidthDp = 393, density = 1f))
    }

    @Test
    fun `landscape phone expands the side menu horizontally`() {
        // 780dp landscape window -> 64% width, rather than the previous fixed 320dp.
        assertEquals(499, MainMenuLayout.sideSheetWidthPx(windowWidthDp = 780, density = 1f))
    }

    @Test
    fun `large windows cap the side menu width`() {
        assertEquals(680, MainMenuLayout.sideSheetWidthPx(windowWidthDp = 1440, density = 1f))
    }

    @Test
    fun `narrow split screen never exceeds its available width`() {
        assertEquals(276, MainMenuLayout.sideSheetWidthPx(windowWidthDp = 300, density = 1f))
    }

    @Test
    fun `width is converted using the current window density`() {
        assertEquals(998, MainMenuLayout.sideSheetWidthPx(windowWidthDp = 780, density = 2f))
    }
}
