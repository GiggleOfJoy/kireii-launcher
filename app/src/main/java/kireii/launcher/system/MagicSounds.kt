package kireii.launcher.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.hardware.display.DisplayManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.Display
import kireii.launcher.L
import kireii.launcher.R
import kireii.launcher.prefs.Prefs
import kireii.launcher.ui.Compat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Short chimes for opening and closing the phone, calculated here note by
 * note (no recording is used). Opening rises, closing falls.
 *
 * Android tells apps nothing about the hinge of a flip phone. What it does
 * tell is that the screen went on or off, which opening and closing causes.
 */
object MagicSounds {
    const val OFF = "off"
    val CATALOG: List<Pair<String, Int>> = listOf(
        OFF to R.string.k_sound_off,
        "sparkle" to R.string.k_sound_sparkle,
        "wand" to R.string.k_sound_wand,
        "star" to R.string.k_sound_star,
        "transform" to R.string.k_sound_transform,
        "heart" to R.string.k_sound_heart
    )

    const val RATE = 22050
    private val main = Handler(Looper.getMainLooper())
    /** Ends the sound that is playing. */
    private var stop: (() -> Unit)? = null
    /** Longer files of the user are cut here when they play as a chime. */
    private const val LONGEST_MS = 5000L

    private class Note(val at: Double, val semitone: Int, val length: Double, val volume: Double)

    /** Semitones above C6 of a bright five-note scale. */
    private fun scale(step: Int) = step / 5 * 12 + intArrayOf(0, 2, 4, 7, 9)[step % 5]

    private fun notes(id: String, opening: Boolean): List<Note> {
        fun run(count: Int, gap: Double, length: Double, volume: Double) = List(count) {
            Note(it * gap, scale(if (opening) it else count - 1 - it), length, volume)
        }
        fun phrase(gap: Double, length: Double, vararg tones: Int) =
            (if (opening) tones.toList() else tones.reversed())
                .mapIndexed { i, tone -> Note(i * gap, tone, length, 1.0) }
        return when (id) {
            "wand" -> run(9, 0.025, 0.16, 0.6) +
                Note(0.24, if (opening) 26 else -5, 0.3, 0.8)
            "star" -> phrase(0.09, 0.3, 7, 12, 19)
            "transform" -> phrase(0.055, 0.22, -12, -8, -5, 0, 4, 7)
            "heart" -> phrase(0.1, 0.28, 0, 4, 12)
            // For notifications, see NotificationSounds.
            "n_fairy" -> listOf(
                Note(0.0, 12, 0.3, 0.8), Note(0.05, 19, 0.3, 0.7),
                Note(0.1, 16, 0.3, 0.7), Note(0.15, 24, 0.4, 0.9)
            )
            "n_star" -> listOf(Note(0.0, 7, 0.25, 1.0), Note(0.12, 12, 0.45, 1.0))
            "n_drop" -> listOf(Note(0.0, 19, 0.18, 0.9), Note(0.08, 12, 0.45, 1.0))
            "n_heart" -> listOf(
                Note(0.0, 0, 0.2, 1.0), Note(0.13, 0, 0.2, 0.8), Note(0.28, 7, 0.4, 0.9)
            )
            "n_wink" -> listOf(0, 4, 7, 12, 16).mapIndexed { i, tone ->
                Note(i * 0.028, tone, 0.14, 0.6)
            } + Note(0.17, 24, 0.4, 0.9)
            "n_petal" -> listOf(
                Note(0.0, 16, 0.3, 0.9), Note(0.14, 12, 0.3, 0.9), Note(0.28, 14, 0.45, 0.9)
            )
            "r_blossom" -> tune(
                0.24, 0.7, listOf(4, 7, 9, 12, 9, 7, 4, 2, 0, 4, 7, 9, 12, 14, 12, 9, 7, 9, 12, 16, 14, 12, 9, 12),
                4, listOf(-12, -8, -5, -3, -8, -12)
            )
            "r_moon" -> tune(
                0.27, 0.8, listOf(7, 12, 16, 14, 12, 9, 7, 9, 12, 11, 7, 4, 5, 9, 14, 12, 11, 7, 12, REST, REST, 12),
                3, listOf(-12, -7, -5, -8, -7, -5, -12)
            )
            "r_star" -> (0..2).flatMap { round ->
                listOf(0, 7, 12, 16, 19, 16, 19).mapIndexed { i, tone ->
                    Note(round * 2.0 + i * 0.13, tone + if (round == 1) -3 else 0, 0.6, 0.8)
                } + Note(round * 2.0, -12, 1.0, 0.6)
            }
            "r_magic" -> listOf(0, -3, 5, 7).flatMapIndexed { bar, root ->
                listOf(0, 4, 7, 12, 7, 12).mapIndexed { i, tone ->
                    // The second chord is a minor one.
                    val third = if (bar == 1 && tone == 4) 3 else tone
                    Note(bar * 1.2 + i * 0.16, root + third - 5, 0.6, 0.8)
                } + Note(bar * 1.2, root - 17, 1.1, 0.7)
            } + listOf(7, 12, 16, 19, 24).mapIndexed { i, tone -> Note(4.8 + i * 0.09, tone, 0.9, 0.8) }
            "r_dew" -> tune(
                0.42, 1.1, listOf(12, REST, 7, 9, REST, 4, 7, REST, 14, 12, REST, 7, 9, REST, 12),
                5, listOf(-12, -5, -8)
            )
            else -> run(7, 0.045, 0.22, 0.8)
        }
    }

