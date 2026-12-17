package app.fjj.stun.ui

import android.app.Application
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import app.fjj.stun.R
import app.fjj.stun.core.R as CoreR
import app.fjj.stun.repo.Profile
import com.google.android.material.button.MaterialButton
import com.google.android.material.slider.Slider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "zh-rCN-w393dp-h851dp-xhdpi")
class ProfileAppearanceEditorsTest {

    private fun measureRealListCardHeight(activity: ProfileEditActivity): Int {
        val adapter = ProfileAdapter(
            selectedProfileId = null,
            onProfileClick = {},
            onEditClick = {},
            onDeleteClick = {},
            onShareClick = {},
            onPushToTvClick = {},
            onFavoriteToggle = {},
            onOrderChanged = {},
        )
        val sample = Profile().apply {
            id = "preview-ref"
            name = activity.getString(CoreR.string.profile_background_preview)
            sshAddr = "198.51.100.1:443"
            user = "root"
            totalTx = 1_500_000L
            totalRx = 5_400_000L
        }
        adapter.submitList(listOf(sample))
        adapter.updateDelay(sample.id, activity.getString(CoreR.string.latency_format, 42))
        val parent = FrameLayout(activity)
        val holder = adapter.onCreateViewHolder(parent, 0)
        adapter.onBindViewHolder(holder, 0)
        val width = activity.resources.displayMetrics.widthPixels
        holder.itemView.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        return holder.itemView.measuredHeight
    }

    private fun findAllButtons(root: View): List<MaterialButton> {
        val out = mutableListOf<MaterialButton>()
        fun walk(v: View) {
            if (v is MaterialButton) out += v
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
        }
        walk(root)
        return out
    }

    private fun findAllSliders(root: View): List<Slider> {
        val out = mutableListOf<Slider>()
        fun walk(v: View) {
            if (v is Slider) out += v
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
        }
        walk(root)
        return out
    }

    @Test
    fun `avatar editor renders real device node card height and updates emoji live`() {
        val controller = Robolectric.buildActivity(ProfileEditActivity::class.java, Intent())
        val activity = controller.setup().get()
        shadowOf(android.os.Looper.getMainLooper()).idle()

        val realCardHeight = measureRealListCardHeight(activity)

        activity.findViewById<View>(R.id.btn_profile_icon).performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()

        val dialog = ShadowAlertDialog.getLatestDialog() as AlertDialog
        assertNotNull("Avatar editor dialog should open", dialog)
        val cardView = dialog.findViewById<View>(R.id.card_view)!!
        val avatarLetter = dialog.findViewById<TextView>(R.id.tv_avatar_letter)!!
        val tvStats = dialog.findViewById<TextView>(R.id.tv_stats)!!
        assertEquals("Preview card should match real node card wrap_content height", realCardHeight, cardView.height.takeIf { it > 0 } ?: run {
            cardView.measure(
                View.MeasureSpec.makeMeasureSpec(activity.resources.displayMetrics.widthPixels, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            )
            cardView.measuredHeight
        })
        assertEquals(View.VISIBLE, tvStats.visibility)

        // Tap "选择 Emoji" inside the dialog: inline emoji picker appears without opening a second dialog
        val root = dialog.window!!.decorView
        val emojiBtn = findAllButtons(root).first { it.text.toString() == activity.getString(CoreR.string.profile_icon_emoji) }
        emojiBtn.performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()

        assertEquals(dialog, ShadowAlertDialog.getLatestDialog())
        // Tap quick emoji chip "🚀" and confirm preview card updates immediately
        fun findTextView(v: View, text: String): TextView? {
            if (v is TextView && v.text?.toString() == text) return v
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) {
                    findTextView(v.getChildAt(i), text)?.let { return it }
                }
            }
            return null
        }
        val rocketChip = findTextView(root, "🚀")
        assertNotNull("Inline emoji preset chip should be present", rocketChip)
        rocketChip!!.performClick()
        assertEquals("🚀", avatarLetter.text.toString())

        dialog.dismiss()
    }

    @Test
    fun `background editor uses real device node card height instead of tall 16x9 banner`() {
        val controller = Robolectric.buildActivity(ProfileEditActivity::class.java, Intent())
        val activity = controller.setup().get()
        shadowOf(android.os.Looper.getMainLooper()).idle()

        val realCardHeight = measureRealListCardHeight(activity)

        activity.findViewById<View>(R.id.btn_profile_background).performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()

        val dialog = ShadowAlertDialog.getLatestDialog() as AlertDialog
        assertNotNull("Background editor dialog should open", dialog)
        val cardView = dialog.findViewById<View>(R.id.card_view)!!
        cardView.measure(
            View.MeasureSpec.makeMeasureSpec(activity.resources.displayMetrics.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        assertEquals(
            "Background editor preview card height must match real node card height",
            realCardHeight,
            cardView.measuredHeight,
        )

        // Switching to Gradient reveals Material Sliders without crashing
        val root = dialog.window!!.decorView
        val gradientBtn = findAllButtons(root).first { it.text.toString() == activity.getString(CoreR.string.profile_background_gradient) }
        gradientBtn.performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()

        val sliders = findAllSliders(root)
        assertTrue("Gradient mode should display Material Slider for direction", sliders.any { it.visibility == View.VISIBLE && it.valueTo == 360f })

        dialog.dismiss()
    }
}
