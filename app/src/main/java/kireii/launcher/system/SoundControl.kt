package kireii.launcher.system

import android.app.Activity
import android.app.ActivityManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Vibrator
import android.provider.Settings
import android.widget.Toast
import kireii.launcher.L
import kireii.launcher.R
import kireii.launcher.ui.Compat
import kireii.launcher.ui.SakuraArt
import kireii.launcher.ui.SymbianUi

/** Loud, vibration or silent, and the volume for phones without volume keys. */
object SoundControl {
    private var shown: Toast? = null

    private fun audio(context: Context): AudioManager? =
        Compat.service(context, Context.AUDIO_SERVICE)

    private fun mode(context: Context) =
        audio(context)?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL

    fun isLoud(context: Context) = mode(context) == AudioManager.RINGER_MODE_NORMAL

    fun label(context: Context): String = L.s(
        when (mode(context)) {
            AudioManager.RINGER_MODE_SILENT -> R.string.m_silent
            AudioManager.RINGER_MODE_VIBRATE -> R.string.m_vibrate
            else -> R.string.m_loud
        }
    )

    /**
     * Android counts silent as Do Not Disturb, which needs its own permission.
     * Phones with little memory don't offer that permission at all.
     */
    private fun silentPossible(context: Context) = silentAllowed(context) || !lowMemory(context)

    private fun lowMemory(context: Context) =
        Compat.service<ActivityManager>(context, Context.ACTIVITY_SERVICE)?.isLowRamDevice == true

    /** Small picture of the current state for the status bar. */
    fun picture(context: Context): Array<String> = when (mode(context)) {
        AudioManager.RINGER_MODE_SILENT -> SakuraArt.ICON_SILENT
        AudioManager.RINGER_MODE_VIBRATE -> SakuraArt.ICON_VIBRATE
        else -> SakuraArt.ICON_LOUD
    }

    /** Loud, vibration, silent where the phone allows it, and loud again. */
    fun next(context: Context) {
        val vibrates = Compat.service<Vibrator>(context, Context.VIBRATOR_SERVICE)
            ?.hasVibrator() != false
        val target = when (mode(context)) {
            AudioManager.RINGER_MODE_NORMAL ->
                if (vibrates) AudioManager.RINGER_MODE_VIBRATE else AudioManager.RINGER_MODE_SILENT
            AudioManager.RINGER_MODE_VIBRATE ->
                if (silentPossible(context)) AudioManager.RINGER_MODE_SILENT
                else AudioManager.RINGER_MODE_NORMAL
            else -> AudioManager.RINGER_MODE_NORMAL
        }
        if (set(context, target)) {
            say(context, label(context))
            return
        }
        // Without the permission the button still changes loud and vibration.
        if (target == AudioManager.RINGER_MODE_SILENT) {
            set(context, AudioManager.RINGER_MODE_NORMAL)
        }
        if (context is Activity && silentPossible(context)) explain(context)
        else say(context, label(context) + " · " + L.s(R.string.m_silent_blocked))
    }

    private fun set(context: Context, mode: Int): Boolean = try {
        val audio = audio(context)
        audio?.ringerMode = mode
        audio?.ringerMode == mode
    } catch (_: SecurityException) {
        false
    }

    fun silentAllowed(context: Context): Boolean = try {
        Compat.service<NotificationManager>(context, Context.NOTIFICATION_SERVICE)
            ?.isNotificationPolicyAccessGranted == true
    } catch (_: Exception) {
        false
    }

    /** Phones with little memory have no screen for it, only the command may work. */
    fun explain(activity: Activity) {
        val command = "adb shell cmd notification allow_dnd " + activity.packageName
        val dialog = SymbianUi.alert(activity)
            .setTitle(L.s(R.string.m_silent_access))
            .setNegativeButton(L.s(R.string.s_annuler), null)
        if (lowMemory(activity)) {
            dialog.setMessage(L.s(R.string.q_silent_command) + "\n\n" + command).show()
            return
        }
        dialog.setMessage(L.s(R.string.m_silent_text) + "\n\n" + command)
            .setPositiveButton(L.s(R.string.w_open)) { _, _ ->
                try {
                    activity.startActivity(
                        Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                    )
                } catch (_: Exception) {
                    say(activity, L.s(R.string.y_cannot_open))
                }
            }
            .show()
    }

    /**
     * One step louder or quieter: the call while there is one, music while it
     * plays, the ringtone on the launcher's own screens, otherwise media.
     */
    fun step(context: Context, louder: Boolean) {
        val audio = audio(context) ?: return
        val stream = when {
            audio.mode == AudioManager.MODE_IN_CALL ||
                audio.mode == AudioManager.MODE_IN_COMMUNICATION -> AudioManager.STREAM_VOICE_CALL
            audio.isMusicActive -> AudioManager.STREAM_MUSIC
            context is Activity || audio.mode == AudioManager.MODE_RINGTONE -> AudioManager.STREAM_RING
            else -> AudioManager.STREAM_MUSIC
        }
        val ring = stream == AudioManager.STREAM_RING
        // Vibration is the quietest step here; silent has its own button.
        if (!(ring && !louder && !isLoud(context))) {
            try {
                audio.adjustStreamVolume(
                    stream, if (louder) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0
                )
            } catch (_: SecurityException) {
                // Leaving silent needs the same permission as entering it.
            }
        }
        if (ring && !isLoud(context)) {
            say(context, label(context))
            return
        }
        val max = audio.getStreamMaxVolume(stream).coerceAtLeast(1)
        val now = audio.getStreamVolume(stream).coerceIn(0, max)
        val bars = Math.round(now * 8f / max)
        val name = L.s(
            when (stream) {
                AudioManager.STREAM_VOICE_CALL -> R.string.m_volume_call
                AudioManager.STREAM_RING -> R.string.m_volume_ring
                else -> R.string.m_volume_media
            }
        )
        say(context, name + "  " + "▮".repeat(bars) + "▯".repeat(8 - bars) + "  $now/$max")
    }

    /** Replaces the message before it, so quick presses don't queue up. */
    private fun say(context: Context, text: String) {
        shown?.cancel()
        shown = Toast.makeText(context.applicationContext, text, Toast.LENGTH_SHORT).also { it.show() }
    }
}