    private const val REST = Int.MIN_VALUE

    /** A melody with a low note at the start of every [bar] tones. */
    private fun tune(gap: Double, length: Double, tones: List<Int>, bar: Int, low: List<Int>) =
        tones.mapIndexedNotNull { i, tone ->
            if (tone == REST) null else Note(i * gap, tone, length, 0.9)
        } + low.mapIndexed { i, tone -> Note(i * bar * gap, tone, length * 1.6, 0.6) }

    /** Ends what is playing, for example when its screen is left. */
    fun hush() { stop?.invoke() }

    /** One channel of 16-bit samples. */
    fun render(id: String, opening: Boolean): ShortArray {
        val notes = notes(id, opening)
        val end = notes.maxOf { it.at + it.length }
        val mix = DoubleArray((end * RATE).toInt() + 1)
        for (note in notes) {
            val step = 2 * Math.PI * 1046.5 * Math.pow(2.0, note.semitone / 12.0) / RATE
            val from = (note.at * RATE).toInt()
            val count = (note.length * RATE).toInt()
            for (i in 0 until count) {
                val t = i.toDouble() / count
                // Soft start, bell-like decay that reaches zero at the end.
                val envelope = minOf(1.0, i / 90.0) * Math.exp(-4.5 * t) * (1 - t)
                val wave = Math.sin(step * i) + 0.35 * Math.sin(2 * step * i) * (1 - t) +
                    0.15 * Math.sin(3.01 * step * i) * Math.exp(-8 * t)
                if (from + i < mix.size) mix[from + i] += wave * envelope * note.volume
            }
        }
        val peak = mix.maxOf { Math.abs(it) }.coerceAtLeast(0.001)
        return ShortArray(mix.size) { (mix[it] / peak * 0.6 * Short.MAX_VALUE).toInt().toShort() }
    }

    private val rendered = HashMap<String, ShortArray>()

    fun samples(id: String, opening: Boolean): ShortArray = synchronized(rendered) {
        rendered.getOrPut("$id $opening") { render(id, opening) }
    }

    /** Calculated ahead of time, so that a chime starts at once. */
    private fun prepare(context: Context) {
        val prefs = Prefs(context)
        val wanted = listOf(prefs.openSound to true, prefs.closeSound to false)
            .filter { it.first != OFF && !SoundFiles.isFile(it.first) }
        if (wanted.isEmpty()) return
        Thread { wanted.forEach { samples(it.first, it.second) } }.start()
    }

    /** Decibels below the loudest for a level from 1 to 10. */
    private fun decibels(level: Int) = -4.6f * (10 - level.coerceIn(1, 10))

    /**
     * Which volume to play on, and how much to turn it down there. The loudest
     * one is taken, so the chosen loudness changes as little as possible with
     * the ringtone or media volume; it can never be louder than that volume.
     */
    private fun output(context: Context, level: Int): Pair<Int, Float> {
        val audio: AudioManager? = Compat.service(context, Context.AUDIO_SERVICE)
        val wanted = decibels(level)
        val loudest = listOf(
            AudioManager.STREAM_NOTIFICATION to AudioAttributes.USAGE_NOTIFICATION_EVENT,
            AudioManager.STREAM_RING to AudioAttributes.USAGE_NOTIFICATION_RINGTONE,
            AudioManager.STREAM_MUSIC to AudioAttributes.USAGE_MEDIA
        ).map { it.second to decibels(audio, it.first) }.maxByOrNull { it.second }!!
        val down = (wanted - loudest.second).coerceAtMost(0f)
        return loudest.first to Math.pow(10.0, down / 20.0).toFloat()
    }

