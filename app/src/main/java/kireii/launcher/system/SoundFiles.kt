package kireii.launcher.system

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import kireii.launcher.L
import kireii.launcher.R
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/** Sound files the user added. The launcher keeps its own copy of each. */
object SoundFiles {
    private const val PREFIX = "file:"
    private const val MAX_BYTES = 10L * 1024 * 1024
    private const val MAX_SECONDS = 30
    private val ENDINGS = setOf("mp3", "ogg", "oga", "wav", "m4a", "aac", "flac", "opus", "3gp", "mid")

    private fun folder(context: Context) = File(context.filesDir, "sounds")

    /** Where files can be put from a computer. */
    fun shared() = File(FileCopies.folder(), "Sounds")

    fun isFile(id: String) = id.startsWith(PREFIX)
    fun file(context: Context, id: String) =
        File(folder(context), File(id.removePrefix(PREFIX)).name)
    fun name(id: String): String = File(id.removePrefix(PREFIX)).nameWithoutExtension

    fun list(context: Context): List<String> =
        folder(context).listFiles().orEmpty().sortedBy { it.name.lowercase() }.map { PREFIX + it.name }

    fun delete(context: Context, id: String) {
        file(context, id).delete()
    }

    /** Sounds on the phone: the shared folder first, then what Android knows of. */
    fun found(context: Context): List<Pair<String, Uri>> {
        val own = shared().listFiles().orEmpty()
            .filter { it.isFile && it.extension.lowercase() in ENDINGS }.sortedBy { it.name.lowercase() }
        val result = own.map { it.nameWithoutExtension to Uri.fromFile(it) }.toMutableList()
        try {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DISPLAY_NAME),
                MediaStore.Audio.Media.DURATION + " <= " + MAX_SECONDS * 1000, null,
                MediaStore.Audio.Media.DISPLAY_NAME
            )?.use {
                while (it.moveToNext() && result.size < 300) {
                    val name = it.getString(1).orEmpty().substringBeforeLast('.')
                    if (name.isEmpty() || own.any { file -> file.nameWithoutExtension == name } ||
                        NotificationSounds.isOurs(name)
                    ) continue
                    result += name to Uri.withAppendedPath(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, it.getLong(0).toString()
                    )
                }
            }
        } catch (_: Exception) {
            // Without the permission only the other app's list is left.
        }
        return result
    }

    /** Copies [uri]. Returns the id of the sound, or what went wrong. */
    fun add(context: Context, uri: Uri): Pair<String?, String?> {
        val name = displayName(context, uri)
        val target = File(folder(context).apply { mkdirs() }, name)
        val part = File(context.cacheDir, "sound.part")
        try {
            val input = if (uri.scheme == "file") File(uri.path.orEmpty()).inputStream()
                else context.contentResolver.openInputStream(uri)
            val whole = (input ?: return null to L.s(R.string.b_sound_unreadable)).use { from ->
                part.outputStream().use { to -> copy(from, to) }
            }
            if (!whole) return null to L.s(R.string.b_sound_long, MAX_SECONDS)
            val seconds = seconds(part) ?: return null to L.s(R.string.b_sound_unreadable)
            if (seconds > MAX_SECONDS) return null to L.s(R.string.b_sound_long, MAX_SECONDS)
            part.copyTo(target, overwrite = true)
            return PREFIX + target.name to null
        } catch (_: Exception) {
            return null to L.s(R.string.b_sound_unreadable)
        } finally {
            part.delete()
        }
    }

    /** False when there is more than fits. */
    private fun copy(from: InputStream, to: OutputStream): Boolean {
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = from.read(buffer)
            if (n < 0) return true
            total += n
            if (total > MAX_BYTES) return false
            to.write(buffer, 0, n)
        }
    }

    private fun seconds(file: File): Int? {
        val reader = MediaMetadataRetriever()
        return try {
            reader.setDataSource(file.path)
            reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong()
                ?.let { ((it + 999) / 1000).toInt() }
        } catch (_: Exception) {
            null
        } finally {
            try { reader.release() } catch (_: Exception) {}
        }
    }

    private fun displayName(context: Context, uri: Uri): String {
        val given = if (uri.scheme == "file") uri.lastPathSegment else try {
            context.contentResolver.query(
                uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null
            )?.use { if (it.moveToFirst()) it.getString(0) else null }
        } catch (_: Exception) {
            null
        }
        // Never a path: only the last part, without signs file systems refuse.
        val clean = File(given.orEmpty()).name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")
            .trim('.', ' ').takeLast(60)
        return clean.ifEmpty { "Sound" }
    }
}
