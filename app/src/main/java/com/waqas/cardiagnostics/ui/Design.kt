package com.waqas.cardiagnostics.ui

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.content.res.ColorStateList
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.OvershootInterpolator

/**
 * Luxury dark design system: deep navy, sky cyan and gold accents.
 * All drawables are built in code so the app needs no image assets.
 */
object Design {
    val BG = Color.parseColor("#070D1A")
    val BG_GRADIENT_END = Color.parseColor("#0D1B33")
    val CARD = Color.parseColor("#12233F")
    val CARD_LIGHT = Color.parseColor("#18304F")
    val CARD_BORDER = Color.parseColor("#274B73")
    val TEXT = Color.parseColor("#F1F5F9")
    val MUTED = Color.parseColor("#9FB3C8")
    val CYAN = Color.parseColor("#38BDF8")
    val CYAN_DEEP = Color.parseColor("#0369A1")
    val GOLD = Color.parseColor("#F5C451")
    val GOLD_DEEP = Color.parseColor("#B45309")
    val GREEN = Color.parseColor("#34D399")
    val GREEN_DEEP = Color.parseColor("#047857")
    val WARN = Color.parseColor("#FBBF24")
    val DANGER = Color.parseColor("#F87171")
    val DANGER_DEEP = Color.parseColor("#991B1B")
    val VIOLET = Color.parseColor("#A78BFA")
    val VIOLET_DEEP = Color.parseColor("#6D28D9")

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    /** Vertical page background gradient. */
    fun pageBackground(): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        intArrayOf(Color.parseColor("#0A1730"), BG, Color.parseColor("#05080F"))
    )

    /** Rounded card with a subtle border and diagonal sheen. */
    fun card(context: Context, radiusDp: Int = 20): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(CARD_LIGHT, CARD)
        ).apply {
            cornerRadius = dp(context, radiusDp).toFloat()
            setStroke(dp(context, 1), CARD_BORDER)
        }

    fun headerCard(context: Context): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.parseColor("#123A6B"), Color.parseColor("#0B2447"), Color.parseColor("#3B2A08"))
        ).apply {
            cornerRadius = dp(context, 24).toFloat()
            setStroke(dp(context, 1), Color.parseColor("#8A6D2F"))
        }

    enum class ButtonStyle(val start: Int, val end: Int, val glow: Int) {
        PRIMARY(CYAN_DEEP, Color.parseColor("#0284C7"), CYAN),
        GOLD(GOLD_DEEP, Color.parseColor("#D97706"), Color.parseColor("#F5C451")),
        GREEN(GREEN_DEEP, Color.parseColor("#059669"), Color.parseColor("#34D399")),
        DANGER(DANGER_DEEP, Color.parseColor("#DC2626"), Color.parseColor("#F87171")),
        VIOLET(VIOLET_DEEP, Color.parseColor("#7C3AED"), Color.parseColor("#A78BFA")),
        NEUTRAL(Color.parseColor("#1E3A5F"), Color.parseColor("#16293F"), CYAN)
    }

    /**
     * Button background that glows when pressed: brighter gradient plus a
     * thick luminous stroke, wrapped in a ripple for instant touch feedback.
     * Works from minSdk 24 (RippleDrawable is API 21+).
     */
    fun glowButton(context: Context, style: ButtonStyle, radiusDp: Int = 16): Drawable {
        val radius = dp(context, radiusDp).toFloat()
        fun layer(bright: Boolean): GradientDrawable {
            val colors = if (bright) {
                intArrayOf(lighten(style.end, 0.35f), style.end)
            } else {
                intArrayOf(style.end, style.start)
            }
            return GradientDrawable(GradientDrawable.Orientation.TL_BR, colors).apply {
                cornerRadius = radius
                if (bright) {
                    setStroke(dp(context, 3), style.glow)
                } else {
                    setStroke(dp(context, 1), withAlpha(style.glow, 110))
                }
            }
        }
        val states = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), layer(bright = true))
            addState(intArrayOf(android.R.attr.state_focused), layer(bright = true))
            addState(intArrayOf(), layer(bright = false))
        }
        val mask = GradientDrawable().apply {
            setColor(Color.WHITE)
            cornerRadius = radius
        }
        return RippleDrawable(ColorStateList.valueOf(withAlpha(style.glow, 90)), states, mask)
    }

    /** Pill selector background (connection type / nav tabs) with checked glow. */
    fun pill(context: Context, accent: Int): Drawable {
        val radius = dp(context, 999).toFloat()
        fun layer(checked: Boolean, pressed: Boolean): GradientDrawable =
            GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                when {
                    pressed -> intArrayOf(lighten(accent, 0.2f), accent)
                    checked -> intArrayOf(accent, darken(accent, 0.25f))
                    else -> intArrayOf(CARD_LIGHT, CARD)
                }
            ).apply {
                cornerRadius = radius
                setStroke(
                    dp(context, if (checked || pressed) 2 else 1),
                    if (checked || pressed) lighten(accent, 0.45f) else CARD_BORDER
                )
            }
        val states = StateListDrawable().apply {
            addState(
                intArrayOf(android.R.attr.state_pressed, android.R.attr.state_checked),
                layer(checked = true, pressed = true)
            )
            addState(intArrayOf(android.R.attr.state_pressed), layer(checked = false, pressed = true))
            addState(intArrayOf(android.R.attr.state_checked), layer(checked = true, pressed = false))
            addState(intArrayOf(), layer(checked = false, pressed = false))
        }
        val mask = GradientDrawable().apply {
            setColor(Color.WHITE)
            cornerRadius = radius
        }
        return RippleDrawable(ColorStateList.valueOf(withAlpha(accent, 90)), states, mask)
    }

    /**
     * Press feedback for any interactive view: instant shrink, luminous
     * elevation, light haptic tick, then a springy overshoot back.
     * Returns false from the touch listener so clicks still fire normally.
     */
    fun attachGlowPress(view: View) {
        view.isClickable = true
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.animate().cancel()
                    v.animate()
                        .scaleX(0.94f).scaleY(0.94f)
                        .setDuration(90)
                        .start()
                    v.elevation = dp(v.context, 14).toFloat()
                    v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val bounce = AnimatorSet().apply {
                        playTogether(
                            ObjectAnimator.ofFloat(v, View.SCALE_X, v.scaleX, 1.045f, 1f),
                            ObjectAnimator.ofFloat(v, View.SCALE_Y, v.scaleY, 1.045f, 1f)
                        )
                        duration = 260
                        interpolator = OvershootInterpolator(2.2f)
                    }
                    bounce.start()
                    v.elevation = dp(v.context, 4).toFloat()
                }
            }
            false
        }
    }

    fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))

    fun lighten(color: Int, fraction: Float): Int {
        fun mix(channel: Int): Int =
            (channel + (255 - channel) * fraction).toInt().coerceIn(0, 255)
        return Color.rgb(mix(Color.red(color)), mix(Color.green(color)), mix(Color.blue(color)))
    }

    fun darken(color: Int, fraction: Float): Int {
        fun mix(channel: Int): Int = (channel * (1f - fraction)).toInt().coerceIn(0, 255)
        return Color.rgb(mix(Color.red(color)), mix(Color.green(color)), mix(Color.blue(color)))
    }
}
