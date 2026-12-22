package com.waqas.cardiagnostics.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import android.view.animation.DecelerateInterpolator
import com.waqas.cardiagnostics.model.Measurement
import com.waqas.cardiagnostics.model.Severity
import kotlin.math.cos
import kotlin.math.sin

/**
 * Animated ring gauge for one live measurement. The arc sweeps smoothly to
 * the new value and is colored by diagnostic severity, with tick marks and
 * a glowing tip.
 */
class GaugeView(context: Context) : View(context) {

    private var fraction = 0f
    private var displayedFraction = 0f
    private var valueText = "—"
    private var unitText = ""
    private var arcColor = Design.CYAN
    private var animator: ValueAnimator? = null

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Design.withAlpha(Design.CARD_BORDER, 160)
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Design.withAlpha(Design.MUTED, 150)
    }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
        color = Design.TEXT
    }
    private val unitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = Design.MUTED
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    fun setMeasurement(measurement: Measurement, severity: Severity) {
        val range = RANGES[measurement.pid] ?: (0.0 to 100.0)
        val raw = (measurement.value - range.first) / (range.second - range.first)
        fraction = raw.toFloat().coerceIn(0f, 1f)
        valueText = measurement.formatted().substringBeforeLast(' ')
            .ifBlank { measurement.formatted() }
        unitText = measurement.unit
        arcColor = when (severity) {
            Severity.OK -> Design.GREEN
            Severity.INFO -> Design.CYAN
            Severity.WARNING -> Design.WARN
            Severity.DANGER -> Design.DANGER
        }
        contentDescription = "${measurement.nameArabic}: ${measurement.formatted()}، ${severity.arabic}"
        animator?.cancel()
        animator = ValueAnimator.ofFloat(displayedFraction, fraction).apply {
            duration = 650
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                displayedFraction = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = minOf(width, height).toFloat()
        if (size <= 0f) return
        val strokeWidth = size * 0.085f
        trackPaint.strokeWidth = strokeWidth
        arcPaint.strokeWidth = strokeWidth
        arcPaint.color = arcColor
        tickPaint.strokeWidth = size * 0.012f

        val inset = strokeWidth * 1.15f
        val rect = RectF(inset, inset, size - inset, size - inset)
        val startAngle = 135f
        val sweepTotal = 270f

        // Ticks around the dial.
        val cx = size / 2f
        val cy = size / 2f
        val tickOuter = size / 2f - inset * 0.35f
        val tickInner = tickOuter - size * 0.045f
        for (i in 0..10) {
            val angle = Math.toRadians((startAngle + sweepTotal * i / 10f).toDouble())
            canvas.drawLine(
                cx + tickInner * cos(angle).toFloat(),
                cy + tickInner * sin(angle).toFloat(),
                cx + tickOuter * cos(angle).toFloat(),
                cy + tickOuter * sin(angle).toFloat(),
                tickPaint
            )
        }

        canvas.drawArc(rect, startAngle, sweepTotal, false, trackPaint)
        val sweep = sweepTotal * displayedFraction
        if (sweep > 0.5f) {
            // Soft glow under the arc, then the arc itself.
            arcPaint.color = Design.withAlpha(arcColor, 70)
            arcPaint.strokeWidth = strokeWidth * 1.9f
            canvas.drawArc(rect, startAngle, sweep, false, arcPaint)
            arcPaint.color = arcColor
            arcPaint.strokeWidth = strokeWidth
            canvas.drawArc(rect, startAngle, sweep, false, arcPaint)

            val tipAngle = Math.toRadians((startAngle + sweep).toDouble())
            val radius = (rect.width()) / 2f
            glowPaint.color = Design.withAlpha(arcColor, 90)
            canvas.drawCircle(
                cx + radius * cos(tipAngle).toFloat(),
                cy + radius * sin(tipAngle).toFloat(),
                strokeWidth * 1.15f,
                glowPaint
            )
            glowPaint.color = Design.TEXT
            canvas.drawCircle(
                cx + radius * cos(tipAngle).toFloat(),
                cy + radius * sin(tipAngle).toFloat(),
                strokeWidth * 0.42f,
                glowPaint
            )
        }

        valuePaint.textSize = size * if (valueText.length > 5) 0.17f else 0.21f
        unitPaint.textSize = size * 0.11f
        canvas.drawText(valueText, cx, cy + size * 0.045f, valuePaint)
        if (unitText.isNotBlank()) {
            canvas.drawText(unitText, cx, cy + size * 0.19f, unitPaint)
        }
    }

    companion object {
        /** Display ranges per PID for the ring fraction. */
        private val RANGES: Map<String, Pair<Double, Double>> = mapOf(
            "0C" to (0.0 to 7000.0),
            "0D" to (0.0 to 220.0),
            "05" to (0.0 to 130.0),
            "0F" to (-10.0 to 80.0),
            "11" to (0.0 to 100.0),
            "04" to (0.0 to 100.0),
            "42" to (9.0 to 16.0),
            "06" to (-25.0 to 25.0),
            "07" to (-25.0 to 25.0),
            "08" to (-25.0 to 25.0),
            "09" to (-25.0 to 25.0),
            "0B" to (0.0 to 110.0),
            "10" to (0.0 to 80.0),
            "2F" to (0.0 to 100.0),
            "0A" to (0.0 to 600.0),
            "0E" to (-20.0 to 50.0)
        )
    }
}
