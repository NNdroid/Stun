package app.fjj.stun.repo

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Rect
import android.widget.ImageView
import app.fjj.stun.core.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ProfileBackgroundFocusCropTest {

    @Test
    fun focalPointControlsCoverCropAndClampsAtImageEdges() {
        val view = ImageView(RuntimeEnvironment.getApplication())
        val bitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        view.layout(0, 0, 200, 100)

        ProfileBackgroundManager.setFocusCrop(view, bitmap, 0.5f, 0.75f)
        val values = FloatArray(9)
        view.imageMatrix.getValues(values)
        assertEquals(2f, values[Matrix.MSCALE_X], 0.0001f)
        assertEquals(2f, values[Matrix.MSCALE_Y], 0.0001f)
        assertEquals(0f, values[Matrix.MTRANS_X], 0.0001f)
        assertEquals(-100f, values[Matrix.MTRANS_Y], 0.0001f)

        ProfileBackgroundManager.setFocusCrop(view, bitmap, 1f, 0f)
        view.imageMatrix.getValues(values)
        assertEquals(0f, values[Matrix.MTRANS_X], 0.0001f)
        assertEquals(0f, values[Matrix.MTRANS_Y], 0.0001f)
        assertEquals(ImageView.ScaleType.MATRIX, view.scaleType)

        ProfileBackgroundManager.setFocusCrop(view, null)
        assertNull(view.drawable)
        assertEquals(ImageView.ScaleType.CENTER_CROP, view.scaleType)
        assertTrue(view.getTag(R.id.profile_background_focus_crop_listener) == null)
        bitmap.recycle()
    }
    @Test
    fun canonicalBackgroundCropUses16By9AndHonorsFocalPoint() {
        assertEquals(
            Rect(0, 150, 1600, 1050),
            ProfileBackgroundManager.calculateCropRect(1600, 1200, 0.5f, 0.5f)
        )
        assertEquals(
            Rect(0, 0, 1080, 607),
            ProfileBackgroundManager.calculateCropRect(1080, 1920, 0.5f, 0f)
        )
        assertEquals(
            Rect(0, 1313, 1080, 1920),
            ProfileBackgroundManager.calculateCropRect(1080, 1920, 0.5f, 1f)
        )
        assertEquals(
            Rect(0, 0, 1920, 1080),
            ProfileBackgroundManager.calculateCropRect(1920, 1080)
        )
    }

}
