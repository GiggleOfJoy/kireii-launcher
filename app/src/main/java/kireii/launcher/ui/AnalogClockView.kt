package kireii.launcher.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import kotlin.math.cos
import kotlin.math.sin

/** Clock with hands. It has no second hand: the home screen only wakes once a minute. */
class AnalogClockView(context: Context) : View(context) {

    private var hour = 0
    private var minute = 0

    // Peintures réutilisées : aucune allocation dans onDraw.
    private val facePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val handPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val numeralPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    fun setTime(hourOfDay: Int, minuteOfHour: Int) {
        if (hourOfDay == hour && minuteOfHour == minute) return
        hour = hourOfDay
        minute = minuteOfHour
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val fallback = SymbianUi.dp(context, 96)
        setMeasuredDimension(
            resolveSize(fallback, widthMeasureSpec),
            resolveSize(fallback, heightMeasureSpec)
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val radius = minOf(width, height) / 2f - SymbianUi.dp(context, 3)

        drawFace(canvas, cx, cy, radius)
        drawTicksAndNumerals(canvas, cx, cy, radius)

        // Aiguilles : l'heure glisse avec les minutes, comme une
        // vraie horloge mécanique.
        val minuteAngle = minute * 6f
        val hourAngle = (hour % 12) * 30f + minute * 0.5f
        handPaint.color = SymbianUi.TEXT
        drawHand(canvas, cx, cy, hourAngle, radius * 0.48f, radius * 0.10f)
        drawHand(canvas, cx, cy, minuteAngle, radius * 0.72f, radius * 0.07f)

        // Moyeu central dans la couleur d'accent du thème.
        facePaint.color = SymbianUi.BLUE_MID
        canvas.drawCircle(cx, cy, radius * 0.07f, facePaint)
    }

    private fun drawHand(
        canvas: Canvas, cx: Float, cy: Float,
        angleDegrees: Float, length: Float, strokeWidth: Float
    ) {
        val rad = Math.toRadians((angleDegrees - 90f).toDouble())
        handPaint.strokeWidth = strokeWidth
        canvas.drawLine(
            cx - (cos(rad) * length * 0.18f).toFloat(),
            cy - (sin(rad) * length * 0.18f).toFloat(),
            cx + (cos(rad) * length).toFloat(),
            cy + (sin(rad) * length).toFloat(),
            handPaint
        )
    }

    private fun drawFace(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        facePaint.color = SymbianUi.PANEL
        canvas.drawCircle(cx, cy, radius, facePaint)
        rimPaint.strokeWidth = SymbianUi.dp(context, 3).toFloat()
        rimPaint.color = SymbianUi.sakura.line
        canvas.drawCircle(cx, cy, radius - rimPaint.strokeWidth / 2f, rimPaint)
    }

    private fun drawTicksAndNumerals(
        canvas: Canvas, cx: Float, cy: Float, radius: Float
    ) {
        tickPaint.color = SymbianUi.TEXT
        for (i in 0 until 12) {
            val quarter = i % 3 == 0
            val rad = Math.toRadians((i * 30f - 90f).toDouble())
            val outer = radius * 0.94f
            val inner = radius * if (quarter) 0.80f else 0.87f
            tickPaint.strokeWidth =
                radius * if (quarter) 0.045f else 0.028f
            canvas.drawLine(
                cx + (cos(rad) * inner).toFloat(),
                cy + (sin(rad) * inner).toFloat(),
                cx + (cos(rad) * outer).toFloat(),
                cy + (sin(rad) * outer).toFloat(),
                tickPaint
            )
        }
        // Chiffres des quarts : le repère qui rend le cadran lisible
        // d'un coup d'œil sur 3,4 pouces, dans la police du thème.
        numeralPaint.color = SymbianUi.TEXT
        numeralPaint.typeface = android.graphics.Typeface.DEFAULT_BOLD
        numeralPaint.textSize = radius * 0.30f
        val fm = numeralPaint.fontMetrics
        val baselineOffset = -(fm.ascent + fm.descent) / 2f
        val labels = arrayOf("12", "3", "6", "9")
        for (i in labels.indices) {
            val rad = Math.toRadians((i * 90f - 90f).toDouble())
            val dist = radius * 0.62f
            canvas.drawText(
                labels[i],
                cx + (cos(rad) * dist).toFloat(),
                cy + (sin(rad) * dist).toFloat() + baselineOffset,
                numeralPaint
            )
        }
    }
}
