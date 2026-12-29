package kireii.launcher.system

import android.content.ContentValues
import android.content.Context
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import kireii.launcher.R
import kireii.launcher.prefs.Prefs
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

/**
 * Melodies of the launcher as a sound of the phone. They are saved among the
 * phone's own sounds, so other apps can pick them too.
 */
abstract class PhoneSound(
    private val type: Int, private val storeName: String, private val level: String,
    private val folder: String, private val flag: String,
    /** Save every melody at once, not only the chosen one. */
    private val all: Boolean
) {
    abstract val CATALOG: List<Pair<String, Int>>
    /** The same names in every language: they are names of files. */
    protected abstract val FILES: Map<String, String>
    protected abstract fun chosen(context: Context): String
    protected abstract fun remember(context: Context, id: String)
    val PHONE = "phone"

    private fun store(context: Context) =
        context.getSharedPreferences(storeName, Context.MODE_PRIVATE)

    private fun now(context: Context): Uri? = try {
        RingtoneManager.getActualDefaultRingtoneUri(context, type)
    } catch (_: Exception) {
        null
    }

    /** The chosen sound, or [PHONE] when another one was set outside the launcher. */
    fun current(context: Context): String {
        val id = chosen(context)
        val uri = store(context).getString(id, null) ?: return PHONE
        return if (now(context)?.toString() == uri) id else PHONE
    }

    /** Throws when the phone refuses. */
    fun choose(context: Context, id: String) {
        val store = store(context)
        if (current(context) == PHONE) {
            store.edit().putString("before", now(context)?.toString() ?: "").apply()
        }
        val uri = if (id == PHONE) {
            store.getString("before", null)?.let { if (it.isEmpty()) null else Uri.parse(it) }
        } else {
            // All melodies at once, so that they are there for other apps too.
            if (all) for ((each, _) in CATALOG) if (each != id) try { saved(context, each) } catch (_: Exception) {}
            saved(context, id)
        }
        RingtoneManager.setActualDefaultRingtoneUri(context, type, uri)
        remember(context, id)
    }

    private fun exists(context: Context, uri: Uri): Boolean = try {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false
    } catch (_: Exception) {
        false
    }

    /** The sound among the phone's notification sounds; written the first time. */
    private fun saved(context: Context, id: String): Uri {
        val own = SoundFiles.isFile(id)
        val loud = Prefs(context).soundLevel(level)
        store(context).getString(id, null)?.let(Uri::parse)?.takeIf { exists(context, it) }?.let {
            // Up to V1.5 they were written as loud as level 8 is now.
            if (!own && store(context).getInt("$id level", 8) != loud) {
                (context.contentResolver.openOutputStream(it, "wt") ?: throw IOException("open"))
                    .use { out -> out.write(melody(id, loud)) }
                store(context).edit().putInt("$id level", loud).apply()
            }
            return it
        }
        val source = SoundFiles.file(context, id)
        val name = NotificationSounds.START + if (own) source.name else FILES.getValue(id) + ".wav"
        val bytes = if (own) source.readBytes() else melody(id, loud)
        val uri = write(context, name, kindOf(name), bytes)
        store(context).edit().putString(id, uri.toString()).putInt("$id level", loud).apply()
        return uri
    }

    /** The phone plays its sound by itself, so the loudness is part of the file. */
    private fun melody(id: String, loud: Int): ByteArray {
        val factor = Math.pow(10.0, 2.0 * (loud - 8) / 20)
        val samples = MagicSounds.samples(id, true)
        return NotificationSounds.wav(ShortArray(samples.size) {
            (samples[it] * factor).toInt().coerceIn(-32767, 32767).toShort()
        })
    }

    /** Writes the chosen melody again as loud as chosen now. */
    fun relevel(context: Context) {
        val id = current(context)
        if (id == PHONE || SoundFiles.isFile(id)) return
        // Another address when the old file was gone.
        val uri = saved(context, id)
        if (uri != now(context)) {
            RingtoneManager.setActualDefaultRingtoneUri(context, type, uri)
        }
    }

    private fun kindOf(name: String) = when (name.substringAfterLast('.').lowercase()) {
        "wav" -> "audio/x-wav"
        "ogg", "oga", "opus" -> "audio/ogg"
        "m4a", "3gp" -> "audio/mp4"
        "aac" -> "audio/aac"
        "flac" -> "audio/flac"
        "mid" -> "audio/midi"
        else -> "audio/mpeg"
    }

    @Suppress("DEPRECATION")
    private fun write(context: Context, name: String, type: String, bytes: ByteArray): Uri {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.TITLE, name.substringBeforeLast('.'))
            put(MediaStore.MediaColumns.MIME_TYPE, type)
            put(flag, true)
            put(MediaStore.Audio.Media.IS_MUSIC, false)
        }
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= 29) {
            values.put(
                MediaStore.MediaColumns.RELATIVE_PATH, folder
            )
            val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("insert")
            try {
                (resolver.openOutputStream(uri) ?: throw IOException("open")).use { it.write(bytes) }
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
            return uri
        }
        val target = Environment.getExternalStoragePublicDirectory(folder)
        val file = File(target.apply { mkdirs() }, name)
        file.writeBytes(bytes)
        values.put(MediaStore.MediaColumns.DATA, file.path)
        val table = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        resolver.delete(table, MediaStore.MediaColumns.DATA + " = ?", arrayOf(file.path))
        return resolver.insert(table, values) ?: throw IOException("insert")
    }
}

