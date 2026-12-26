package app.fjj.stun.ui.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import app.fjj.stun.R
import app.fjj.stun.util.ThemeColors
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/**
 * 30-minute RTT trend chart with smooth monotone Bezier curve, gradient area fill,
 * dashed average baseline, axis range ticks, and live value badge.
 */
class LatencyTrendView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val fontScale = resources.configuration.fontScale.coerceIn(0.85f, 1.35f)

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 2.2f * density
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = max(1f, 0.75f * density)
    }

    private val avgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = max(1f, 1f * density)
        pathEffect = DashPathEffect(floatArrayOf(4f * density, 4f * density), 0f)
    }

    private val dotHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val dotCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val dotCenterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }

    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 9.5f * density * fontScale
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
    }

    private val badgeFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val badgeStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = max(1f, 0.85f * density)
    }

    private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 10f * density * fontScale
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }

    private val linePath = Path()
    private val fillPath = Path()
    private val badgeRect = RectF()
    private var values: List<Long> = emptyList()

    private var cachedGradientTop = Float.NaN
    private var cachedGradientBottom = Float.NaN
    private var cachedGradientColor = 0

    fun setSamples(samples: List<Long>) {
        values = samples.filter { it >= 0L }
        invalidate()
    }

    private fun semanticColor(latencyMs: Long): Int {
        val colorRes = when {
            latencyMs < 200L -> R.color.connection_state_online
            latencyMs < 500L -> R.color.connection_state_pending
            else -> R.color.connection_state_offline
        }
        return ContextCompat.getColor(context, colorRes)
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val viewLeft = paddingLeft.toFloat()
        val viewRight = (width - paddingRight).toFloat()
        val viewTop = paddingTop.toFloat()
        val viewBottom = (height - paddingBottom).toFloat()
        if (viewRight - viewLeft <= 0f || viewBottom - viewTop <= 0f) return

        val labelColor = ThemeColors.color(context, "colorOnSurfaceVariant", 0xFF6B7280.toInt())
        val outlineColor = ThemeColors.color(context, "colorOutlineVariant", 0x44808080)
        val surfaceColor = ThemeColors.color(context, "colorSurfaceContainerLow", Color.WHITE)

        gridPaint.color = withAlpha(outlineColor, 110)

        if (values.isEmpty()) {
            val midY = (viewTop + viewBottom) / 2f
            for (i in 0..2) {
                val y = viewTop + (viewBottom - viewTop) * i / 2f
                canvas.drawLine(viewLeft, y, viewRight, y, gridPaint)
            }
            avgPaint.color = withAlpha(labelColor, 120)
            canvas.drawLine(viewLeft, midY, viewRight, midY, avgPaint)
            return
        }

        val minRaw = values.minOrNull() ?: return
        val maxRaw = values.maxOrNull() ?: return
        val avgRaw = values.average().roundToLong()
        val latest = values.last()
        val accent = semanticColor(latest)

        val rawSpan = max(12L, maxRaw - minRaw)
        val pad = max(4L, (rawSpan * 0.18f).roundToLong())
        val axisMin = max(0L, minRaw - pad)
        val axisMax = max(axisMin + 8L, maxRaw + pad)
        val axisRange = max(1L, axisMax - axisMin).toFloat()

        val maxLabel = "$axisMax ms"
        val minLabel = "$axisMin ms"
        val labelReserve = max(
            labelPaint.measureText(maxLabel),
            labelPaint.measureText(minLabel)
        ) + 8f * density

        val topReserve = 18f * density * fontScale
        val bottomReserve = 6f * density
        val plotLeft = viewLeft + labelReserve
        val plotRight = (viewRight - 4f * density).coerceAtLeast(plotLeft + 1f)
        val plotTop = viewTop + topReserve
        val plotBottom = (viewBottom - bottomReserve).coerceAtLeast(plotTop + 1f)
        val plotWidth = plotRight - plotLeft
        val plotHeight = plotBottom - plotTop

        for (i in 0..2) {
            val y = plotTop + plotHeight * i / 2f
            canvas.drawLine(plotLeft, y, plotRight, y, gridPaint)
        }

        val fm = labelPaint.fontMetrics
        labelPaint.color = withAlpha(labelColor, 200)
        labelPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText(maxLabel, plotLeft - 6f * density, plotTop - fm.ascent * 0.7f, labelPaint)
        canvas.drawText(minLabel, plotLeft - 6f * density, plotBottom, labelPaint)

        fun mapY(v: Long): Float {
            val norm = ((v - axisMin).toFloat() / axisRange).coerceIn(0f, 1f)
            return plotBottom - norm * plotHeight
        }

        val avgY = mapY(avgRaw)
        avgPaint.color = withAlpha(accent, 115)
        canvas.drawLine(plotLeft, avgY, plotRight, avgY, avgPaint)

        val points = if (values.size == 1) {
            val y = mapY(values.first())
            listOf(PointF(plotLeft + plotWidth / 2f, y))
        } else {
            values.mapIndexed { idx, value ->
                val x = plotLeft + plotWidth * idx / (values.size - 1).toFloat()
                PointF(x, mapY(value))
            }
        }

        linePaint.color = accent
        dotHaloPaint.color = withAlpha(accent, 58)
        dotCorePaint.color = accent
        dotCenterPaint.color = surfaceColor

        if (points.size == 1) {
            val pt = points.first()
            canvas.drawLine(plotLeft, pt.y, plotRight, pt.y, linePaint)
            canvas.drawCircle(pt.x, pt.y, 6.5f * density, dotHaloPaint)
            canvas.drawCircle(pt.x, pt.y, 3.2f * density, dotCorePaint)
            canvas.drawCircle(pt.x, pt.y, 1.4f * density, dotCenterPaint)
        } else {
            buildSmoothPath(points, plotTop, plotBottom, linePath, fillPath)
            if (cachedGradientTop != plotTop || cachedGradientBottom != plotBottom || cachedGradientColor != accent) {
                fillPaint.shader = LinearGradient(
                    0f,
                    plotTop,
                    0f,
                    plotBottom,
                    withAlpha(accent, 74),
                    withAlpha(accent, 4),
                    Shader.TileMode.CLAMP,
                )
                cachedGradientTop = plotTop
                cachedGradientBottom = plotBottom
                cachedGradientColor = accent
            }
            canvas.drawPath(fillPath, fillPaint)
            canvas.drawPath(linePath, linePaint)

            val lastPt = points.last()
            canvas.drawCircle(lastPt.x, lastPt.y, 6.5f * density, dotHaloPaint)
            canvas.drawCircle(lastPt.x, lastPt.y, 3.2f * density, dotCorePaint)
            canvas.drawCircle(lastPt.x, lastPt.y, 1.4f * density, dotCenterPaint)
        }

        // Top-right badge pill showing average + latest RTT clearly without clipping.
        val badgeLabel = if (values.size == 1) "$latest ms" else "avg $avgRaw · $latest ms"
        val textW = badgeTextPaint.measureText(badgeLabel)
        val badgePadH = 6f * density
        val badgeHeight = 14f * density * fontScale
        val badgeWidth = textW + badgePadH * 2f
        val bRight = plotRight
        val bLeft = (bRight - badgeWidth).coerceAtLeast(plotLeft)
        val bTop = viewTop + 1f * density
        badgeRect.set(bLeft, bTop, bRight, bTop + badgeHeight)
        badgeFillPaint.color = withAlpha(accent, 28)
        badgeStrokePaint.color = withAlpha(accent, 88)
        val radius = badgeHeight / 2f
        canvas.drawRoundRect(badgeRect, radius, radius, badgeFillPaint)
        canvas.drawRoundRect(badgeRect, radius, radius, badgeStrokePaint)
        badgeTextPaint.color = accent
        badgeTextPaint.textAlign = Paint.Align.CENTER
        val badgeFm = badgeTextPaint.fontMetrics
        val textBaseline = badgeRect.centerY() - (badgeFm.ascent + badgeFm.descent) / 2f
        canvas.drawText(badgeLabel, badgeRect.centerX(), textBaseline, badgeTextPaint)
    }

    /**
     * Build a monotone-clamped cubic Bezier path so curves are smooth without
     * synthetic overshoots above/below neighboring sample points.
     */
    private fun buildSmoothPath(
        points: List<PointF>,
        plotTop: Float,
        plotBottom: Float,
        outLine: Path,
        outFill: Path,
    ) {
        outLine.reset()
        outFill.reset()
        val n = points.size
        val dx = FloatArray(n - 1)
        val slope = FloatArray(n - 1)
        for (i in 0 until n - 1) {
            dx[i] = max(0.001f, points[i + 1].x - points[i].x)
            slope[i] = (points[i + 1].y - points[i].y) / dx[i]
        }
        val tangents = FloatArray(n)
        tangents[0] = slope[0]
        tangents[n - 1] = slope[n - 2]
        for (i in 1 until n - 1) {
            tangents[i] = if (slope[i - 1] * slope[i] <= 0f) {
                0f
            } else {
                (slope[i - 1] + slope[i]) / 2f
            }
        }
        for (i in 0 until n - 1) {
            if (slope[i] == 0f) {
                tangents[i] = 0f
                tangents[i + 1] = 0f
            } else {
                val a = tangents[i] / slope[i]
                val b = tangents[i + 1] / slope[i]
                val sumSq = a * a + b * b
                if (sumSq > 9f) {
                    val scale = 3f / kotlin.math.sqrt(sumSq)
                    tangents[i] = scale * a * slope[i]
                    tangents[i + 1] = scale * b * slope[i]
                }
            }
        }

        outLine.moveTo(points[0].x, points[0].y)
        for (i in 0 until n - 1) {
            val p0 = points[i]
            val p1 = points[i + 1]
            val third = dx[i] / 3f
            val c1x = p0.x + third
            val c1y = (p0.y + tangents[i] * third).coerceIn(plotTop, plotBottom)
            val c2x = p1.x - third
            val c2y = (p1.y - tangents[i + 1] * third).coerceIn(plotTop, plotBottom)
            outLine.cubicTo(c1x, c1y, c2x, c2y, p1.x, p1.y)
        }

        outFill.set(outLine)
        outFill.lineTo(points.last().x, plotBottom)
        outFill.lineTo(points.first().x, plotBottom)
        outFill.close()
    }
}
