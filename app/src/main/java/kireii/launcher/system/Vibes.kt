package kireii.launcher.system

import android.app.Notification
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kireii.launcher.R
import kireii.launcher.music.MediaNotificationListener
import kireii.launcher.prefs.Prefs
import kireii.launcher.ui.Compat

/**
 * Gentle vibrations of the launcher's own. Android has one vibration for the
 * notifications of all apps and lets no app change it. A computer can switch it
 * off once ([command]); from then on the launcher vibrates instead.
 */
object Vibes {
    const val OFF = "off"
    val CATALOG: List<Pair<String, Int>> = listOf(
        OFF to R.string.k_sound_off,
        "tick" to R.string.e_v_tick,
        "taps" to R.string.e_v_taps,
        "petals" to R.string.e_v_petals,
        "heart" to R.string.e_v_heart,
        "wave" to R.string.e_v_wave,
        "strong" to R.string.e_v_strong
    )

    /** Pause, vibration, pause and so on, in milliseconds. */
    private val PATTERNS = mapOf(
        "tick" to longArrayOf(0, 35),
        "taps" to longArrayOf(0, 35, 110, 35),
        "petals" to longArrayOf(0, 25, 90, 25, 90, 25),
        "heart" to longArrayOf(0, 40, 90, 70),
        "wave" to longArrayOf(0, 20, 60, 40, 60, 80),
        "strong" to longArrayOf(0, 300, 200, 300)
    )

    const val NOTIFY = "notify"
    const val FLIP = "flip"
    const val REMIND = "remind"

    private const val PHONE_SETTING = "notification_vibration_intensity"

    /** Switches the phone's own vibration for notifications off, or on again. */
    fun command(off: Boolean) = if (off) "adb shell settings put system $PHONE_SETTING 0"
        else "adb shell settings delete system $PHONE_SETTING"

    /** The phone itself doesn't vibrate for notifications any more. */
    fun phoneIsOff(context: Context): Boolean = try {
        Settings.System.getInt(context.contentResolver, PHONE_SETTING, -1) == 0
    } catch (_: Exception) {
        false
    }

    fun play(context: Context, id: String) {
        val pattern = PATTERNS[id] ?: return
        try {
            // As an alarm: other kinds follow the setting that is switched off,
            // or are ignored while the launcher is in the background.
            Compat.service<Vibrator>(context, Context.VIBRATOR_SERVICE)?.vibrate(
                VibrationEffect.createWaveform(pattern, -1),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
            )
        } catch (_: Exception) {
            // A phone that can't vibrate.
        }
    }

    /** The vibration chosen for [kind] in the present mode; none on silent or in a call. */
    fun now(context: Context, kind: String) {
        val audio: AudioManager = Compat.service(context, Context.AUDIO_SERVICE) ?: return
        if (audio.mode != AudioManager.MODE_NORMAL) return
        val loud = when (audio.ringerMode) {
            AudioManager.RINGER_MODE_NORMAL -> true
            AudioManager.RINGER_MODE_VIBRATE -> false
            else -> return
        }
        play(context, Prefs(context).vibe(kind, loud))
    }

    // ---- New notifications ----

    private val seen = object : LinkedHashMap<String, Int>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Int>?) = size > 200
    }
    private const val PAUSE = 1500L
    private var last = -PAUSE

    private fun words(n: Notification) = listOf(
        n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
        n.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
    ).hashCode()

    private fun quiet(n: Notification) =
        n.flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE) != 0 ||
            n.category in setOf(
                Notification.CATEGORY_CALL, Notification.CATEGORY_TRANSPORT,
                Notification.CATEGORY_SERVICE, Notification.CATEGORY_PROGRESS
            )

    /** What was there before the launcher started is not new. */
    @Synchronized
    fun known(all: List<StatusBarNotification>) = all.forEach { seen[it.key] = words(it.notification) }

    /** From the notification access. Follows what Android itself would vibrate for. */
    @Synchronized
    fun posted(service: NotificationListenerService, sbn: StatusBarNotification) {
        val n = sbn.notification
        val before = seen.put(sbn.key, words(n))
        if (sbn.packageName == service.packageName || quiet(n)) return
        if (before != null &&
            (n.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0 || before == words(n))
        ) return
        val ranking = NotificationListenerService.Ranking()
        val ranked = try {
            service.currentRanking?.getRanking(sbn.key, ranking) == true
        } catch (_: Exception) {
            false
        }
        if (ranked) {
            if (ranking.importance < android.app.NotificationManager.IMPORTANCE_DEFAULT) return
            if (!ranking.matchesInterruptionFilter()) return
            val channel = ranking.channel
            if (channel != null && channel.sound == null && !channel.shouldVibrate()) return
        }
        buzz(service)
    }

    @Synchronized
    fun removed(key: String) { seen.remove(key) }

    /** From the helper, on phones without notification access. */
    @Synchronized
    fun announced(context: Context, n: Notification) {
        if (MediaNotificationListener.instance == null && !quiet(n)) buzz(context)
    }

    private fun buzz(context: Context) {
        // Otherwise both would vibrate.
        if (!phoneIsOff(context)) return
        val now = SystemClock.elapsedRealtime()
        if (now - last < PAUSE) return
        last = now
        now(context, NOTIFY)
    }
}