/** Short melodies for notifications. */
object NotificationSounds : PhoneSound(
    RingtoneManager.TYPE_NOTIFICATION, "notification_sounds", Prefs.SOUND_NOTIFICATION,
    Environment.DIRECTORY_NOTIFICATIONS, MediaStore.Audio.Media.IS_NOTIFICATION, true
) {
    override val CATALOG: List<Pair<String, Int>> = listOf(
        "n_fairy" to R.string.b_n_fairy,
        "n_star" to R.string.b_n_star,
        "n_drop" to R.string.b_n_drop,
        "n_heart" to R.string.b_n_heart,
        "n_wink" to R.string.b_n_wink,
        "n_petal" to R.string.b_n_petal
    )
    override val FILES = mapOf(
        "n_fairy" to "Fairy dust", "n_star" to "Little star", "n_drop" to "Crystal drop",
        "n_heart" to "Heart beat", "n_wink" to "Magic wink", "n_petal" to "Petal"
    )
    const val START = "Kireii - "

    fun isOurs(name: String) = name.startsWith(START)
    override fun chosen(context: Context) = Prefs(context).notificationSound
    override fun remember(context: Context, id: String) { Prefs(context).notificationSound = id }

    /** One channel of 16-bit samples as a file every player reads. */
    fun wav(samples: ShortArray): ByteArray {
        val out = ByteArrayOutputStream()
        fun number(value: Int, bytes: Int) = repeat(bytes) { out.write(value shr (8 * it) and 255) }
        fun word(text: String) = out.write(text.toByteArray(Charsets.US_ASCII))
        word("RIFF"); number(36 + samples.size * 2, 4); word("WAVEfmt ")
        number(16, 4); number(1, 2); number(1, 2)
        number(MagicSounds.RATE, 4); number(MagicSounds.RATE * 2, 4); number(2, 2); number(16, 2)
        word("data"); number(samples.size * 2, 4)
        samples.forEach { number(it.toInt(), 2) }
        return out.toByteArray()
    }
}

/** Longer melodies for calls. */
object Ringtones : PhoneSound(
    RingtoneManager.TYPE_RINGTONE, "ringtones", Prefs.SOUND_RINGTONE,
    Environment.DIRECTORY_RINGTONES, MediaStore.Audio.Media.IS_RINGTONE, false
) {
    override val CATALOG: List<Pair<String, Int>> = listOf(
        "r_blossom" to R.string.e_r_blossom,
        "r_moon" to R.string.e_r_moon,
        "r_star" to R.string.e_r_star,
        "r_magic" to R.string.e_r_magic,
        "r_dew" to R.string.e_r_dew
    )
    override val FILES = mapOf(
        "r_blossom" to "Blossom path", "r_moon" to "Moon waltz", "r_star" to "Starlight call",
        "r_magic" to "Magical awakening", "r_dew" to "Dewdrops"
    )
    override fun chosen(context: Context) = Prefs(context).ringtone
    override fun remember(context: Context, id: String) { Prefs(context).ringtone = id }

    /** Android's own setting; newer versions keep it elsewhere. */
    fun vibratesToo(context: Context): Boolean = try {
        Settings.System.getInt(context.contentResolver, Settings.System.VIBRATE_WHEN_RINGING, 0) == 1
    } catch (_: Exception) {
        false
    }

    fun setVibratesToo(context: Context, on: Boolean): Boolean = try {
        Settings.System.putInt(
            context.contentResolver, Settings.System.VIBRATE_WHEN_RINGING, if (on) 1 else 0
        )
    } catch (_: Exception) {
        false
    }
}
