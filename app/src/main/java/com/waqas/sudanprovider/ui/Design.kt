package com.waqas.sudanprovider.ui

import android.animation.ObjectAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.OvershootInterpolator

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.

/**
 * هوية «خدماتنا» السودانية الدافئة: خلفية كريمية نظيفة، أخضر النيل
 * لونًا أساسيًا، ذهبي للمسات، وأحمر للشارات والعروض.
 * كل الخلفيات تُبنى برمجيًا فلا يحتاج التطبيق صورًا خارجية.
 */
object Design {
    val BG = Color.parseColor("#FAF5EA")
    val CARD = Color.parseColor("#FFFFFF")
    val SAND = Color.parseColor("#F3E9D2")
    val LINE = Color.parseColor("#E7DCC4")
    val INK = Color.parseColor("#1E2A22")
    val MUTED = Color.parseColor("#6B7A6E")
    val GREEN = Color.parseColor("#0E6B45")
    val GREEN_DEEP = Color.parseColor("#0B3D2A")
    val GREEN_SOFT = Color.parseColor("#E3F0E7")
    val GOLD = Color.parseColor("#E8B84B")
    val GOLD_DEEP = Color.parseColor("#B97F16")
    val GOLD_SOFT = Color.parseColor("#FBF0D3")
    val RED = Color.parseColor("#C0392B")
    val RED_SOFT = Color.parseColor("#F9E4E0")
    val SKY_SOFT = Color.parseColor("#E1EEF7")
    val SKY = Color.parseColor("#2471A3")
    val VIOLET_SOFT = Color.parseColor("#EDE7F6")
    val VIOLET = Color.parseColor("#6C4AB0")

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    /** ترويسة خضراء متدرجة بلمسة ذهبية. */
    fun headerBackground(context: Context): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.parseColor("#0E5238"), GREEN_DEEP, Color.parseColor("#072A1D"))
        ).apply {
            cornerRadii = floatArrayOf(
                0f, 0f, 0f, 0f,
                dp(context, 28).toFloat(), dp(context, 28).toFloat(),
                dp(context, 28).toFloat(), dp(context, 28).toFloat()
            )
        }

    /** بطاقة بيضاء مستديرة بحد رملي رقيق. */
    fun card(context: Context, radiusDp: Int = 20, fill: Int = CARD): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(fill)
            cornerRadius = dp(context, radiusDp).toFloat()
            setStroke(dp(context, 1), LINE)
        }

    /** شارة/خلفية دائرية ملونة للأيقونات. */
    fun circle(fill: Int, stroke: Int = Color.TRANSPARENT, strokeDp: Int = 0, context: Context? = null): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(fill)
            if (strokeDp > 0 && context != null) setStroke(dp(context, strokeDp), stroke)
        }

    fun pill(context: Context, fill: Int, stroke: Int = Color.TRANSPARENT): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(fill)
            cornerRadius = dp(context, 999).toFloat()
            if (stroke != Color.TRANSPARENT) setStroke(dp(context, 1), stroke)
        }

    /** خلفية حقول الإدخال. */
    fun inputBackground(context: Context): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(Color.WHITE)
            cornerRadius = dp(context, 14).toFloat()
            setStroke(dp(context, 1), LINE)
        }

    // أسماء المدخلات مختلفة عمدًا عن أسماء ثوابت الألوان حتى لا تتعارض.
    enum class BtnStyle(val start: Int, val end: Int, val glow: Int, val textColor: Int) {
        PRIMARY(Color.parseColor("#12805A"), GREEN_DEEP, GOLD, Color.WHITE),
        ACCENT(Color.parseColor("#F0C75E"), GOLD_DEEP, GREEN, Color.parseColor("#3A2A05")),
        DANGER(Color.parseColor("#D64541"), Color.parseColor("#96281B"), GOLD, Color.WHITE),
        SOFT(GREEN_SOFT, Color.parseColor("#CBE3D3"), GREEN, GREEN_DEEP),
        GHOST(Color.WHITE, SAND, GOLD, INK)
    }

    /**
     * خلفية زر تتوهج عند الضغط: تدرج أفتح وإطار مضيء سميك وripple
     * فوري. تعمل من minSdk 24 (RippleDrawable متاحة من API 21).
     */
    fun glowButton(context: Context, style: BtnStyle, radiusDp: Int = 16): Drawable {
        val radius = dp(context, radiusDp).toFloat()
        fun layer(bright: Boolean): GradientDrawable {
            val colors = if (bright) {
                intArrayOf(lighten(style.start, 0.22f), lighten(style.end, 0.12f))
            } else {
                intArrayOf(style.start, style.end)
            }
            return GradientDrawable(GradientDrawable.Orientation.TL_BR, colors).apply {
                cornerRadius = radius
                if (bright) {
                    setStroke(dp(context, 3), style.glow)
                } else {
                    setStroke(dp(context, 1), withAlpha(style.glow, 120))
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

    /**
     * يجعل أي عنصر ينكمش لحظة اللمس ثم ينبض بمرونة عند الإفلات،
     * مع اهتزاز خفيف لا يحتاج صلاحية. لا يبتلع النقرة نفسها.
     */
    fun pressable(view: View) {
        view.isClickable = true
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(90).start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val sx = ObjectAnimator.ofFloat(v, View.SCALE_X, v.scaleX, 1f)
                    val sy = ObjectAnimator.ofFloat(v, View.SCALE_Y, v.scaleY, 1f)
                    sx.duration = 260
                    sy.duration = 260
                    sx.interpolator = OvershootInterpolator(2.2f)
                    sy.interpolator = OvershootInterpolator(2.2f)
                    sx.start()
                    sy.start()
                }
            }
            false
        }
    }

    fun lighten(color: Int, fraction: Float): Int {
        val r = (Color.red(color) + (255 - Color.red(color)) * fraction).toInt()
        val g = (Color.green(color) + (255 - Color.green(color)) * fraction).toInt()
        val b = (Color.blue(color) + (255 - Color.blue(color)) * fraction).toInt()
        return Color.rgb(r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
    }

    fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
}
