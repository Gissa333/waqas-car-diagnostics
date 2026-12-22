package com.waqas.cardiagnostics.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Emotional states Farah can show while helping the customer. */
enum class FarahMood { HAPPY, LAUGHING, WORRIED, ENCOURAGING, THINKING }

/**
 * Farah, the friendly assistant character, drawn entirely with Canvas.
 * She blinks, winks, smiles, laughs with a gentle bounce, looks worried
 * when a dangerous fault appears, and thinks while a scan runs.
 * Tapping her makes her laugh (handled by the host via click listener).
 */
class FarahView(context: Context) : View(context) {

    var mood: FarahMood = FarahMood.HAPPY
        set(value) {
            field = value
            contentDescription = when (value) {
                FarahMood.HAPPY -> "فرح تبتسم مرحبة بك"
                FarahMood.LAUGHING -> "فرح تضحك فرحًا"
                FarahMood.WORRIED -> "فرح قلقة من عطل خطر"
                FarahMood.ENCOURAGING -> "فرح تشجعك أثناء الفحص"
                FarahMood.THINKING -> "فرح تفكر في نتيجة الفحص"
            }
            invalidate()
        }

    /** Continuous phase 0..1 driving blink, bounce and sparkle animations. */
    private var phase = 0f
    private var animator: ValueAnimator? = null

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    init {
        contentDescription = "فرح تبتسم مرحبة بك"
        isClickable = true
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        animator?.cancel()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 4200
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                phase = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }

    /** 0 = eyes open, 1 = fully blinked. Blinks twice per cycle. */
    private fun blinkAmount(): Float {
        val t = phase
        fun pulse(center: Float): Float {
            val d = abs(t - center)
            return if (d < 0.018f) 1f - d / 0.018f else 0f
        }
        return maxOf(pulse(0.22f), pulse(0.72f))
    }

    /** A playful wink near the end of each cycle while happy/laughing. */
    private fun winkAmount(): Float {
        if (mood != FarahMood.HAPPY && mood != FarahMood.LAUGHING) return 0f
        val d = abs(phase - 0.9f)
        return if (d < 0.03f) 1f - d / 0.03f else 0f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = minOf(width, height).toFloat()
        if (size <= 0f) return
        val u = size / 100f // design unit

        val bounce = when (mood) {
            FarahMood.LAUGHING -> abs(sin(phase * PI * 6)).toFloat() * 3.2f * u
            FarahMood.HAPPY, FarahMood.ENCOURAGING ->
                sin(phase * PI * 2).toFloat() * 1.1f * u
            else -> sin(phase * PI * 2).toFloat() * 0.5f * u
        }
        val cx = width / 2f
        val cy = height / 2f - bounce

        drawHalo(canvas, cx, cy, u)
        drawHairBack(canvas, cx, cy, u)
        drawFace(canvas, cx, cy, u)
        drawHairFront(canvas, cx, cy, u)
        drawBrows(canvas, cx, cy, u)
        drawEyes(canvas, cx, cy, u)
        drawNose(canvas, cx, cy, u)
        drawCheeks(canvas, cx, cy, u)
        drawMouth(canvas, cx, cy, u)
        drawAccessory(canvas, cx, cy, u)
        if (mood == FarahMood.LAUGHING || mood == FarahMood.HAPPY) {
            drawSparkles(canvas, cx, cy, u)
        }
    }

    private fun drawHalo(canvas: Canvas, cx: Float, cy: Float, u: Float) {
        val glow = 0.75f + 0.25f * sin(phase * PI * 2).toFloat()
        fill.color = Design.withAlpha(Design.GOLD, (46 * glow).toInt())
        canvas.drawCircle(cx, cy, 47f * u, fill)
        fill.color = Design.withAlpha(Design.CYAN, (30 * glow).toInt())
        canvas.drawCircle(cx, cy, 40f * u, fill)
        stroke.color = Design.withAlpha(Design.GOLD, 150)
        stroke.strokeWidth = 1.6f * u
        canvas.drawCircle(cx, cy, 46f * u, stroke)
    }

