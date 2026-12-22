package com.waqas.cardiagnostics.ui

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import kotlin.math.cos
import kotlin.math.sin

/** Icons drawn entirely in code; no emoji and no image assets. */
enum class AppIcon {
    CAR, BLUETOOTH, WIFI, PLAY, CONNECT, DISCONNECT, SCAN, PULSE,
    CLEAR, SHARE, COPY, HISTORY, INFO, CHAT, GAUGE, FAULT, REPORT, HOME, SPARKLE
}

/**
 * A crisp line icon rendered with Canvas paths on a 48x48 design grid.
 * Used as compound drawable on buttons and in the bottom navigation.
 */
class IconDrawable(
    private val icon: AppIcon,
    private var color: Int,
    private val sizePx: Int
) : Drawable() {

    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    override fun getIntrinsicWidth(): Int = sizePx
    override fun getIntrinsicHeight(): Int = sizePx

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        val scale = minOf(b.width(), b.height()) / 48f
        canvas.save()
        canvas.translate(
            b.left + (b.width() - 48f * scale) / 2f,
            b.top + (b.height() - 48f * scale) / 2f
        )
        canvas.scale(scale, scale)
        stroke.color = color
        stroke.strokeWidth = 3.4f
        fill.color = color
        drawIcon(canvas)
        canvas.restore()
    }

    private fun line(canvas: Canvas, vararg points: Float) {
        val path = Path()
        path.moveTo(points[0], points[1])
        var i = 2
        while (i + 1 < points.size) {
            path.lineTo(points[i], points[i + 1])
            i += 2
        }
        canvas.drawPath(path, stroke)
    }

    private fun arc(canvas: Canvas, rect: RectF, start: Float, sweep: Float) {
        canvas.drawArc(rect, start, sweep, false, stroke)
    }

    private fun dot(canvas: Canvas, x: Float, y: Float, r: Float = 2.6f) {
        canvas.drawCircle(x, y, r, fill)
    }

    private fun drawIcon(canvas: Canvas) {
        when (icon) {
            AppIcon.CAR -> {
                // Body, cabin, wheels and a diagnostic pulse across the side.
                line(canvas, 6f, 32f, 10f, 20f, 16f, 14f, 32f, 14f, 38f, 20f, 42f, 32f)
                line(canvas, 6f, 32f, 42f, 32f)
                line(canvas, 16f, 14f, 17f, 24f, 31f, 24f, 32f, 14f)
                canvas.drawCircle(14f, 36f, 4.5f, stroke)
                canvas.drawCircle(34f, 36f, 4.5f, stroke)
                dot(canvas, 14f, 36f, 1.8f)
                dot(canvas, 34f, 36f, 1.8f)
            }
            AppIcon.BLUETOOTH -> {
                line(canvas, 24f, 6f, 24f, 42f)
                line(canvas, 14f, 15f, 34f, 32f, 24f, 42f)
                line(canvas, 14f, 33f, 34f, 16f, 24f, 6f)
            }
            AppIcon.WIFI -> {
                arc(canvas, RectF(6f, 8f, 42f, 44f), 215f, 110f)
                arc(canvas, RectF(13f, 15f, 35f, 37f), 215f, 110f)
                arc(canvas, RectF(19f, 21f, 29f, 31f), 215f, 110f)
                dot(canvas, 24f, 37f, 3f)
            }
            AppIcon.PLAY -> {
                val path = Path().apply {
                    moveTo(17f, 11f)
                    lineTo(38f, 24f)
                    lineTo(17f, 37f)
                    close()
                }
                canvas.drawPath(path, fill)
            }
            AppIcon.CONNECT -> {
                // Plug with radiating spark.
                line(canvas, 18f, 8f, 18f, 18f)
                line(canvas, 30f, 8f, 30f, 18f)
                arc(canvas, RectF(13f, 16f, 35f, 36f), 0f, 180f)
                line(canvas, 13f, 26f, 35f, 26f)
                line(canvas, 24f, 36f, 24f, 43f)
            }
            AppIcon.DISCONNECT -> {
                line(canvas, 14f, 14f, 34f, 34f)
                line(canvas, 34f, 14f, 14f, 34f)
                canvas.drawCircle(24f, 24f, 18f, stroke)
            }
            AppIcon.SCAN -> {
                // Magnifier over a pulse.
                canvas.drawCircle(21f, 21f, 13f, stroke)
                line(canvas, 31f, 31f, 42f, 42f)
                line(canvas, 13f, 21f, 18f, 21f, 21f, 15f, 24f, 27f, 27f, 21f, 30f, 21f)
            }
            AppIcon.PULSE -> {
                line(canvas, 5f, 24f, 15f, 24f, 20f, 12f, 27f, 36f, 32f, 24f, 43f, 24f)
            }
            AppIcon.CLEAR -> {
                // Eraser sweeping a fault triangle away.
                line(canvas, 24f, 7f, 41f, 36f, 7f, 36f, 24f, 7f)
                line(canvas, 24f, 19f, 24f, 28f)
                dot(canvas, 24f, 32f, 2.2f)
                line(canvas, 10f, 43f, 38f, 43f)
            }
            AppIcon.SHARE -> {
                dot(canvas, 14f, 24f, 4f)
                dot(canvas, 35f, 11f, 4f)
                dot(canvas, 35f, 37f, 4f)
                line(canvas, 17f, 21f, 32f, 14f)
                line(canvas, 17f, 27f, 32f, 34f)
            }
            AppIcon.COPY -> {
                canvas.drawRoundRect(RectF(15f, 15f, 40f, 42f), 4f, 4f, stroke)
                line(canvas, 33f, 15f, 33f, 10f, 12f, 10f, 12f, 33f, 15f, 33f)
            }
            AppIcon.HISTORY -> {
                arc(canvas, RectF(8f, 8f, 40f, 40f), 60f, 300f)
                line(canvas, 8f, 14f, 8f, 24f, 17f, 21f)
                line(canvas, 24f, 15f, 24f, 24f, 31f, 28f)
            }
            AppIcon.INFO -> {
                canvas.drawCircle(24f, 24f, 18f, stroke)
                line(canvas, 24f, 21f, 24f, 34f)
                dot(canvas, 24f, 14f, 2.6f)
            }
            AppIcon.CHAT -> {
                val path = Path().apply {
                    moveTo(9f, 10f)
                    lineTo(39f, 10f)
                    quadTo(43f, 10f, 43f, 15f)
                    lineTo(43f, 29f)
                    quadTo(43f, 34f, 39f, 34f)
                    lineTo(24f, 34f)
                    lineTo(14f, 42f)
                    lineTo(14f, 34f)
                    lineTo(9f, 34f)
                    quadTo(5f, 34f, 5f, 29f)
                    lineTo(5f, 15f)
                    quadTo(5f, 10f, 9f, 10f)
                    close()
                }
                canvas.drawPath(path, stroke)
                dot(canvas, 16f, 22f, 2.4f)
                dot(canvas, 24f, 22f, 2.4f)
                dot(canvas, 32f, 22f, 2.4f)
            }
            AppIcon.GAUGE -> {
                arc(canvas, RectF(7f, 10f, 41f, 44f), 180f, 180f)
                val angle = Math.toRadians(215.0)
                line(
                    canvas, 24f, 27f,
                    24f + 12f * cos(angle).toFloat(),
                    27f + 12f * sin(angle).toFloat()
                )
                dot(canvas, 24f, 27f, 3f)
                line(canvas, 10f, 38f, 38f, 38f)
            }
            AppIcon.FAULT -> {
                line(canvas, 24f, 6f, 43f, 39f, 5f, 39f, 24f, 6f)
                line(canvas, 24f, 18f, 24f, 29f)
                dot(canvas, 24f, 34f, 2.4f)
            }
            AppIcon.REPORT -> {
                canvas.drawRoundRect(RectF(12f, 6f, 36f, 42f), 4f, 4f, stroke)
                line(canvas, 18f, 16f, 30f, 16f)
                line(canvas, 18f, 23f, 30f, 23f)
                line(canvas, 18f, 30f, 26f, 30f)
            }
            AppIcon.HOME -> {
                line(canvas, 7f, 23f, 24f, 8f, 41f, 23f)
                line(canvas, 12f, 20f, 12f, 40f, 36f, 40f, 36f, 20f)
                line(canvas, 20f, 40f, 20f, 29f, 28f, 29f, 28f, 40f)
            }
            AppIcon.SPARKLE -> {
                val path = Path().apply {
                    moveTo(24f, 5f)
                    quadTo(27f, 18f, 43f, 24f)
                    quadTo(27f, 30f, 24f, 43f)
                    quadTo(21f, 30f, 5f, 24f)
                    quadTo(21f, 18f, 24f, 5f)
                    close()
                }
                canvas.drawPath(path, fill)
            }
        }
    }

    override fun setAlpha(alpha: Int) {
        stroke.alpha = alpha
        fill.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        stroke.colorFilter = colorFilter
        fill.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
