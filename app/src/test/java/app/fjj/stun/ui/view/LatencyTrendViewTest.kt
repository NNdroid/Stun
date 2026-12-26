package app.fjj.stun.ui.view

import android.app.Activity
import android.app.Application
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.ContextThemeWrapper
import app.fjj.stun.R
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "en-rUS-w393dp-h851dp-xhdpi")
class LatencyTrendViewTest {

    private fun createView(nightMode: Int): LatencyTrendView {
        val controller = Robolectric.buildActivity(Activity::class.java)
        val activity = controller.get()
        val config = Configuration(activity.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or nightMode
        }
        val themed = ContextThemeWrapper(activity.createConfigurationContext(config), R.style.Theme_Stun)
        controller.setup()
        return LatencyTrendView(themed)
    }

    private fun drawToBitmap(view: LatencyTrendView): Bitmap {
        val width = 800
        val height = 240
        view.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(width, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(height, android.view.View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, width, height)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        view.draw(canvas)
        return bitmap
    }

    private fun hasNonTransparentPixel(bitmap: Bitmap): Boolean {
        return try {
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            pixels.any { (it ushr 24) > 0 }
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun rendersEmptySingleFlatAndVaryingSamplesAcrossThemes() {
        for (nightMode in listOf(Configuration.UI_MODE_NIGHT_NO, Configuration.UI_MODE_NIGHT_YES)) {
            val view = createView(nightMode)

            // Empty
            view.setSamples(emptyList())
            assertTrue(hasNonTransparentPixel(drawToBitmap(view)))

            // Negative values filtered safely -> empty baseline
            view.setSamples(listOf(-1L, -5L))
            assertTrue(hasNonTransparentPixel(drawToBitmap(view)))

            // Single sample
            view.setSamples(listOf(48L))
            assertTrue(hasNonTransparentPixel(drawToBitmap(view)))

            // Flat series
            view.setSamples(listOf(120L, 120L, 120L, 120L))
            assertTrue(hasNonTransparentPixel(drawToBitmap(view)))

            // Fair + Poor range spike
            view.setSamples(listOf(38L, 45L, 260L, 540L, 190L, 65L))
            assertTrue(hasNonTransparentPixel(drawToBitmap(view)))
        }
    }
}
