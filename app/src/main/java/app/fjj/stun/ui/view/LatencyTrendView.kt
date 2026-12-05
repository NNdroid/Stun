package app.fjj.stun.ui.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import app.fjj.stun.R
import kotlin.math.max

/**
 * Lightweight 30-minute RTT sparkline. Values are application-level SSH + tunneled HTTP probes.
 * The view intentionally draws no labels; exact distribution values are shown beside it.
 */
class LatencyTrendView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 2f * resources.displayMetrics.density
        color = ContextCompat.getColor(context, R.color.connection_state_online)
    }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = resources.displayMetrics.density
        color = 0x33808080
    }
    private var values: List<Long> = emptyList()

    fun setSamples(samples: List<Long>) {
        values = samples.toList()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val left = paddingLeft.toFloat()
        val right = (width - paddingRight).toFloat()
        val top = paddingTop.toFloat()
        val bottom = (height - paddingBottom).toFloat()
        val chartWidth = right - left
        val chartHeight = bottom - top
        if (chartWidth <= 0f || chartHeight <= 0f) return

        // Three subtle guides keep the trend readable without competing with the metrics.
        for (i in 0..2) {
            val y = top + chartHeight * i / 2f
            canvas.drawLine(left, y, right, y, gridPaint)
        }

        if (values.size < 2) return
        val minValue = values.minOrNull() ?: return
        val maxValue = values.maxOrNull() ?: return
        val range = max(1L, maxValue - minValue).toFloat()
        val path = Path()
        values.forEachIndexed { index, value ->
            val x = left + chartWidth * index / (values.size - 1).toFloat()
            val normalized = (value - minValue).toFloat() / range
            val y = bottom - normalized * chartHeight
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        canvas.drawPath(path, linePaint)
    }
}
