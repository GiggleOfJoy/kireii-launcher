package kireii.launcher.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import kireii.launcher.L
import kireii.launcher.system.CalendarStore
import kireii.launcher.system.FlowerDays
import java.text.DateFormatSymbols
import java.util.Calendar

/** Days of one month or one week: a heart around entries, a flower around marked days. */
class CalendarGrid(context: Context) : View(context) {

    /** Midnight of the day that was touched; without it touches pass through. */
    var onPick: ((Long) -> Unit)? = null
    /** Text on a panel instead of on the screen background. */
    var focusedPanel: Boolean? = null
        set(value) { if (field != value) { field = value; invalidate() } }

    private companion object {
        /** Share of the filling in a flower; the outline keeps its full strength. */
        const val FILLING = 0.2f
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val shape = Paint(Paint.ANTI_ALIAS_FLAG)
    private var selected = CalendarStore.midnight(Calendar.getInstance())
    private var week = false
    private var busy: Set<Long> = emptySet()

    fun show(day: Calendar, week: Boolean, events: List<CalendarStore.Event>) {
        selected = CalendarStore.midnight(day.clone() as Calendar)
        this.week = week
        busy = events.map {
            CalendarStore.midnight(Calendar.getInstance().apply { timeInMillis = it.begin }).timeInMillis
        }.toSet()
        invalidate()
    }

    /** Rows of days, without the line of weekday names. */
    val rows: Int
        get() = if (week) 1 else
            (blanks() + selected.getActualMaximum(Calendar.DAY_OF_MONTH) + 6) / 7

    /** Empty cells before the first of the month. */
    private fun blanks() = CalendarStore.weekday(
        (selected.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, 1) }
    )

    private fun dayAt(cell: Int): Calendar? {
        val day = selected.clone() as Calendar
        if (week) {
            day.add(Calendar.DAY_OF_MONTH, cell - CalendarStore.weekday(selected))
            return day
        }
        val number = cell - blanks() + 1
        if (number !in 1..day.getActualMaximum(Calendar.DAY_OF_MONTH)) return null
        return day.apply { set(Calendar.DAY_OF_MONTH, number) }
    }

    override fun onDraw(canvas: Canvas) {
        val cellW = width / 7f
        val cellH = height / (rows + 1f)
        paint.textSize = minOf(cellH * 0.6f, cellW * 0.42f)
        val middle = -(paint.ascent() + paint.descent()) / 2f
        val normal = when (focusedPanel) {
            null -> SymbianUi.TEXT
            true -> SymbianUi.PANEL_FOCUSED_TEXT
            false -> SymbianUi.PANEL_TEXT
        }
        val names = DateFormatSymbols.getInstance(L.locale()).shortWeekdays
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.color = when (focusedPanel) {
            null -> SymbianUi.TEXT_DIM
            true -> SymbianUi.PANEL_FOCUSED_TEXT_DIM
            false -> SymbianUi.PANEL_TEXT_DIM
        }
        for (i in 0 until 7) {
            val name = names[(CalendarStore.firstWeekday() - 1 + i) % 7 + 1].take(2)
            canvas.drawText(name, cellW * (i + 0.5f), cellH / 2f + middle, paint)
        }
        val today = CalendarStore.midnight(Calendar.getInstance()).timeInMillis
        val flowers = FlowerDays.strengths(context)
        for (cell in 0 until rows * 7) {
            val day = dayAt(cell) ?: continue
            val left = cell % 7 * cellW
            val top = (cell / 7 + 1) * cellH
            val here = day.timeInMillis == selected.timeInMillis
            val isToday = day.timeInMillis == today
            if (here || isToday) {
                val box = if (here) SymbianUi.itemDrawable(true) else SymbianUi.panelDrawable(false)
                box.setBounds(
                    left.toInt() + 1, top.toInt() + 1,
                    (left + cellW).toInt() - 1, (top + cellH).toInt() - 1
                )
                box.draw(canvas)
            }
            paint.color = when {
                here -> SymbianUi.SELECTED_TEXT
                isToday -> SymbianUi.PANEL_TEXT
                else -> normal
            }
            paint.typeface = if (isToday) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            val centerX = left + cellW / 2f
            val centerY = top + cellH / 2f
            val flower = flowers(day.timeInMillis)
            val entry = day.timeInMillis in busy
            val size = minOf(cellH * 0.94f, cellW * 0.78f)
            if (flower != null) petals(canvas, SakuraArt.flower(centerX, centerY, size), flower)
            else if (entry) outline(canvas, heart(centerX, centerY, size))
            if (flower != null && entry) {
                // Both: a small filled heart beside the flower.
                shape.style = Paint.Style.FILL
                shape.color = SymbianUi.sakura.focusLine
                canvas.drawPath(
                    heart(centerX + size * 0.55f, centerY - size * 0.3f, size * 0.36f), shape
                )
            }
            canvas.drawText(
                day.get(Calendar.DAY_OF_MONTH).toString(), centerX, centerY + middle, paint
            )
        }
    }

    private fun outline(canvas: Canvas, path: Path) {
        val art = SymbianUi.sakura
        paint(canvas, path, alpha(art.petal, 0.31f), art.focusLine)
    }

    /** Flower of a marked day; [strength] fades from the first to the last day, the filling stays faint. */
    private fun petals(canvas: Canvas, path: Path, strength: Float) {
        val art = SymbianUi.sakura
        paint(
            canvas, path, alpha(art.petalDark, strength * FILLING), alpha(art.focusLine, strength)
        )
    }

    private fun alpha(color: Int, share: Float) =
        (color and 0xFFFFFF) or ((share * 255).toInt() shl 24)

    private fun paint(canvas: Canvas, path: Path, fill: Int, line: Int) {
        shape.style = Paint.Style.FILL
        shape.color = fill
        canvas.drawPath(path, shape)
        shape.style = Paint.Style.STROKE
        shape.strokeWidth = resources.displayMetrics.density * 1.3f
        shape.color = line
        canvas.drawPath(path, shape)
    }

    /** Wide enough that a two-digit number fits into it. */
    private fun heart(x: Float, y: Float, size: Float) = Path().apply {
        val w = size * 0.62f
        val top = y - size * 0.30f
        val tip = y + size * 0.50f
        moveTo(x, top)
        cubicTo(x - w * 0.35f, y - size * 0.62f, x - w * 1.15f, y - size * 0.45f, x - w, y - size * 0.02f)
        cubicTo(x - w * 0.9f, y + size * 0.24f, x - w * 0.35f, y + size * 0.36f, x, tip)
        cubicTo(x + w * 0.35f, y + size * 0.36f, x + w * 0.9f, y + size * 0.24f, x + w, y - size * 0.02f)
        cubicTo(x + w * 1.15f, y - size * 0.45f, x + w * 0.35f, y - size * 0.62f, x, top)
        close()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val pick = onPick ?: return false
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            val column = (event.x / (width / 7f)).toInt().coerceIn(0, 6)
            val row = (event.y / (height / (rows + 1f))).toInt() - 1
            if (row in 0 until rows) dayAt(row * 7 + column)?.let { pick(it.timeInMillis) }
        }
        return true
    }
}