    private fun drawHairBack(canvas: Canvas, cx: Float, cy: Float, u: Float) {
        fill.color = Color.parseColor("#4A2C17")
        // Long hair mass behind the face, falling to the shoulders.
        val path = Path().apply {
            moveTo(cx - 30f * u, cy + 34f * u)
            cubicTo(
                cx - 38f * u, cy - 6f * u,
                cx - 30f * u, cy - 36f * u,
                cx, cy - 38f * u
            )
            cubicTo(
                cx + 30f * u, cy - 36f * u,
                cx + 38f * u, cy - 6f * u,
                cx + 30f * u, cy + 34f * u
            )
            quadTo(cx + 18f * u, cy + 27f * u, cx + 14f * u, cy + 34f * u)
            quadTo(cx, cy + 26f * u, cx - 14f * u, cy + 34f * u)
            quadTo(cx - 18f * u, cy + 27f * u, cx - 30f * u, cy + 34f * u)
            close()
        }
        canvas.drawPath(path, fill)
    }

    private fun drawFace(canvas: Canvas, cx: Float, cy: Float, u: Float) {
        fill.color = Color.parseColor("#F6C79B")
        canvas.drawOval(
            RectF(cx - 25f * u, cy - 30f * u, cx + 25f * u, cy + 30f * u), fill
        )
        // Ears
        canvas.drawCircle(cx - 25f * u, cy + 2f * u, 4.5f * u, fill)
        canvas.drawCircle(cx + 25f * u, cy + 2f * u, 4.5f * u, fill)
    }

    private fun drawHairFront(canvas: Canvas, cx: Float, cy: Float, u: Float) {
        fill.color = Color.parseColor("#5B3A1E")
        // Fringe sweeping across the forehead.
        val path = Path().apply {
            moveTo(cx - 26f * u, cy - 12f * u)
            cubicTo(
                cx - 27f * u, cy - 34f * u,
                cx - 10f * u, cy - 40f * u,
                cx + 2f * u, cy - 38f * u
            )
            cubicTo(
                cx + 20f * u, cy - 36f * u,
                cx + 27f * u, cy - 26f * u,
                cx + 26f * u, cy - 12f * u
            )
            cubicTo(
                cx + 16f * u, cy - 24f * u,
                cx + 4f * u, cy - 20f * u,
                cx - 6f * u, cy - 24f * u
            )
            cubicTo(
                cx - 16f * u, cy - 27f * u,
                cx - 22f * u, cy - 20f * u,
                cx - 26f * u, cy - 12f * u
            )
            close()
        }
        canvas.drawPath(path, fill)
        // Golden hair clip.
        fill.color = Design.GOLD
        canvas.drawCircle(cx + 19f * u, cy - 22f * u, 3.4f * u, fill)
        fill.color = Design.CYAN
        canvas.drawCircle(cx + 19f * u, cy - 22f * u, 1.6f * u, fill)
    }

    private fun drawBrows(canvas: Canvas, cx: Float, cy: Float, u: Float) {
        stroke.color = Color.parseColor("#4A2C17")
        stroke.strokeWidth = 2.4f * u
        val lift = when (mood) {
            FarahMood.LAUGHING, FarahMood.HAPPY -> -1.5f * u
            FarahMood.THINKING -> -2.5f * u
            else -> 0f
        }
        val y = cy - 13f * u + lift
        if (mood == FarahMood.WORRIED) {
            // Inner ends raised and tilted: classic worried brows.
            canvas.drawLine(cx - 17f * u, y + 2f * u, cx - 6f * u, y - 2.5f * u, stroke)
            canvas.drawLine(cx + 17f * u, y + 2f * u, cx + 6f * u, y - 2.5f * u, stroke)
        } else {
            canvas.drawArc(
                RectF(cx - 18f * u, y - 3f * u, cx - 5f * u, y + 5f * u),
                200f, 130f, false, stroke
            )
            canvas.drawArc(
                RectF(cx + 5f * u, y - 3f * u, cx + 18f * u, y + 5f * u),
                210f, 130f, false, stroke
            )
        }
    }

