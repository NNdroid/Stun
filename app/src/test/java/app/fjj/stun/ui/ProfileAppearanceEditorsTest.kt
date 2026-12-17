package app.fjj.stun.ui

import android.app.Application
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import app.fjj.stun.R
import app.fjj.stun.core.R as CoreR
import app.fjj.stun.repo.Profile
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.chip.Chip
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
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "zh-rCN-w393dp-h851dp-xhdpi")
class ProfileAppearanceEditorsTest {

    private fun measureRealListCardSize(activity: ProfileEditActivity): Pair<Int, Int> {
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
        val windowWidth = activity.resources.displayMetrics.widthPixels
        val marginHorizontal = activity.resources.getDimensionPixelSize(R.dimen.space_3) * 2
        val columnWidth = (windowWidth / app.fjj.stun.util.GridSpans.columnCount(
            availableWidthPx = windowWidth,
            minColumnWidthPx = activity.resources.getDimensionPixelSize(CoreR.dimen.node_grid_min_column),
            minGridWidthPx = activity.resources.getDimensionPixelSize(CoreR.dimen.node_grid_min_width),
        )) - marginHorizontal
        holder.itemView.measure(
            View.MeasureSpec.makeMeasureSpec(columnWidth, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        return holder.itemView.measuredWidth to holder.itemView.measuredHeight
    }

    private fun findAllChips(root: View): List<Chip> {
        val out = mutableListOf<Chip>()
        fun walk(v: View) {
            if (v is Chip) out += v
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

    private fun assertControlsNeverTruncated(container: View, widthPx: Int) {
        container.measure(
            View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        container.layout(0, 0, container.measuredWidth, container.measuredHeight)

        fun walk(view: View) {
            if (view.visibility != View.VISIBLE) return
            if (view is TextView && !view.text.isNullOrBlank()) {
                val layout = view.layout
                if (layout != null && layout.lineCount > 0) {
                    val lastLine = layout.lineCount - 1
                    assertEquals(
                        "Control '${view.text}' was horizontally ellipsized (width=${view.measuredWidth})",
                        0,
                        layout.getEllipsisCount(lastLine),
                    )
                    assertTrue(
                        "Control '${view.text}' was vertically clipped: measuredHeight=${view.measuredHeight}, textHeight=${layout.height}",
                        view.measuredHeight >= layout.height,
                    )
                }
            }
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) walk(view.getChildAt(i))
            }
        }
        walk(container)
    }

    @Test
    fun `avatar editor renders real device node card size and updates emoji live without truncation`() {
        val controller = Robolectric.buildActivity(ProfileEditActivity::class.java, Intent())
        val activity = controller.setup().get()
        shadowOf(android.os.Looper.getMainLooper()).idle()

        val (realCardWidth, realCardHeight) = measureRealListCardSize(activity)

        activity.findViewById<View>(R.id.btn_profile_icon).performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()

        val dialog = ShadowDialog.getLatestDialog() as BottomSheetDialog
        assertNotNull("Avatar editor BottomSheetDialog should open", dialog)
        val sheetRoot = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)!!
        assertControlsNeverTruncated(sheetRoot, activity.resources.displayMetrics.widthPixels)

        val cardView = dialog.findViewById<View>(R.id.card_view)!!
        val avatarLetter = dialog.findViewById<TextView>(R.id.tv_avatar_letter)!!
        val tvStats = dialog.findViewById<TextView>(R.id.tv_stats)!!
        assertEquals("Preview card width should match real device list card width", realCardWidth, cardView.measuredWidth)
        assertEquals("Preview card height should match real node card wrap_content height", realCardHeight, cardView.measuredHeight)
        assertEquals(View.VISIBLE, tvStats.visibility)

        val emojiChip = findAllChips(sheetRoot).first { it.id == R.id.chip_icon_emoji }
        emojiChip.performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()

        assertEquals(dialog, ShadowDialog.getLatestDialog())
        assertControlsNeverTruncated(sheetRoot, activity.resources.displayMetrics.widthPixels)

        fun findTextView(v: View, text: String): TextView? {
            if (v is TextView && v.text?.toString() == text) return v
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) {
                    findTextView(v.getChildAt(i), text)?.let { return it }
                }
            }
            return null
        }
        val rocketChip = findTextView(sheetRoot, "🚀")
        assertNotNull("Inline emoji preset chip should be present", rocketChip)
        rocketChip!!.performClick()
        assertEquals("🚀", avatarLetter.text.toString())

        dialog.dismiss()
    }

    @Test
    fun `background editor uses real device node card size and shows untruncated gradient controls`() {
        val controller = Robolectric.buildActivity(ProfileEditActivity::class.java, Intent())
        val activity = controller.setup().get()
        shadowOf(android.os.Looper.getMainLooper()).idle()

        val (realCardWidth, realCardHeight) = measureRealListCardSize(activity)

        activity.findViewById<View>(R.id.btn_profile_background).performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()

        val dialog = ShadowDialog.getLatestDialog() as BottomSheetDialog
        assertNotNull("Background editor BottomSheetDialog should open", dialog)
        val sheetRoot = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)!!
        assertControlsNeverTruncated(sheetRoot, activity.resources.displayMetrics.widthPixels)

        val cardView = dialog.findViewById<View>(R.id.card_view)!!
        assertEquals(
            "Background editor preview card width must match real node card width",
            realCardWidth,
            cardView.measuredWidth,
        )
        assertEquals(
            "Background editor preview card height must match real node card height",
            realCardHeight,
            cardView.measuredHeight,
        )

        val gradientChip = findAllChips(sheetRoot).first { it.id == R.id.chip_bg_gradient }
        gradientChip.performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()

        assertControlsNeverTruncated(sheetRoot, activity.resources.displayMetrics.widthPixels)
        val sliders = findAllSliders(sheetRoot)
        assertTrue("Gradient mode should display Material Slider for direction", sliders.any { it.visibility == View.VISIBLE && it.valueTo == 360f })

        dialog.dismiss()
    }

    @Test
    fun `image and url modes in both sheets show full text without truncation`() {
        val controller = Robolectric.buildActivity(ProfileEditActivity::class.java, Intent())
        val activity = controller.setup().get()
        shadowOf(android.os.Looper.getMainLooper()).idle()

        val width = activity.resources.displayMetrics.widthPixels

        // Avatar sheet: image & url modes
        activity.findViewById<View>(R.id.btn_profile_icon).performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val iconDialog = ShadowDialog.getLatestDialog() as BottomSheetDialog
        val iconRoot = iconDialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)!!
        findAllChips(iconRoot).first { it.id == R.id.chip_icon_image }.performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertControlsNeverTruncated(iconRoot, width)
        findAllChips(iconRoot).first { it.id == R.id.chip_icon_url }.performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertControlsNeverTruncated(iconRoot, width)
        iconDialog.dismiss()
        shadowOf(android.os.Looper.getMainLooper()).idle()

        // Background sheet: solid, image & url modes
        activity.findViewById<View>(R.id.btn_profile_background).performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val bgDialog = ShadowDialog.getLatestDialog() as BottomSheetDialog
        val bgRoot = bgDialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)!!
        listOf(R.id.chip_bg_solid, R.id.chip_bg_image, R.id.chip_bg_url).forEach { chipId ->
            findAllChips(bgRoot).first { it.id == chipId }.performClick()
            shadowOf(android.os.Looper.getMainLooper()).idle()
            assertControlsNeverTruncated(bgRoot, width)
        }
        bgDialog.dismiss()
    }
}
