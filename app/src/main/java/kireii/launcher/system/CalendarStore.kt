package kireii.launcher.system

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.provider.CalendarContract.Instances
import kireii.launcher.L
import kireii.launcher.ui.Compat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.TimeZone

/** Own entries together with the events of the phone, which are only read. */
object CalendarStore {

    /** [ownId] is not 0 for an entry written in the launcher. */
    class Event(
        val title: String, val begin: Long, val allDay: Boolean, val ownId: Long = 0,
        val details: String = "", val repeats: Boolean = false
    ) {
        fun time(clock24: Boolean): String = if (allDay) "" else
            SimpleDateFormat(if (clock24) "HH:mm" else "h:mm a", L.locale()).format(Date(begin))
    }

    fun allowed(context: Context) =
        Compat.hasPermission(context, Manifest.permission.READ_CALENDAR)

    /** Events between two moments, in order. All-day events start at local midnight. */
    fun events(context: Context, from: Long, to: Long): List<Event> =
        (phoneEvents(context, from, to) + ownEvents(context, from, to)).sortedBy { it.begin }

    private fun ownEvents(context: Context, from: Long, to: Long) = OwnEvents.list(context)
        .flatMap { entry ->
            entry.times(if (entry.allDay) from - 2 * DAY else from).takeWhile { it < to }
                .filter { !entry.allDay || nextDay(it) > from }
                .map { Event(entry.title, it, entry.allDay, entry.id, entry.details, entry.repeats) }
        }

    private fun phoneEvents(context: Context, from: Long, to: Long): List<Event> {
        if (!allowed(context)) return emptyList()
        val uri = Instances.CONTENT_URI.buildUpon().let {
            // All-day events are stored in UTC: ask a day wider, then filter.
            ContentUris.appendId(it, from - DAY); ContentUris.appendId(it, to + DAY); it.build()
        }
        return try {
            context.contentResolver.query(
                uri, arrayOf(Instances.TITLE, Instances.BEGIN, Instances.END, Instances.ALL_DAY),
                Instances.VISIBLE + "=1", null, null
            )?.use { c ->
                val found = mutableListOf<Event>()
                while (c.moveToNext() && found.size < 500) {
                    val allDay = c.getInt(3) == 1
                    val begin = if (allDay) local(c.getLong(1)) else c.getLong(1)
                    val end = if (allDay) local(c.getLong(2)) else c.getLong(2)
                    val title = c.getString(0).orEmpty().ifEmpty { "–" }
                    if (allDay) {
                        // One entry for each day of a holiday.
                        var day = begin
                        while (day < end && day < to) {
                            if (day + DAY > from) found.add(Event(title, day, true))
                            day = nextDay(day)
                        }
                    } else if (begin < to && (end > from || begin >= from)) {
                        found.add(Event(title, begin, false))
                    }
                }
                found.sortedBy { it.begin }
            }.orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun midnight(c: Calendar): Calendar = c.apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }

    fun firstWeekday() =
        if (L.locale().language == "ja") Calendar.SUNDAY else Calendar.MONDAY

    /** Days since the start of the week. */
    fun weekday(day: Calendar) = (day.get(Calendar.DAY_OF_WEEK) - firstWeekday() + 7) % 7

    /** Events of the week or month around today. */
    fun around(context: Context, week: Boolean): List<Event> {
        val from = midnight(Calendar.getInstance())
        if (week) from.add(Calendar.DAY_OF_MONTH, -weekday(from))
        else from.set(Calendar.DAY_OF_MONTH, 1)
        val to = (from.clone() as Calendar).apply {
            if (week) add(Calendar.DAY_OF_MONTH, 7) else add(Calendar.MONTH, 1)
        }
        return events(context, from.timeInMillis, to.timeInMillis)
    }

    /** What comes next within a month, an event under way included. */
    fun next(context: Context): Event? {
        val now = System.currentTimeMillis()
        return events(context, now, now + 31 * DAY).firstOrNull()
    }

    private fun nextDay(day: Long) = Calendar.getInstance().apply {
        timeInMillis = day; add(Calendar.DAY_OF_MONTH, 1)
    }.timeInMillis

    private fun local(utcMidnight: Long): Long {
        val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = utcMidnight
        }
        return Calendar.getInstance().apply {
            clear()
            set(
                utc.get(Calendar.YEAR), utc.get(Calendar.MONTH), utc.get(Calendar.DAY_OF_MONTH)
            )
        }.timeInMillis
    }

    const val DAY = 24 * 60 * 60 * 1000L
}
