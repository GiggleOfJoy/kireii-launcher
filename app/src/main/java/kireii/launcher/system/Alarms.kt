package kireii.launcher.system

import android.app.AlarmManager
import android.content.Context
import kireii.launcher.ui.Compat
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Times of the alarms set in clock apps. Android tells apps only the next one.
 * The others are in the phone's own report on alarms, which the launcher may
 * read after two permissions were given over ADB (DUMP, PACKAGE_USAGE_STATS).
 */
object Alarms {
    private val ENTRY = Regex("Alarm clock:\\s+triggerTime=(\\d{4}-\\d\\d-\\d\\d \\d\\d:\\d\\d:\\d\\d)")

    fun next(context: Context): Long? = try {
        Compat.service<AlarmManager>(context, Context.ALARM_SERVICE)?.nextAlarmClock?.triggerTime
    } catch (_: Exception) {
        null
    }

    fun canReadAll(context: Context) =
        Compat.hasPermission(context, "android.permission.DUMP") &&
            Compat.hasPermission(context, "android.permission.PACKAGE_USAGE_STATS")

    /** Slow: not for the main thread. The soonest first; empty without the permissions. */
    fun all(context: Context): List<Long> {
        if (next(context) == null || !canReadAll(context)) return emptyList()
        var process: Process? = null
        return try {
            process = ProcessBuilder("dumpsys", "-t", "5", "alarm").redirectErrorStream(true).start()
            val text = process.inputStream.bufferedReader().use { it.readText() }
            process.waitFor(1, TimeUnit.SECONDS)
            parse(text, System.currentTimeMillis())
        } catch (_: Exception) {
            emptyList()
        } finally {
            process?.destroy()
        }
    }

    fun parse(report: String, now: Long): List<Long> {
        val format = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        return ENTRY.findAll(report).mapNotNull {
            try { format.parse(it.groupValues[1])?.time } catch (_: Exception) { null }
        }.filter { it > now }.map { it / 60000L * 60000L }.distinct().sorted().toList()
    }
}
