package com.waqas.sudanprovider.ui

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.

/**
 * أيقونات «خدماتنا» مرسومة Canvas بالكامل: بلا إيموجي وبلا صور خارجية.
 * تُرسم في فضاء 100×100 ثم تُقاس على حدود العنصر.
 */
enum class IconType {
    BASKET, CLOCHE, BUS, BOX, PHARMACY, WRENCH, SPARKLE,
    HOME, RECEIPT, USER, SEARCH, CART, PIN, STAR, CLOCK,
    CHECK, PHONE, LEAF, TRUCK, WALLET
}

class IconDrawable(
    private val type: IconType,
    private val color: Int,
    private val accent: Int = color
) : Drawable() {

    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 7f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        canvas.save()
        canvas.translate(b.left.toFloat(), b.top.toFloat())
        canvas.scale(b.width() / 100f, b.height() / 100f)
        stroke.color = color
        fill.color = color
        when (type) {
            IconType.BASKET -> {
                // مقبض
                canvas.drawArc(RectF(28f, 14f, 72f, 58f), 180f, 180f, false, stroke)
                // جسم السلة
                val body = Path().apply {
                    moveTo(16f, 48f); lineTo(84f, 48f); lineTo(77f, 84f)
                    lineTo(23f, 84f); close()
                }
                canvas.drawPath(body, fill)
                // خطوط السلة بلون الخلفية الفاتح
                stroke.color = accent
                stroke.strokeWidth = 5f
                canvas.drawLine(38f, 58f, 41f, 76f, stroke)
                canvas.drawLine(50f, 58f, 50f, 76f, stroke)
                canvas.drawLine(62f, 58f, 59f, 76f, stroke)
                stroke.strokeWidth = 7f
            }
            IconType.CLOCHE -> {
                canvas.drawArc(RectF(16f, 30f, 84f, 78f), 180f, 180f, false, stroke)
                canvas.drawLine(10f, 78f, 90f, 78f, stroke)
                fill.color = accent
                canvas.drawCircle(50f, 26f, 6f, fill)
                canvas.drawLine(24f, 88f, 76f, 88f, stroke)
            }
            IconType.BUS -> {
                val body = RectF(18f, 16f, 82f, 76f)
                canvas.drawRoundRect(body, 12f, 12f, stroke)
                canvas.drawLine(18f, 46f, 82f, 46f, stroke)
                canvas.drawLine(50f, 16f, 50f, 46f, stroke)
                fill.color = accent
                canvas.drawCircle(33f, 82f, 7f, fill)
                canvas.drawCircle(67f, 82f, 7f, fill)
                canvas.drawCircle(30f, 60f, 4f, fill)
                canvas.drawCircle(70f, 60f, 4f, fill)
            }
            IconType.BOX -> {
                val box = Path().apply {
                    moveTo(50f, 12f); lineTo(86f, 30f); lineTo(86f, 70f)
                    lineTo(50f, 88f); lineTo(14f, 70f); lineTo(14f, 30f); close()
                }
                canvas.drawPath(box, stroke)
                canvas.drawLine(14f, 30f, 50f, 48f, stroke)
                canvas.drawLine(86f, 30f, 50f, 48f, stroke)
                canvas.drawLine(50f, 48f, 50f, 88f, stroke)
                stroke.color = accent
                canvas.drawLine(32f, 21f, 68f, 39f, stroke)
            }
            IconType.PHARMACY -> {
                canvas.drawRoundRect(RectF(16f, 16f, 84f, 84f), 16f, 16f, stroke)
                fill.color = accent
                val cross = Path().apply {
                    moveTo(43f, 30f); lineTo(57f, 30f); lineTo(57f, 43f)
                    lineTo(70f, 43f); lineTo(70f, 57f); lineTo(57f, 57f)
                    lineTo(57f, 70f); lineTo(43f, 70f); lineTo(43f, 57f)
                    lineTo(30f, 57f); lineTo(30f, 43f); lineTo(43f, 43f); close()
                }
                canvas.drawPath(cross, fill)
            }
            IconType.WRENCH -> {
                val wrench = Path().apply {
                    moveTo(66f, 14f)
                    arcTo(RectF(44f, 10f, 86f, 52f), -60f, 250f, false)
                    lineTo(34f, 78f)
                    arcTo(RectF(14f, 66f, 44f, 96f), 130f, 200f, false)
                    lineTo(58f, 48f)
                    close()
                }
                canvas.drawPath(wrench, stroke)
                fill.color = accent
                canvas.drawCircle(72f, 28f, 5f, fill)
            }
            IconType.SPARKLE -> {
                val star = Path().apply {
                    moveTo(44f, 12f); lineTo(52f, 38f); lineTo(78f, 46f)
                    lineTo(52f, 54f); lineTo(44f, 80f); lineTo(36f, 54f)
                    lineTo(10f, 46f); lineTo(36f, 38f); close()
                }
                canvas.drawPath(star, fill)
                fill.color = accent
                val small = Path().apply {
                    moveTo(78f, 62f); lineTo(82f, 74f); lineTo(94f, 78f)
                    lineTo(82f, 82f); lineTo(78f, 94f); lineTo(74f, 82f)
                    lineTo(62f, 78f); lineTo(74f, 74f); close()
                }
                canvas.drawPath(small, fill)
            }
            IconType.HOME -> {
                val roof = Path().apply {
                    moveTo(14f, 48f); lineTo(50f, 16f); lineTo(86f, 48f)
                }
                canvas.drawPath(roof, stroke)
                canvas.drawRect(RectF(26f, 44f, 74f, 84f), stroke)
                fill.color = accent
                canvas.drawRoundRect(RectF(43f, 60f, 57f, 84f), 4f, 4f, fill)
            }
            IconType.RECEIPT -> {
                val paper = Path().apply {
                    moveTo(26f, 12f); lineTo(74f, 12f); lineTo(74f, 88f)
                    lineTo(64f, 80f); lineTo(54f, 88f); lineTo(44f, 80f)
                    lineTo(34f, 88f); lineTo(26f, 80f); close()
                }
                canvas.drawPath(paper, stroke)
                stroke.color = accent
                stroke.strokeWidth = 5f
                canvas.drawLine(36f, 32f, 64f, 32f, stroke)
                canvas.drawLine(36f, 46f, 64f, 46f, stroke)
                canvas.drawLine(36f, 60f, 54f, 60f, stroke)
                stroke.strokeWidth = 7f
            }
            IconType.USER -> {
                canvas.drawCircle(50f, 34f, 16f, stroke)
                canvas.drawArc(RectF(18f, 58f, 82f, 104f), 180f, 180f, false, stroke)
                fill.color = accent
                canvas.drawCircle(50f, 34f, 5f, fill)
            }
            IconType.SEARCH -> {
                canvas.drawCircle(42f, 42f, 26f, stroke)
                canvas.drawLine(62f, 62f, 86f, 86f, stroke)
            }
            IconType.CART -> {
                canvas.drawLine(10f, 20f, 22f, 20f, stroke)
                canvas.drawLine(22f, 20f, 30f, 66f, stroke)
                canvas.drawLine(30f, 66f, 82f, 66f, stroke)
                canvas.drawLine(26f, 34f, 88f, 34f, stroke)
                canvas.drawLine(88f, 34f, 82f, 66f, stroke)
                fill.color = accent
                canvas.drawCircle(38f, 82f, 7f, fill)
                canvas.drawCircle(74f, 82f, 7f, fill)
            }
            IconType.PIN -> {
                val pin = Path().apply {
                    moveTo(50f, 90f)
                    cubicTo(50f, 90f, 20f, 58f, 20f, 38f)
                    arcTo(RectF(20f, 10f, 80f, 66f), 180f, 180f, false)
                    cubicTo(80f, 58f, 50f, 90f, 50f, 90f)
                    close()
                }
                canvas.drawPath(pin, stroke)
                fill.color = accent
                canvas.drawCircle(50f, 38f, 9f, fill)
            }
            IconType.STAR -> {
                val star = Path()
                val cx = 50f; val cy = 50f
                for (i in 0 until 10) {
                    val radius = if (i % 2 == 0) 38f else 16f
                    val angle = Math.toRadians((i * 36 - 90).toDouble())
                    val x = cx + (radius * Math.cos(angle)).toFloat()
                    val y = cy + (radius * Math.sin(angle)).toFloat()
                    if (i == 0) star.moveTo(x, y) else star.lineTo(x, y)
                }
                star.close()
                canvas.drawPath(star, fill)
            }
            IconType.CLOCK -> {
                canvas.drawCircle(50f, 50f, 38f, stroke)
                canvas.drawLine(50f, 50f, 50f, 28f, stroke)
                canvas.drawLine(50f, 50f, 66f, 58f, stroke)
            }
            IconType.CHECK -> {
                val check = Path().apply {
                    moveTo(18f, 54f); lineTo(42f, 78f); lineTo(84f, 26f)
                }
                stroke.strokeWidth = 10f
                canvas.drawPath(check, stroke)
                stroke.strokeWidth = 7f
            }
            IconType.PHONE -> {
                val phone = Path().apply {
                    moveTo(28f, 14f)
                    lineTo(44f, 14f); lineTo(50f, 34f); lineTo(40f, 44f)
                    cubicTo(48f, 58f, 58f, 66f, 72f, 72f)
                    lineTo(82f, 62f); lineTo(88f, 74f)
                    cubicTo(88f, 84f, 80f, 90f, 70f, 88f)
                    cubicTo(44f, 82f, 24f, 62f, 18f, 36f)
                    cubicTo(16f, 26f, 20f, 16f, 28f, 14f)
                    close()
                }
                canvas.drawPath(phone, stroke)
            }
            IconType.LEAF -> {
                val leaf = Path().apply {
                    moveTo(20f, 80f)
                    cubicTo(20f, 40f, 48f, 16f, 84f, 16f)
                    cubicTo(84f, 56f, 58f, 84f, 24f, 84f)
                    close()
                }
                canvas.drawPath(leaf, fill)
                stroke.color = accent
                stroke.strokeWidth = 5f
                canvas.drawLine(26f, 78f, 72f, 30f, stroke)
                stroke.strokeWidth = 7f
            }
            IconType.TRUCK -> {
                canvas.drawRect(RectF(8f, 28f, 58f, 68f), stroke)
                val cab = Path().apply {
                    moveTo(58f, 42f); lineTo(76f, 42f); lineTo(90f, 58f)
                    lineTo(90f, 68f); lineTo(58f, 68f); close()
                }
                canvas.drawPath(cab, stroke)
                fill.color = accent
                canvas.drawCircle(28f, 76f, 8f, fill)
                canvas.drawCircle(72f, 76f, 8f, fill)
            }
            IconType.WALLET -> {
                canvas.drawRoundRect(RectF(12f, 26f, 88f, 78f), 12f, 12f, stroke)
                canvas.drawLine(12f, 42f, 88f, 42f, stroke)
                fill.color = accent
                canvas.drawCircle(72f, 62f, 6f, fill)
            }
        }
        canvas.restore()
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
