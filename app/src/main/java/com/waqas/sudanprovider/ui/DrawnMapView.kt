package com.waqas.sudanprovider.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import com.waqas.sudanprovider.data.GeoPoint
import com.waqas.sudanprovider.data.MapProjection
import kotlin.math.max

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.

/** دور علامة على الخريطة المرسومة، يحدد لونها. */
enum class MapMarkerKind { PROVIDER, CUSTOMER, COURIER }

/** علامة موقع بعنوان عربي على الخريطة المرسومة. */
data class MapMarker(
    val point: GeoPoint,
    val label: String,
    val kind: MapMarkerKind
)

/**
 * خريطة مرسومة Canvas داخل التطبيق دون أي مكتبة خارجية أو صور:
 * خلفية أحياء وشوارع مرسومة، خط مسار متقطع، وعلامات ملونة
 * بعناوين عربية (المقدم، موقعك، المندوب). الإسقاط من
 * [MapProjection] مع حشو حتى لا تلتصق العلامات بالحواف.
 * قابلة لإعادة الاستعمال في صفحة المقدم وشاشة تتبع الطلب.
 */
class DrawnMapView(
    context: Context,
    private val markers: List<MapMarker>,
    private val route: List<GeoPoint> = emptyList()
) : View(context) {

    private val density = context.resources.displayMetrics.density
    private fun dp(value: Float): Float = value * density

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#EDF2E4")
        style = Paint.Style.FILL
    }
    private val blockPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E2EAD2")
        style = Paint.Style.FILL
    }
    private val streetPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val riverPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#B9D9E8")
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val routePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Design.GOLD_DEEP
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val pinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val pinRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
    }
    private val labelBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Design.INK
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    init {
        contentDescription = "خريطة: " + markers.joinToString("، ") { it.label }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val heightMode = MeasureSpec.getMode(heightMeasureSpec)
        val wanted = dp(220f).toInt()
        val height = if (heightMode == MeasureSpec.EXACTLY) {
            MeasureSpec.getSize(heightMeasureSpec)
        } else {
            wanted
        }
        setMeasuredDimension(width, height)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // قصّ بزوايا مستديرة كبقية بطاقات التطبيق.
        val clip = Path().apply {
            addRoundRect(RectF(0f, 0f, w, h), dp(18f), dp(18f), Path.Direction.CW)
        }
        canvas.save()
        canvas.clipPath(clip)
        canvas.drawRect(0f, 0f, w, h, bgPaint)
        drawNeighborhoods(canvas, w, h)

        val validMarkers = markers.filter { it.point.isValid }
        val validRoute = route.filter { it.isValid }
        val allPoints = validRoute + validMarkers.map { it.point }
        if (allPoints.isNotEmpty()) {
            val projected = MapProjection.project(allPoints, w, h, dp(44f))
            val routePoints = projected.take(validRoute.size)
            val markerPoints = projected.drop(validRoute.size)
            drawRoute(canvas, routePoints)
            validMarkers.forEachIndexed { index, marker ->
                val p = markerPoints[index]
                drawMarker(canvas, p.x, p.y, marker, w)
            }
        }
        canvas.restore()
    }

    /** أحياء وشوارع ونهر مرسومة بخطوط بسيطة تعطي إحساس الخريطة. */
    private fun drawNeighborhoods(canvas: Canvas, w: Float, h: Float) {
        // كتل أحياء بلون أفتح
        val blocks = listOf(
            RectF(w * 0.04f, h * 0.06f, w * 0.30f, h * 0.34f),
            RectF(w * 0.58f, h * 0.05f, w * 0.95f, h * 0.30f),
            RectF(w * 0.08f, h * 0.62f, w * 0.38f, h * 0.94f),
            RectF(w * 0.66f, h * 0.60f, w * 0.96f, h * 0.92f)
        )
        blocks.forEach { canvas.drawRoundRect(it, dp(10f), dp(10f), blockPaint) }

        // النيل يعبر الخريطة قطريًا
        riverPaint.strokeWidth = dp(16f)
        val river = Path().apply {
            moveTo(-dp(10f), h * 0.82f)
            cubicTo(w * 0.30f, h * 0.66f, w * 0.55f, h * 0.42f, w + dp(10f), h * 0.18f)
        }
        canvas.drawPath(river, riverPaint)

        // شوارع رئيسية وفرعية
        streetPaint.strokeWidth = dp(7f)
        canvas.drawLine(0f, h * 0.45f, w, h * 0.45f, streetPaint)
        canvas.drawLine(w * 0.48f, 0f, w * 0.48f, h, streetPaint)
        streetPaint.strokeWidth = dp(4f)
        canvas.drawLine(0f, h * 0.16f, w, h * 0.16f, streetPaint)
        canvas.drawLine(0f, h * 0.74f, w, h * 0.74f, streetPaint)
        canvas.drawLine(w * 0.20f, 0f, w * 0.20f, h, streetPaint)
        canvas.drawLine(w * 0.78f, 0f, w * 0.78f, h, streetPaint)
    }

    private fun drawRoute(
        canvas: Canvas,
        points: List<com.waqas.sudanprovider.data.ProjectedPoint>
    ) {
        if (points.size < 2) return
        routePaint.strokeWidth = dp(4f)
        routePaint.pathEffect = DashPathEffect(floatArrayOf(dp(10f), dp(7f)), 0f)
        val path = Path().apply {
            moveTo(points.first().x, points.first().y)
            points.drop(1).forEach { lineTo(it.x, it.y) }
        }
        canvas.drawPath(path, routePaint)
        routePaint.pathEffect = null
    }

    private fun drawMarker(canvas: Canvas, x: Float, y: Float, marker: MapMarker, w: Float) {
        val color = when (marker.kind) {
            MapMarkerKind.PROVIDER -> Design.GREEN
            MapMarkerKind.CUSTOMER -> Design.SKY
            MapMarkerKind.COURIER -> Design.GOLD_DEEP
        }
        // دبوس: دائرة ملونة بحلقة بيضاء ونقطة وسطى
        pinPaint.color = color
        canvas.drawCircle(x, y, dp(13f), pinPaint)
        pinRingPaint.strokeWidth = dp(3f)
        canvas.drawCircle(x, y, dp(13f), pinRingPaint)
        pinPaint.color = Color.WHITE
        canvas.drawCircle(x, y, dp(5f), pinPaint)

        // عنوان عربي في شارة بيضاء فوق الدبوس، لا يخرج عن الخريطة
        if (marker.label.isBlank()) return
        labelPaint.textSize = dp(12f)
        val textWidth = labelPaint.measureText(marker.label)
        val padX = dp(8f)
        val labelW = textWidth + padX * 2f
        val labelH = dp(22f)
        val left = (x - labelW / 2f).coerceIn(dp(4f), max(dp(4f), w - labelW - dp(4f)))
        val top = max(dp(4f), y - dp(13f) - labelH - dp(5f))
        val rect = RectF(left, top, left + labelW, top + labelH)
        canvas.drawRoundRect(rect, dp(11f), dp(11f), labelBgPaint)
        val baseline = top + labelH / 2f -
            (labelPaint.descent() + labelPaint.ascent()) / 2f
        canvas.drawText(marker.label, left + labelW / 2f, baseline, labelPaint)
    }
}