    private fun drawEyes(canvas: Canvas, cx: Float, cy: Float, u: Float) {
        val blink = blinkAmount()
        val wink = winkAmount()
        val eyeY = cy - 4f * u
        drawEye(canvas, cx - 11.5f * u, eyeY, u, blink)
        drawEye(canvas, cx + 11.5f * u, eyeY, u, maxOf(blink, wink))
    }

    private fun drawEye(canvas: Canvas, x: Float, y: Float, u: Float, closed: Float) {
        if (closed > 0.55f) {
            // Closed happy arc (blink / wink / laughing eyes).
            stroke.color = Color.parseColor("#33241A")
            stroke.strokeWidth = 2.6f * u
            canvas.drawArc(
                RectF(x - 5.5f * u, y - 4f * u, x + 5.5f * u, y + 5f * u),
                15f, 150f, false, stroke
            )
            return
        }
        val openScale = 1f - closed
        // White
        fill.color = Color.WHITE
        canvas.drawOval(
            RectF(x - 5.5f * u, y - 6f * u * openScale, x + 5.5f * u, y + 6f * u * openScale),
            fill
        )
        // Iris + pupil, glancing toward the customer.
        val glance = when (mood) {
            FarahMood.THINKING -> -1.6f * u
            FarahMood.WORRIED -> 0f
            else -> 0.8f * u
        }
        fill.color = Color.parseColor("#5B3A1E")
        canvas.drawCircle(x + glance, y, 3.4f * u * openScale.coerceAtLeast(0.35f), fill)
        fill.color = Color.parseColor("#1A120B")
        canvas.drawCircle(x + glance, y, 1.8f * u * openScale.coerceAtLeast(0.35f), fill)
        fill.color = Color.WHITE
        canvas.drawCircle(x + glance + 1.2f * u, y - 1.4f * u, 1.1f * u, fill)
        // Upper lash line.
        stroke.color = Color.parseColor("#33241A")
        stroke.strokeWidth = 2.2f * u
        canvas.drawArc(
            RectF(x - 5.5f * u, y - 6f * u * openScale, x + 5.5f * u, y + 6f * u * openScale),
            190f, 160f, false, stroke
        )
    }

    private fun drawNose(canvas: Canvas, cx: Float, cy: Float, u: Float) {
        stroke.color = Color.parseColor("#D99A68")
        stroke.strokeWidth = 2f * u
        canvas.drawArc(
            RectF(cx - 2.5f * u, cy + 3f * u, cx + 3.5f * u, cy + 10f * u),
            300f, 140f, false, stroke
        )
    }

    private fun drawCheeks(canvas: Canvas, cx: Float, cy: Float, u: Float) {
        val alpha = when (mood) {
            FarahMood.LAUGHING -> 150
            FarahMood.HAPPY, FarahMood.ENCOURAGING -> 110
            else -> 60
        }
        fill.color = Design.withAlpha(Color.parseColor("#F28BA8"), alpha)
        canvas.drawOval(RectF(cx - 21f * u, cy + 6f * u, cx - 10f * u, cy + 13f * u), fill)
        canvas.drawOval(RectF(cx + 10f * u, cy + 6f * u, cx + 21f * u, cy + 13f * u), fill)
    }

