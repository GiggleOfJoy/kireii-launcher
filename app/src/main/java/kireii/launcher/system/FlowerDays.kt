package kireii.launcher.system

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Days marked with a flower in the calendar, kept only on this phone. */
object FlowerDays {
    private fun store(context: Context) =
        context.applicationContext.getSharedPreferences("flowers", Context.MODE_PRIVATE)

    private fun key(day: Long) = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date(day))

    private fun all(context: Context): Set<String> =
        store(context).getStringSet("days", null).orEmpty()

    /** Midnight of every marked day, oldest first. */
    fun list(context: Context): List<Long> = all(context).sorted().mapNotNull {
        try { SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(it)?.time } catch (_: Exception) { null }
    }

    fun has(context: Context, day: Long) = key(day) in all(context)

    fun toggle(context: Context, day: Long) {
        val days = all(context)
        val key = key(day)
        save(context, if (key in days) days - key else days + key)
    }

    private fun save(context: Context, days: Set<String>) {
        store(context).edit().putStringSet("days", days).commit()
        FileCopies.update(context)
    }

    private fun shift(day: Long, days: Int) = Calendar.getInstance().apply {
        timeInMillis = day
        add(Calendar.DAY_OF_MONTH, days)
    }.timeInMillis

    /** The marked days without a gap around [day], oldest first. */
    private fun run(days: Set<String>, day: Long): List<Long> {
        if (key(day) !in days) return emptyList()
        var first = day
        while (key(shift(first, -1)) in days) first = shift(first, -1)
        return generateSequence(first) { shift(it, 1) }.takeWhile { key(it) in days }.toList()
    }

    /**
     * How strong the flower of each marked day is: 1 on the first day, a little
     * less every day, and [LIGHTEST] on the last one, but never before day 4.
     */
    fun strengths(context: Context): (Long) -> Float? {
        val days = all(context)
        return { day ->
            val run = run(days, day)
            if (run.isEmpty()) null else {
                val step = (1f - LIGHTEST) / (maxOf(run.size, 4) - 1)
                1f - step * run.indexOfFirst { key(it) == key(day) }
            }
        }
    }

    fun length(context: Context, day: Long): Int = run(all(context), day).size

    /** Last marked day before [day], if it is close enough to belong to it. */
    private fun start(context: Context, day: Long): Long? {
        val days = all(context)
        if (key(day) in days) return null
        return (1..LONGEST).map { shift(day, -it) }.firstOrNull { key(it) in days }
    }

    /** There are unmarked days between the last flower and [day]. */
    fun canFill(context: Context, day: Long): Boolean =
        start(context, day)?.let { key(it) != key(shift(day, -1)) } ?: false

    /** Marks every day from the last flower up to [day]. */
    fun fill(context: Context, day: Long) {
        val from = start(context, day) ?: return
        save(context, all(context) + generateSequence(from) { shift(it, 1) }
            .takeWhile { it <= day }.map { key(it) })
    }

    /** Removes the flower of [day] and those next to it. */
    fun clear(context: Context, day: Long) =
        run(all(context), day).map { key(it) }.let { save(context, all(context) - it.toSet()) }

    private const val LIGHTEST = 0.15f
    private const val LONGEST = 10
}
