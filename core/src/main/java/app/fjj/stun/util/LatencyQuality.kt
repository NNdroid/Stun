package app.fjj.stun.util

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import app.fjj.stun.core.R
import com.google.android.material.color.MaterialColors

/**
 * Shared latency quality thresholds and node-list badge styling for every client surface.
 *
 * The displayed text is localized, so parse only the complete numeric latency
 * form ("123 ms" or "123 毫秒"). Error messages containing digits must remain
 * UNKNOWN rather than accidentally receiving a latency color.
 */
object LatencyQuality {
    enum class Level { GOOD, FAIR, POOR, UNKNOWN }

    private val formattedLatency = Regex("""^\s*(\d+)\s*(?:ms|毫秒)\s*$""", RegexOption.IGNORE_CASE)

    fun classify(display: String?): Level {
        if (display.isNullOrBlank()) return Level.UNKNOWN
        val match = formattedLatency.matchEntire(display) ?: return Level.UNKNOWN
        val millis = match.groupValues[1].toLongOrNull() ?: return Level.UNKNOWN
        if (millis <= 0L) return Level.UNKNOWN
        return when {
            millis < 200L -> Level.GOOD
            millis < 500L -> Level.FAIR
            else -> Level.POOR
        }
    }

    /** 未开始、加载中或占位文案（不应被着色成测速失败红）。 */
    fun isPendingOrPlaceholder(display: String?): Boolean {
        if (display.isNullOrBlank()) return true
        val trimmed = display.trim()
        return trimmed == "..." || trimmed == "…" || trimmed == "—" || trimmed == "-" || trimmed == "--"
    }

    /** 测速失败展示文案：非占位/空白，且不是合法正数时延。 */
    fun isErrorDisplay(display: String?): Boolean =
        !isPendingOrPlaceholder(display) && classify(display) == Level.UNKNOWN

    /**
     * 解析节点列表时延/报错文字颜色。
     *
     * @param onDarkSurface 自定义卡片背景时的表面亮度约定；标准卡片传 null，跟随系统主题日夜间色。
     */
    fun resolveColor(context: Context, display: String?, onDarkSurface: Boolean? = null): Int {
        val level = classify(display)
        return when {
            level == Level.GOOD -> when (onDarkSurface) {
                true -> 0xFF81C784.toInt()
                false -> 0xFF2E7D32.toInt()
                null -> context.getColor(R.color.status_connected)
            }
            level == Level.FAIR -> when (onDarkSurface) {
                true -> 0xFFFFB74D.toInt()
                false -> 0xFFEF6C00.toInt()
                null -> context.getColor(R.color.status_connecting)
            }
            level == Level.POOR || isErrorDisplay(display) -> when (onDarkSurface) {
                true -> 0xFFE57373.toInt()
                false -> 0xFFC62828.toInt()
                null -> context.getColor(R.color.status_disconnected)
            }
            else -> when (onDarkSurface) {
                true -> Color.WHITE
                false -> 0xFF51443B.toInt()
                null -> MaterialColors.getColor(
                    context,
                    com.google.android.material.R.attr.colorOnSurfaceVariant,
                    defaultMutedColor(context),
                )
            }
        }
    }

    /**
     * 统一绑定节点列表时延控件的文案、颜色与错误胶囊底色。
     *
     * 报错时在标准卡片上渲染浅红半透明圆角徽章，与暗色/浅色主题及自定义背景都保持高对比度。
     */
    fun applyToTextView(
        view: TextView,
        display: String?,
        customChipSurface: Int? = null,
        onDarkCustomSurface: Boolean? = null,
        hideWhenBlank: Boolean = true,
    ) {
        val text = display.orEmpty()
        if (hideWhenBlank) {
            view.visibility = if (text.isBlank()) View.GONE else View.VISIBLE
        }
        view.text = text
        val textColor = resolveColor(view.context, text, onDarkCustomSurface)
        view.setTextColor(textColor)

        val density = view.resources.displayMetrics.density
        val hPad = (6f * density).toInt()
        val vPad = (1f * density).toInt()
        val pillColor = when {
            customChipSurface != null -> {
                if (text.isBlank() || text.trim() == "—") null else customChipSurface
            }
            isErrorDisplay(text) -> ColorUtils.setAlphaComponent(textColor, 32)
            else -> null
        }

        if (pillColor == null) {
            view.background = null
            view.setPadding(0, 0, 0, 0)
        } else {
            view.setPadding(hPad, vPad, hPad, vPad)
            view.background = GradientDrawable().apply {
                cornerRadius = 6f * density
                setColor(pillColor)
            }
        }
    }

    private fun defaultMutedColor(context: Context): Int {
        val night = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        return context.getColor(
            if (night) R.color.md_theme_dark_onSurfaceVariant else R.color.md_theme_light_onSurfaceVariant
        )
    }
}
