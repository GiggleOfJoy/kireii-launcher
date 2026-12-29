package kireii.launcher.system

import android.content.Context
import kireii.launcher.L
import kireii.launcher.R
import java.util.Calendar
import org.json.JSONArray
import org.json.JSONObject

/** Calendar entries written in the launcher, kept only on this phone. */
object OwnEvents {

    /** [begin] is local midnight for an entry without a time. */
    class Entry(
        val id: Long, val title: String, val begin: Long, val allDay: Boolean,
        /** Minutes before [begin], see [Reminders]. */
        val remind: Int = Reminders.NONE,
        /** Such as an address; not shown on the home screen. */
        val details: String = "",
        /** One of [REPEATS]; [begin] is the first time. */
        val repeat: Int = 0
    ) {
        val repeats get() = repeat != 0

        private fun time(number: Int): Long = Calendar.getInstance().apply {
            timeInMillis = begin
            // Counted from the first time, so that the 31st comes back after a short month.
            when (repeat) {
                DAILY -> add(Calendar.DAY_OF_MONTH, number)
                WEEKLY -> add(Calendar.DAY_OF_MONTH, 7 * number)
                TWO_WEEKS -> add(Calendar.DAY_OF_MONTH, 14 * number)
                MONTHLY -> add(Calendar.MONTH, number)
                YEARLY -> add(Calendar.YEAR, number)
            }
        }.timeInMillis

        /** The times it begins, from [from] on; there is no last one when it repeats. */
        fun times(from: Long): Sequence<Long> {
            if (!repeats) return sequenceOf(begin).filter { it >= from }
            val longest = CalendarStore.DAY * when (repeat) {
                DAILY -> 1; WEEKLY -> 7; TWO_WEEKS -> 14; MONTHLY -> 31; else -> 366
            }
            val first = ((from - begin) / longest - 1).coerceIn(0, 100_000).toInt()
            return generateSequence(first) { it + 1 }.map { time(it) }.dropWhile { it < from }
        }
    }

    private const val DAILY = 1
    private const val WEEKLY = 2
    private const val TWO_WEEKS = 3
    private const val MONTHLY = 4
    private const val YEARLY = 5
    val REPEATS: List<Pair<Int, Int>> = listOf(
        0 to R.string.e_rep_none, DAILY to R.string.e_rep_day, WEEKLY to R.string.e_rep_week,
        TWO_WEEKS to R.string.e_rep_two, MONTHLY to R.string.e_rep_month, YEARLY to R.string.e_rep_year
    )

    fun repeatLabel(repeat: Int) = "↻ " + L.s(REPEATS.first { it.first == repeat }.second)

    /** The rule for other calendars, or null. */
    fun rule(entry: Entry): String? {
        val c = Calendar.getInstance().apply { timeInMillis = entry.begin }
        val day = c.get(Calendar.DAY_OF_MONTH)
        // The last day of a shorter month, as in the launcher.
        val short = ";BYMONTHDAY=" + (28..day).joinToString(",") + ";BYSETPOS=-1"
        return when (entry.repeat) {
            DAILY -> "FREQ=DAILY"
            WEEKLY -> "FREQ=WEEKLY"
            TWO_WEEKS -> "FREQ=WEEKLY;INTERVAL=2"
            MONTHLY -> "FREQ=MONTHLY" + if (day > 28) short else ""
            YEARLY -> "FREQ=YEARLY" +
                if (day == 29 && c.get(Calendar.MONTH) == Calendar.FEBRUARY) ";BYMONTH=2$short" else ""
            else -> null
        }
    }

    private fun store(context: Context) =
        context.applicationContext.getSharedPreferences("events", Context.MODE_PRIVATE)

    fun list(context: Context): List<Entry> = try {
        val array = JSONArray(store(context).getString("events", "[]"))
        (0 until array.length()).map { array.getJSONObject(it) }.map {
            Entry(
                it.getLong("id"), it.getString("title"), it.getLong("begin"),
                it.getBoolean("allDay"), it.optInt("remind", Reminders.NONE),
                it.optString("details"),
                it.optInt("repeat").let { r -> if (REPEATS.any { (id, _) -> id == r }) r else 0 }
            )
        }.sortedBy { it.begin }
    } catch (_: Exception) {
        emptyList()
    }

    fun find(context: Context, id: Long): Entry? = list(context).firstOrNull { it.id == id }

    /** Saves an entry and returns its id. An empty title changes nothing. */
    fun save(
        context: Context, id: Long, title: String, begin: Long, allDay: Boolean,
        remind: Int = Reminders.NONE, details: String = "",
        repeat: Int = 0
    ): Long {
        if (title.isBlank()) return id
        val entries = list(context)
        val newId = if (id != 0L) id else
            maxOf(System.currentTimeMillis(), (entries.maxOfOrNull { it.id } ?: 0) + 1)
        write(
            context,
            entries.filter { it.id != newId } + 
                Entry(newId, title.trim(), begin, allDay, remind, details.trim(), repeat)
        )
        return newId
    }

    fun delete(context: Context, ids: Set<Long>) =
        write(context, list(context).filter { it.id !in ids })

    private fun write(context: Context, entries: List<Entry>) {
        // What is due by now comes first, so that a new entry can't be late.
        Reminders.check(context)
        val array = JSONArray()
        entries.forEach {
            array.put(
                JSONObject().put("id", it.id).put("title", it.title).put("begin", it.begin)
                    .put("allDay", it.allDay).apply {
                        if (it.remind != Reminders.NONE) put("remind", it.remind)
                        if (it.details.isNotEmpty()) put("details", it.details)
                        if (it.repeats) put("repeat", it.repeat)
                    }
            )
        }
        store(context).edit().putString("events", array.toString()).commit()
        Reminders.check(context)
        FileCopies.update(context)
    }
}
