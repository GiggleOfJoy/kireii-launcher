package kireii.launcher.system

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import kireii.launcher.L
import kireii.launcher.R
import kireii.launcher.prefs.Prefs
import kireii.launcher.ui.Compat
import kireii.launcher.ui.EntryEditActivity
import java.text.SimpleDateFormat
import java.util.Date

/**
 * Reminders of the calendar entries. Android is only asked to wake the
 * launcher for the next one; that sets the one after it.
 */
object Reminders {
    const val NONE = Int.MIN_VALUE

    /** Minutes before the start; an entry for the whole day starts at midnight. */
    val TIMED: List<Pair<Int, Int>> = listOf(
        NONE to R.string.b_r_none, 0 to R.string.b_r_start, 10 to R.string.b_r_10,
        30 to R.string.b_r_30, 60 to R.string.b_r_60, 1440 to R.string.b_r_day
    )
    val ALL_DAY: List<Pair<Int, Int>> = listOf(
        NONE to R.string.b_r_none, -540 to R.string.b_r_morning, 360 to R.string.b_r_evening
    )

    /** A phone that was off for longer doesn't bring up old reminders. */
    private const val LATE = 12 * 60 * 60 * 1000L
    private const val CHANNEL = "reminder"

    /** When it begins the first time that its reminder comes after [moment]. */
    private fun next(entry: OwnEvents.Entry, moment: Long): Long? =
        if (entry.remind == NONE) null
        else entry.times(moment + 1 + entry.remind * 60_000L).firstOrNull()

    private fun store(context: Context) =
        context.getSharedPreferences("reminders", Context.MODE_PRIVATE)

    /** Shows what has become due since the last time, and sets the next alarm. */
    @Synchronized
    fun check(context: Context) {
        val now = System.currentTimeMillis()
        val since = store(context).getLong("checked", now).coerceIn(now - LATE, now)
        store(context).edit().putLong("checked", now).commit()
        val entries = OwnEvents.list(context)
        entries.forEach { entry ->
            val begin = next(entry, since) ?: return@forEach
            if (begin - entry.remind * 60_000L <= now) show(context, entry, begin)
        }
        schedule(context, entries, now)
    }

    private fun schedule(context: Context, entries: List<OwnEvents.Entry>, now: Long) {
        val alarms: AlarmManager = Compat.service(context, Context.ALARM_SERVICE) ?: return
        val intent = PendingIntent.getBroadcast(
            context, 0, Intent(context, ReminderReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val next = entries.mapNotNull { e -> next(e, now)?.let { it - e.remind * 60_000L } }.minOrNull()
        try {
            if (next == null) alarms.cancel(intent)
            else alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, intent)
        } catch (_: SecurityException) {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next!!, intent)
        }
    }

    /** False when the phone doesn't let the launcher show notifications. */
    fun allowed(context: Context): Boolean {
        val manager: NotificationManager =
            Compat.service(context, Context.NOTIFICATION_SERVICE) ?: return false
        channel(manager)
        return manager.areNotificationsEnabled()
    }

    private fun channel(manager: NotificationManager) {
        // Up to V1.7 the phone vibrated for it.
        manager.deleteNotificationChannel("reminders")
        manager.createNotificationChannel(
        NotificationChannel(
            CHANNEL, L.s(R.string.b_reminders), NotificationManager.IMPORTANCE_HIGH
        ).apply {
            // The launcher plays the chosen sound itself, so that it can change.
            setSound(null, null)
            enableVibration(false)
        }
    )
    }

    private fun show(context: Context, entry: OwnEvents.Entry, begin: Long) {
        val manager: NotificationManager =
            Compat.service(context, Context.NOTIFICATION_SERVICE) ?: return
        channel(manager)
        val pattern = if (entry.allDay) "EEE d MMM"
            else if (Prefs(context).clock24) "EEE d MMM, HH:mm" else "EEE d MMM, h:mm a"
        val open = PendingIntent.getActivity(
            context, (entry.id % Int.MAX_VALUE).toInt(),
            Intent(context, EntryEditActivity::class.java)
                .putExtra(EntryEditActivity.EXTRA_ID, entry.id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        try {
            manager.notify(
                "reminder", (entry.id % Int.MAX_VALUE).toInt(),
                Notification.Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.ic_reminder)
                    .setContentTitle(entry.title)
                    .setContentText(SimpleDateFormat(pattern, L.locale()).format(Date(begin)))
                    .setCategory(Notification.CATEGORY_REMINDER)
                    .setContentIntent(open).setAutoCancel(true).setShowWhen(true)
                    .build()
            )
        } catch (_: Exception) {
            // The sound below still reminds.
        }
        val audio: AudioManager? = Compat.service(context, Context.AUDIO_SERVICE)
        if (audio?.ringerMode == AudioManager.RINGER_MODE_NORMAL) {
            MagicSounds.play(context, Prefs(context).reminderSound, true, Prefs.SOUND_REMINDER)
        }
        Vibes.now(context, Vibes.REMIND)
    }
}

/** The alarm, a restart of the phone, or a changed clock. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) =
        Reminders.check(context.applicationContext)
}