    private fun drawMouth(canvas: Canvas, cx: Float, cy: Float, u: Float) {
        val mouthY = cy + 15f * u
        when (mood) {
            FarahMood.LAUGHING -> {
                // Wide open laughing mouth with teeth and tongue.
                val wobble = 1f + 0.08f * sin(phase * PI * 6).toFloat()
                val rect = RectF(
                    cx - 11f * u * wobble, mouthY - 3f * u,
                    cx + 11f * u * wobble, mouthY + 13f * u * wobble
                )
                fill.color = Color.parseColor("#7C2D3E")
                val path = Path().apply {
                    moveTo(rect.left, rect.top)
                    quadTo(cx, rect.bottom + 4f * u, rect.right, rect.top)
                    quadTo(cx, rect.top + 5f * u, rect.left, rect.top)
                    close()
                }
                canvas.drawPath(path, fill)
                // Teeth
                fill.color = Color.WHITE
                canvas.drawRect(
                    RectF(cx - 8f * u, mouthY - 2.4f * u, cx + 8f * u, mouthY + 1.6f * u),
                    fill
                )
                // Tongue
                fill.color = Color.parseColor("#E56B8C")
                canvas.drawOval(
                    RectF(cx - 6f * u, mouthY + 6f * u, cx + 6f * u, mouthY + 12f * u),
                    fill
                )
            }
            FarahMood.WORRIED -> {
                stroke.color = Color.parseColor("#9C4A2F")
                stroke.strokeWidth = 2.6f * u
                // Small wavy worried mouth.
                val path = Path().apply {
                    moveTo(cx - 7f * u, mouthY + 4f * u)
                    quadTo(cx - 3.5f * u, mouthY, cx, mouthY + 4f * u)
                    quadTo(cx + 3.5f * u, mouthY + 8f * u, cx + 7f * u, mouthY + 4f * u)
                }
                canvas.drawPath(path, stroke)
            }
            FarahMood.THINKING -> {
                stroke.color = Color.parseColor("#9C4A2F")
                stroke.strokeWidth = 2.6f * u
                canvas.drawArc(
                    RectF(cx - 6f * u, mouthY - 2f * u, cx + 8f * u, mouthY + 7f * u),
                    20f, 110f, false, stroke
                )
            }
            else -> {
                // Warm smile; wider when encouraging.
                val halfWidth = if (mood == FarahMood.ENCOURAGING) 12f else 10f
                stroke.color = Color.parseColor("#9C4A2F")
                stroke.strokeWidth = 3f * u
                canvas.drawArc(
                    RectF(
                        cx - halfWidth * u, mouthY - 6f * u,
                        cx + halfWidth * u, mouthY + 9f * u
                    ),
                    15f, 150f, false, stroke
                )
                // Smile dimples.
                fill.color = Color.parseColor("#D99A68")
                canvas.drawCircle(cx - (halfWidth + 1.5f) * u, mouthY + 1f * u, 1.1f * u, fill)
                canvas.drawCircle(cx + (halfWidth + 1.5f) * u, mouthY + 1f * u, 1.1f * u, fill)
            }
        }
    }

    private fun drawAccessory(canvas: Canvas, cx: Float, cy: Float, u: Float) {
        // Golden earrings.
        fill.color = Design.GOLD
        canvas.drawCircle(cx - 25f * u, cy + 8f * u, 2.2f * u, fill)
        canvas.drawCircle(cx + 25f * u, cy + 8f * u, 2.2f * u, fill)
        // Collar hint at the bottom.
        fill.color = Design.CYAN_DEEP
        val path = Path().apply {
            moveTo(cx - 16f * u, cy + 42f * u)
            quadTo(cx, cy + 30f * u, cx + 16f * u, cy + 42f * u)
            lineTo(cx + 16f * u, cy + 48f * u)
            lineTo(cx - 16f * u, cy + 48f * u)
            close()
        }
        canvas.drawPath(path, fill)
        fill.color = Design.GOLD
        canvas.drawCircle(cx, cy + 37f * u, 2.4f * u, fill)
    }

    private fun drawSparkles(canvas: Canvas, cx: Float, cy: Float, u: Float) {
        val spots = listOf(
            Triple(-40f, -26f, 0f),
            Triple(40f, -20f, 0.33f),
            Triple(36f, 22f, 0.66f),
            Triple(-38f, 18f, 0.5f)
        )
        for ((dx, dy, offset) in spots) {
            val twinkle = 0.5f + 0.5f * sin((phase + offset) * PI * 4).toFloat()
            val r = (2.2f + 2.4f * twinkle) * u
            val x = cx + dx * u
            val y = cy + dy * u
            fill.color = Design.withAlpha(Design.GOLD, (120 + 120 * twinkle).toInt())
            val path = Path().apply {
                moveTo(x, y - r)
                quadTo(x, y, x + r, y)
                quadTo(x, y, x, y + r)
                quadTo(x, y, x - r, y)
                quadTo(x, y, x, y - r)
                close()
            }
            canvas.drawPath(path, fill)
        }
    }
}