    /** On the phone's volume for notifications, turned down by [level] there. */
    private fun asNotification(level: Int) = AudioAttributes.USAGE_NOTIFICATION_EVENT to
        Math.pow(10.0, -2.0 * (10 - level.coerceIn(1, 10)) / 20).toFloat()

    private fun decibels(audio: AudioManager?, stream: Int): Float {
        val now = audio?.getStreamVolume(stream) ?: 0
        if (audio == null || now <= 0) return SILENCE
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                return audio.getStreamVolumeDb(stream, now, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
                    .coerceIn(SILENCE, 0f)
            } catch (_: Exception) {
                // Estimated below.
            }
        }
        return -40f * (1f - now.toFloat() / audio.getStreamMaxVolume(stream).coerceAtLeast(1))
    }

    private const val SILENCE = -100f

    /** Plays a sound as loud as chosen for [sound], one of [Prefs.SOUND_OPEN] and so on. */
    fun play(
        context: Context, id: String, opening: Boolean,
        sound: String = if (opening) Prefs.SOUND_OPEN else Prefs.SOUND_CLOSE
    ) {
        val level = Prefs(context).soundLevel(sound)
        val reminder = sound != Prefs.SOUND_OPEN && sound != Prefs.SOUND_CLOSE
        if (id == OFF) return
        val app = context.applicationContext
        // Closing lets the processor sleep before the first note otherwise.
        val awake = try {
            Compat.service<PowerManager>(app, Context.POWER_SERVICE)
                ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "kireii:chime")
                ?.apply { setReferenceCounted(false); acquire(LONGEST_MS + 3000L) }
        } catch (_: Exception) {
            null
        }
        Thread {
            var next: AudioTrack? = null
            if (SoundFiles.isFile(id)) {
                playFile(app, id, opening, awake, reminder, level)
                return@Thread
            }
            try {
                val samples = samples(id, opening)
                val (usage, gain) = if (reminder) asNotification(level) else output(app, level)
                next = AudioTrack(
                    AudioAttributes.Builder().setUsage(usage)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
                    AudioFormat.Builder().setSampleRate(RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
                    samples.size * 2, AudioTrack.MODE_STATIC, AudioManager.AUDIO_SESSION_ID_GENERATE
                )
                next.write(samples, 0, samples.size)
                next.setVolume(gain)
                val ready: AudioTrack = next
                main.post {
                    start({ ready.play() }, { ready.release() }, samples.size * 1000L / RATE + 500L, awake)
                }
            } catch (e: Exception) {
                // No sound is better than a crash of the home screen.
                note(app, opening, L.s(R.string.m_check_failed) + " (" + e.javaClass.simpleName + ")")
                release(next)
                letSleep(awake)
            }
        }.start()
    }

    private fun playFile(
        context: Context, id: String, opening: Boolean, awake: PowerManager.WakeLock?,
        reminder: Boolean, level: Int
    ) {
        val player = MediaPlayer()
        try {
            val (usage, gain) = if (reminder) asNotification(level) else output(context, level)
            player.setAudioAttributes(
                AudioAttributes.Builder().setUsage(usage)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
            )
            player.setDataSource(SoundFiles.file(context, id).path)
            player.prepare()
            player.setVolume(gain, gain)
            val length = player.duration.toLong().coerceIn(0L, LONGEST_MS)
            main.post { start({ player.start() }, { player.release() }, length + 300L, awake) }
        } catch (e: Exception) {
            note(context, opening, L.s(R.string.m_check_failed) + " (" + e.javaClass.simpleName + ")")
            try { player.release() } catch (_: Exception) {}
            letSleep(awake)
        }
    }

    private fun start(
        play: () -> Unit, release: () -> Unit, length: Long, awake: PowerManager.WakeLock?
    ) {
        stop?.invoke()
        lateinit var end: () -> Unit
        end = {
            if (stop === end) stop = null
            try { release() } catch (_: Exception) {}
            letSleep(awake)
        }
        stop = end
        try { play() } catch (_: Exception) {}
        main.postDelayed({ if (stop === end) end() }, length)
    }

    private fun letSleep(lock: PowerManager.WakeLock?) {
        try { if (lock?.isHeld == true) lock.release() } catch (_: Exception) {}
    }

    private fun release(old: AudioTrack?) {
        try { old?.release() } catch (_: Exception) {}
    }

    /** Why a chime stays quiet now; null when it may play. */
    fun obstacle(context: Context): Int? {
        val audio: AudioManager = Compat.service(context, Context.AUDIO_SERVICE)
            ?: return R.string.m_check_failed
        return when {
            audio.ringerMode == AudioManager.RINGER_MODE_SILENT -> R.string.m_silent
            audio.ringerMode == AudioManager.RINGER_MODE_VIBRATE &&
                !Prefs(context).chimeOnVibrate -> R.string.m_vibrate
            // On vibrate only the media volume is left to play on.
            audio.ringerMode == AudioManager.RINGER_MODE_VIBRATE &&
                audio.getStreamVolume(AudioManager.STREAM_MUSIC) == 0 -> R.string.b_media_zero
            audio.mode != AudioManager.MODE_NORMAL -> R.string.m_check_call
            audio.isMusicActive -> R.string.m_check_music
            else -> null
        }
    }

    /** Silent mode, calls and music stay undisturbed. */
    fun allowed(context: Context): Boolean = obstacle(context) == null

    // ---- Opened or closed ----

    private var wasOn: Boolean? = null

    /** The same change is reported twice, by the broadcast and by the display. */
    fun screen(context: Context, on: Boolean) {
        if (wasOn == on) return
        wasOn = on
        Vibes.now(context, Vibes.FLIP)
        val prefs = Prefs(context)
        val id = if (on) prefs.openSound else prefs.closeSound
        if (id == OFF) return
        val obstacle = obstacle(context)
        note(
            context, on, if (obstacle == null) L.s(R.string.m_check_played)
            else L.s(R.string.m_check_quiet, L.s(obstacle))
        )
        if (obstacle == null) play(context, id, on)
    }

    private fun store(context: Context) =
        context.getSharedPreferences("chimes", Context.MODE_PRIVATE)

    private fun note(context: Context, opening: Boolean, text: String) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(Date())
        store(context).edit().putString(if (opening) "open" else "close", "$time  $text").apply()
    }

    /** What happened last, for the sound check in the settings. */
    fun report(context: Context): String {
        val audio: AudioManager? = Compat.service(context, Context.AUDIO_SERVICE)
        fun last(key: String) = store(context).getString(key, null) ?: L.s(R.string.m_check_never)
        fun volume(stream: Int) =
            audio?.let { "${it.getStreamVolume(stream)}/${it.getStreamMaxVolume(stream)}" } ?: "?"
        return L.s(R.string.k_open_sound) + ":\n" + last("open") + "\n\n" +
            L.s(R.string.k_close_sound) + ":\n" + last("close") + "\n\n" +
            SoundControl.label(context) + "\n" +
            L.s(R.string.m_volume_ring) + " " + volume(AudioManager.STREAM_RING) + "\n" +
            L.s(R.string.m_volume_notification) + " " + volume(AudioManager.STREAM_NOTIFICATION) + "\n" +
            L.s(R.string.m_volume_media) + " " + volume(AudioManager.STREAM_MUSIC)
    }

    /** Must be registered while the app runs: Android sends these to no one else. */
    fun listen(context: Context) {
        prepare(context)
        context.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                screen(context, intent.action == Intent.ACTION_SCREEN_ON)
            }
        }, IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF) })
        // A phone may turn its main display off when it is closed and still
        // count as awake, for example because of a second display outside.
        val displays: DisplayManager = Compat.service(context, Context.DISPLAY_SERVICE) ?: return
        fun main() = displays.getDisplay(Display.DEFAULT_DISPLAY)?.state
        wasOn = main() == Display.STATE_ON
        displays.registerDisplayListener(object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(id: Int) {}
            override fun onDisplayRemoved(id: Int) {}
            override fun onDisplayChanged(id: Int) {
                if (id != Display.DEFAULT_DISPLAY) return
                when (main()) {
                    Display.STATE_ON -> screen(context, true)
                    Display.STATE_OFF -> screen(context, false)
                }
            }
        }, main)
    }
}
