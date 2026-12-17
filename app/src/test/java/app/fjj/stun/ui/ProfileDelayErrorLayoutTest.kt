package app.fjj.stun.ui

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import app.fjj.stun.R
import app.fjj.stun.core.R as CoreR
import app.fjj.stun.repo.Profile
import app.fjj.stun.util.LatencyQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "en-rUS-w393dp-h851dp-xhdpi")
class ProfileDelayErrorLayoutTest {

    private fun themedContext(nightMode: Int = Configuration.UI_MODE_NIGHT_NO): Context {
        val controller = Robolectric.buildActivity(Activity::class.java)
        val activity = controller.get()
        val config = Configuration(activity.resources.configuration).apply {
            fontScale = 1f
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or nightMode
        }
        val themed = ContextThemeWrapper(activity.createConfigurationContext(config), R.style.Theme_Stun)
        controller.setup()
        return themed
    }

    private fun bindProfileCard(
        themed: Context,
        delayDisplay: String,
    ): Pair<View, ProfileAdapter.ProfileViewHolder> {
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
        val profile = Profile().apply {
            id = "node-1"
            name = "Test Node"
            sshAddr = "1.2.3.4:22"
            lastConnectedAt = System.currentTimeMillis() - 3 * 86_400_000L
            totalTx = 1_500_000L
            totalRx = 5_400_000L
        }
        adapter.submitList(listOf(profile))
        if (delayDisplay.isNotEmpty()) {
            adapter.updateDelay(profile.id, delayDisplay)
        }
        val parent = FrameLayout(themed)
        val holder = adapter.onCreateViewHolder(parent, 0)
        adapter.onBindViewHolder(holder, 0)

        val width = themed.resources.displayMetrics.widthPixels
        holder.itemView.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        holder.itemView.layout(0, 0, width, holder.itemView.measuredHeight)
        return holder.itemView to holder
    }

    private fun rectInRoot(root: View, child: View): Rect {
        val r = Rect(0, 0, child.width, child.height)
        (root as ViewGroup).offsetDescendantRectToMyCoords(child, r)
        return r
    }

    @Test
    fun `error delay renders as red pill without overlapping last connected or traffic stats`() {
        val themed = themedContext(Configuration.UI_MODE_NIGHT_NO)
        val (root, _) = bindProfileCard(themed, "Connection Refused")

        val tvDelay = root.findViewById<TextView>(R.id.tv_delay)
        val tvLast = root.findViewById<TextView>(R.id.tv_last_connected)
        val tvStats = root.findViewById<TextView>(R.id.tv_stats)

        assertEquals(View.VISIBLE, tvDelay.visibility)
        assertEquals(1, tvDelay.lineCount)
        assertEquals(themed.getColor(CoreR.color.status_disconnected), tvDelay.currentTextColor)
        assertTrue("Error delay should display a tinted pill background", tvDelay.background is GradientDrawable)

        val delayRect = rectInRoot(root, tvDelay)
        val lastRect = rectInRoot(root, tvLast)
        val statsRect = rectInRoot(root, tvStats)
        assertTrue("tv_delay ($delayRect) must end before tv_last_connected ($lastRect)", delayRect.right <= lastRect.left)
        assertTrue("tv_last_connected ($lastRect) must end before tv_stats ($statsRect)", lastRect.right <= statsRect.left)
        assertEquals(1, tvStats.lineCount)
    }

    @Test
    fun `blank delay hides tv_delay and numeric delay uses clean text without pill`() {
        val themed = themedContext(Configuration.UI_MODE_NIGHT_NO)
        val (blankRoot, _) = bindProfileCard(themed, "")
        assertEquals(View.GONE, blankRoot.findViewById<TextView>(R.id.tv_delay).visibility)

        val (okRoot, _) = bindProfileCard(themed, "42 ms")
        val tvOk = okRoot.findViewById<TextView>(R.id.tv_delay)
        assertEquals(View.VISIBLE, tvOk.visibility)
        assertEquals(themed.getColor(CoreR.color.status_connected), tvOk.currentTextColor)
        assertNull("Numeric delay on standard card should stay clean without pill", tvOk.background)
    }

    @Test
    fun `dark mode placeholder does not use light brown color and error uses bright dark red`() {
        val dark = themedContext(Configuration.UI_MODE_NIGHT_YES)
        val (pendingRoot, _) = bindProfileCard(dark, "...")
        val tvPending = pendingRoot.findViewById<TextView>(R.id.tv_delay)
        assertNotEquals(
            "Placeholder in dark mode must not stay hardcoded light onSurfaceVariant",
            dark.getColor(CoreR.color.md_theme_light_onSurfaceVariant),
            tvPending.currentTextColor,
        )
        assertEquals(
            dark.getColor(CoreR.color.md_theme_dark_error).let { _ ->
                LatencyQuality.resolveColor(dark, "...")
            },
            tvPending.currentTextColor,
        )
        assertTrue(Color.red(tvPending.currentTextColor) > 150)

        val (errRoot, _) = bindProfileCard(dark, "Timeout")
        val tvErr = errRoot.findViewById<TextView>(R.id.tv_delay)
        assertEquals(dark.getColor(CoreR.color.status_disconnected), tvErr.currentTextColor)
        assertTrue(tvErr.background is GradientDrawable)
    }
}
