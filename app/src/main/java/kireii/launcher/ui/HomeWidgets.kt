package kireii.launcher.ui

import android.app.Activity
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kireii.launcher.L
import kireii.launcher.R
import kireii.launcher.apps.ActionExecutor
import kireii.launcher.prefs.Prefs
import kireii.launcher.system.Alarms
import kireii.launcher.system.CalendarStore
import kireii.launcher.system.Notes
import kireii.launcher.system.Todos
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date

/** Alarm, calendar, notes and to-dos below the favourites. */
class HomeWidgets(
    private val activity: Activity,
    private val prefs: Prefs,
    private val onPick: (Int) -> Unit
) {
    val view: LinearLayout = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    val rows = mutableListOf<LinearLayout>()
    var ids: List<String> = emptyList()
        private set
    private var focused = -1
    private var grid: CalendarGrid? = null
    private var calendarView = ""
    /** Numbers of the widgets, line by line. */
    private var lines: List<List<Int>> = emptyList()
    private var alarms: List<Long> = emptyList()
    private var alarmsRead = 0L

    private fun shared(index: Int) = lines.any { it.size > 1 && index in it }

    /** The widget above or below, null at the edge. */
    fun vertical(index: Int, step: Int): Int? {
        val line = lines.indexOfFirst { index in it }
        val next = lines.getOrNull(line + step) ?: return null
        return next.getOrElse(lines[line].indexOf(index)) { next.last() }
    }

    fun sideways(index: Int, step: Int): Int? {
        val line = lines.firstOrNull { index in it } ?: return null
        return line.getOrNull(line.indexOf(index) + step)
    }

    fun first(down: Boolean): Int = (if (down) lines.firstOrNull() else lines.lastOrNull())?.first() ?: 0

    /** Back on the home screen: another alarm may have been set meanwhile. */
    fun returned() { alarmsRead = 0L }

    fun show(newIds: List<String>) {
        if (newIds != ids || calendarView != prefs.calendarView) {
            ids = newIds
            calendarView = prefs.calendarView
            focused = -1
            grid = null
            rows.clear()
            view.removeAllViews()
            ids.forEachIndexed { index, id -> rows.add(row(index, id)) }
            lines = if (Prefs.WIDGET_NOTES in ids && Prefs.WIDGET_TODO in ids) {
                // Notes and to-dos are the last two and share a line.
                ids.indices.toList().dropLast(2).map { listOf(it) } +
                    listOf(listOf(ids.size - 2, ids.size - 1))
            } else ids.indices.map { listOf(it) }
            lines.forEach { line ->
                if (line.size == 1) view.addView(rows[line[0]]) else {
                    val pair = LinearLayout(activity)
                    line.forEachIndexed { place, index ->
                        pair.addView(rows[index], LinearLayout.LayoutParams(0, -1, 1f).apply {
                            topMargin = dp(4)
                            if (place > 0) leftMargin = dp(4)
                        })
                    }
                    view.addView(pair, LinearLayout.LayoutParams(-1, -2))
                }
            }
        }
        view.visibility = if (ids.isEmpty()) View.GONE else View.VISIBLE
        refresh()
    }

    private fun row(index: Int, id: String): LinearLayout {
        val line = line(index, id)
        if (id != Prefs.WIDGET_CALENDAR || calendarView == Prefs.CALENDAR_LINE) return line
        // Overview above, what comes next below.
        val days = CalendarGrid(activity).apply { focusedPanel = false }
        grid = days
        line.background = null
        line.setPadding(0, 0, 0, 0)
        line.setOnClickListener(null)
        line.isClickable = false
        return LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(5), dp(8), dp(3))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) }
            addView(days, LinearLayout.LayoutParams(-1, dp(40)))
            addView(line, LinearLayout.LayoutParams(-1, -2))
            setOnClickListener { onPick(index) }
            SymbianUi.applyPanel(this, false)
        }
    }

    private fun line(index: Int, id: String) = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        val half = id == Prefs.WIDGET_NOTES && Prefs.WIDGET_TODO in ids ||
            id == Prefs.WIDGET_TODO && Prefs.WIDGET_NOTES in ids
        gravity = if (half) Gravity.TOP else Gravity.CENTER_VERTICAL
        setPadding(dp(8), dp(4), dp(8), dp(4))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) }
        val art = when (id) {
            Prefs.WIDGET_ALARM -> SakuraArt.ICON_ALARM
            Prefs.WIDGET_CALENDAR -> SakuraArt.ICON_CALENDAR
            Prefs.WIDGET_TODO -> SakuraArt.ICON_TODO
            else -> SakuraArt.ICON_NOTES
        }
        addView(View(activity).apply {
            background = SakuraArt.icon(art) {
                if (index == focused) SymbianUi.PANEL_FOCUSED_TEXT else SymbianUi.PANEL_TEXT
            }
        }, LinearLayout.LayoutParams(dp(20), dp(20)))
        val content = if (id != Prefs.WIDGET_CALENDAR) {
            LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        } else text("")
        addView(content, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(8) })
        setOnClickListener { onPick(index) }
        SymbianUi.applyPanel(this, false)
    }

    /** One line; what does not fit ends in dots. */
    private fun text(value: String) = SymbianUi.text(activity, value, 13f, bold = true).apply {
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }

    fun refresh() = ids.forEachIndexed { index, id ->
        when (id) {
            Prefs.WIDGET_ALARM -> writeAlarms(index)
            Prefs.WIDGET_TODO -> writeTodos(index)
            Prefs.WIDGET_NOTES -> writeTexts(
                index, Notes.list(activity).take(if (shared(index)) HALF_PLACES else 1)
                    .map { it.title }.ifEmpty { listOf(L.s(R.string.v_note_new)) }, 1
            )
            else -> {
                if (label(index).text.isEmpty()) write(index, today())
                // The calendar may be slow to answer.
                val context = activity.applicationContext
                val week = calendarView == Prefs.CALENDAR_WEEK
                val days = grid
                if (days != null && days.tag != today()) {
                    days.tag = today()
                    showDays(days, week, emptyList())
                }
                Thread {
                    val text = calendarText(CalendarStore.next(context))
                    val events = if (days == null) emptyList() else CalendarStore.around(context, week)
                    activity.runOnUiThread {
                        if (ids.getOrNull(index) == id && days === grid) {
                            write(index, text)
                            if (days != null) showDays(days, week, events)
                        }
                    }
                }.start()
            }
        }
    }

    private fun showDays(days: CalendarGrid, week: Boolean, events: List<CalendarStore.Event>) {
        days.show(Calendar.getInstance(), week, events)
        val height = dp((days.rows + 1) * if (week) 25 else 20)
        if (days.layoutParams.height != height) {
            days.layoutParams = days.layoutParams.apply { this.height = height }
        }
    }

    private fun label(index: Int): TextView {
        val row = rows[index]
        val line = if (row.getChildAt(0) is CalendarGrid) row.getChildAt(1) as LinearLayout else row
        return line.getChildAt(1) as TextView
    }

    private fun write(index: Int, text: String) {
        val label = label(index)
        if (label.text.toString() != text) label.text = text
    }

    /** The next things to do, two side by side when there is room. */
    private fun writeTodos(index: Int) =
        if (shared(index)) writeTexts(index, todoTexts(HALF_PLACES), 1)
        else writeTexts(index, todoTexts(TODO_PLACES), TODO_COLUMNS)

    /** Up to three alarms side by side, where the launcher may know of more than one. */
    private fun writeAlarms(index: Int) {
        val next = Alarms.next(activity)
        if (next == null) alarms = emptyList()
        val texts = if (alarms.size < 2 || next != null && alarms[0] / 60000L != next / 60000L) {
            listOf(alarmText())
        } else alarms.map { shortMoment(it) }
        writeTexts(index, texts, texts.size)
        if (next == null || !Alarms.canReadAll(activity)) return
        val now = System.currentTimeMillis()
        if (now - alarmsRead < ALARMS_EVERY_MS) return
        alarmsRead = now
        val context = activity.applicationContext
        Thread {
            val found = Alarms.all(context).take(ALARM_PLACES)
            activity.runOnUiThread {
                if (found != alarms && ids.getOrNull(index) == Prefs.WIDGET_ALARM) {
                    alarms = found
                    writeAlarms(index)
                }
            }
        }.start()
    }

    private fun writeTexts(index: Int, texts: List<String>, columns: Int) {
        val table = rows[index].getChildAt(1) as LinearLayout
        if (table.tag == texts) return
        table.tag = texts
        table.removeAllViews()
        texts.chunked(columns).forEach { pair ->
            val line = LinearLayout(activity)
            // A single text has the whole width, a last odd one keeps its column.
            val cells = if (texts.size == 1) 1 else columns
            for (column in 0 until cells) {
                line.addView(
                    text(pair.getOrElse(column) { "" }),
                    LinearLayout.LayoutParams(0, -2, 1f).apply {
                        if (column > 0) leftMargin = dp(14)
                    }
                )
            }
            table.addView(line, LinearLayout.LayoutParams(-1, -2))
        }
        SymbianUi.applyPanel(rows[index], index == focused)
    }

    private fun todoTexts(places: Int): List<String> {
        val todos = Todos.list(activity)
        val open = todos.filter { !it.done }
        if (todos.isEmpty()) return listOf(L.s(R.string.k_todo_new))
        if (open.isEmpty()) {
            return listOf(Cute.title(activity, L.s(R.string.k_todo_all_done), Cute.HEART))
        }
        // The last place counts what does not fit.
        // With only a few places, all of them are for what was put on top.
        val count = places > HALF_PLACES
        val shown = open.take(if (count && open.size > places) places - 1 else places)
        val texts = shown.map { TodoActivity.box() + " " + it.text.replace('\n', ' ').take(60) }
        val more = open.size - shown.size
        return if (count && more > 0) texts + L.s(R.string.k_todo_more, more) else texts
    }

    private fun alarmManager(): AlarmManager? =
        Compat.service(activity, Context.ALARM_SERVICE)

    private fun alarmText(): String {
        val next = try { alarmManager()?.nextAlarmClock } catch (_: Exception) { null }
            ?: return L.s(R.string.v_alarm_none)
        return moment(next.triggerTime, false)
    }

    private fun today() = SimpleDateFormat("EEE d MMM", L.locale()).format(Date())

    private fun calendarText(event: CalendarStore.Event?): String =
        if (event == null) today() + ": " + L.s(R.string.v_calendar_none)
        else moment(event.begin, event.allDay) + "  " + event.title

    /** "Today 07:00" or "Mon 4 Jan 07:00". */
    private fun moment(time: Long, allDay: Boolean): String {
        val now = Calendar.getInstance()
        val then = Calendar.getInstance().apply { timeInMillis = time }
        val sameDay = now.get(Calendar.YEAR) == then.get(Calendar.YEAR) &&
            now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)
        val day = if (sameDay) L.s(R.string.v_today)
            else SimpleDateFormat("EEE d MMM", L.locale()).format(then.time)
        if (allDay) return day
        return day + " " + SimpleDateFormat(
            if (prefs.clock24) "HH:mm" else "h:mm a", L.locale()
        ).format(then.time)
    }

    /** "07:00" today, "07:00 Mon" on another day. */
    private fun shortMoment(time: Long): String {
        val day = SimpleDateFormat("yyyyDDD", L.locale())
        val clock = if (prefs.clock24) "HH:mm" else "h:mm a"
        return SimpleDateFormat(
            if (day.format(Date(time)) == day.format(Date())) clock else "$clock EEE", L.locale()
        ).format(Date(time))
    }

    fun highlight(index: Int) {
        if (index == focused) return
        val old = focused
        focused = index
        grid?.focusedPanel = index >= 0 && ids.getOrNull(index) == Prefs.WIDGET_CALENDAR
        listOf(old, index).forEach { i ->
            rows.getOrNull(i)?.let { SymbianUi.applyPanel(it, i == focused) }
        }
    }

    fun activate(index: Int) {
        when (ids.getOrNull(index)) {
            Prefs.WIDGET_ALARM -> openAlarms()
            Prefs.WIDGET_CALENDAR -> ActionExecutor.execute(activity, Prefs.ACTION_CALENDAR)
            Prefs.WIDGET_TODO -> ActionExecutor.execute(activity, Prefs.ACTION_TODO)
            Prefs.WIDGET_NOTES -> ActionExecutor.execute(activity, Prefs.ACTION_NOTES)
        }
    }

    /** The list of alarms of the clock app, whichever one is installed. */
    private fun openAlarms() {
        try {
            activity.startActivity(
                Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        } catch (_: Exception) {
            // Not every clock app offers it.
        }
        try {
            val show = alarmManager()?.nextAlarmClock?.showIntent
            if (show != null) {
                show.send()
                return
            }
        } catch (_: Exception) {
        }
        val repo = kireii.launcher.apps.AppRepository(activity)
        val clock = repo.loadApps().firstOrNull { "clock" in it.packageName.lowercase() }
        if (clock == null || !repo.launch(clock)) {
            Toast.makeText(activity, L.s(R.string.v_alarm_no_app), Toast.LENGTH_LONG).show()
        }
    }

    private fun dp(value: Int): Int = SymbianUi.dp(activity, value)

    companion object {
        /** How many to-dos the home screen shows now. */
        fun todosShown(prefs: Prefs): Int = prefs.homeWidgets().let {
            when {
                Prefs.WIDGET_TODO !in it -> 0
                Prefs.WIDGET_NOTES in it -> HALF_PLACES
                else -> TODO_PLACES
            }
        }

        private const val TODO_COLUMNS = 2
        private const val TODO_PLACES = 3 * TODO_COLUMNS
        /** Lines of notes and to-dos when they share a line of the screen. */
        private const val HALF_PLACES = 2
        private const val ALARM_PLACES = 3
        private const val ALARMS_EVERY_MS = 10 * 60 * 1000L
    }
}
