package kireii.launcher.system

import android.Manifest
import android.app.Activity
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import kireii.launcher.L
import kireii.launcher.R
import kireii.launcher.prefs.Prefs
import kireii.launcher.ui.Compat
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors
import org.json.JSONObject

/**
 * Readable copies of notes, to-dos and calendar entries in the folder
 * "Documents/Kireii Launcher", and exact ones for [Backup].
 * With a password there is only one locked file instead of the readable ones.
 *
 * Only files written here are replaced or removed, and only while they still
 * hold what was written: a file changed by hand stays as it is.
 */
object FileCopies {
    const val REQUEST = 97
    private const val PERMISSION = Manifest.permission.WRITE_EXTERNAL_STORAGE
    /** Held while empty folders are removed or a file is put into a new one. */
    val folders = Any()
    private val worker = Executors.newSingleThreadExecutor()

    /** One file; [source] tells whether it has to be written again. */
    private class Copy(
        val folder: String, val name: String, val ending: String, val source: String,
        val bytes: () -> ByteArray
    ) {
        constructor(folder: String, name: String, ending: String, text: String) :
            this(folder, name, ending, digest(text.toByteArray()), { text.toByteArray() })
    }

    @Suppress("DEPRECATION")
    fun folder(): File = File(
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
        "Kireii Launcher"
    )

    fun allowed(context: Context) = Compat.hasPermission(context, PERMISSION)

    fun ask(activity: Activity) {
        Prefs(activity).filesAsked = true
        Compat.requestPermission(activity, PERMISSION, REQUEST)
    }

    /** Asks for the permission the first time one of the lists is opened. */
    fun askOnce(activity: Activity) {
        val prefs = Prefs(activity)
        if (prefs.keepFiles && !prefs.filesAsked && !allowed(activity)) ask(activity)
    }

    /** Brings the folder up to date in the background. */
    fun update(context: Context) {
        val app = context.applicationContext
        if (!Prefs(app).keepFiles || !allowed(app)) return
        worker.execute {
            try {
                write(app)
            } catch (_: Exception) {
                // The lists themselves are safe; the next change tries again.
            }
        }
    }

    /** Runs [action] in the background, never while a copy is half written. */
    fun inTurn(action: () -> Unit) = worker.execute(action)

    private fun wanted(context: Context): Map<String, Copy> {
        val copies = readable(context)
        val password = Prefs(context).filesPassword
        if (password.isEmpty() || copies.isEmpty()) return copies
        val source = digest((password + copies.values.joinToString { it.name + it.source }).toByteArray())
        return mapOf("locked" to Copy("", "Kireii Launcher", ".zip", source) {
            val files = LinkedHashMap<String, ByteArray>()
            copies.values.forEach { copy ->
                val start = if (copy.folder.isEmpty()) "" else copy.folder + "/"
                val name = generateSequence(1) { it + 1 }
                    .map { start + copy.name + (if (it == 1) "" else " ($it)") + copy.ending }
                    .first { it !in files }
                files[name] = copy.bytes()
            }
            LockedZip.locked("Kireii Launcher files.zip", LockedZip.plain(files), password)
        })
    }

    private fun readable(context: Context): Map<String, Copy> {
        val copies = LinkedHashMap<String, Copy>()
        Notes.list(context).sortedBy { it.id }.forEach {
            copies["note${it.id}"] = Copy("Notes", fileName(it.title), ".txt", it.text)
        }
        val todos = Todos.list(context)
        if (todos.isNotEmpty()) copies["todos"] = Copy(
            "", "To-do", ".txt",
            todos.joinToString("\n") { (if (it.done) "[x] " else "[ ] ") + it.text } + "\n"
        )
        val entries = OwnEvents.list(context)
        if (entries.isNotEmpty()) {
            copies["calendar"] = Copy("Calendar", "Calendar", ".txt", calendarText(entries))
            copies["ics"] = Copy("Calendar", "Calendar", ".ics", calendarFile(entries))
        }
        val flowers = FlowerDays.list(context)
        if (flowers.isNotEmpty()) {
            val day = SimpleDateFormat("yyyy-MM-dd EEE", L.locale())
            copies["flowers"] = Copy(
                "Calendar", "Flowers", ".txt",
                flowers.joinToString("\n", postfix = "\n") { day.format(Date(it)) }
            )
        }
        // For loading everything again, see Backup.
        Backup.lists(context)?.let { copies["backup"] = Copy("", Backup.LISTS, ".json", it) }
        copies["settings"] = Copy(
            Backup.SETTINGS, Backup.SETTINGS, ".zip",
            digest(Backup.settingsState(context).toByteArray())
        ) { Backup.settings(context) }
        return copies
    }

    private fun digest(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun write(context: Context) {
        val store = context.getSharedPreferences("files", Context.MODE_PRIVATE)
        val before = JSONObject(store.getString("written", "{}")!!)
        val after = JSONObject()
        val root = folder()
        val copies = wanted(context)
        val changed = mutableListOf<String>()
        var left = 0

        fun file(key: String): File? =
            before.optJSONObject(key)?.let { File(root, it.getString("path")) }?.takeIf { it.isFile }

        /** Still exactly what was written for [key] the last time. */
        fun untouched(key: String): File? =
            file(key)?.takeIf { digest(it.readBytes()) == before.getJSONObject(key).getString("hash") }

        val taken = HashSet<String>()
        copies.forEach { (key, copy) ->
            val folder = if (copy.folder.isEmpty()) root else File(root, copy.folder)
            folder.mkdirs()
            val mine = untouched(key)
            var number = 1
            var file: File
            while (true) {
                val name = copy.name + (if (number == 1) "" else " ($number)") + copy.ending
                file = File(folder, name)
                val free = !file.exists() || file == mine || digest(file.readBytes()) == copy.source
                if (free && file.path.lowercase() !in taken) break
                number++
            }
            taken.add(file.path.lowercase())
            val same = file == mine && before.getJSONObject(key).getString("source") == copy.source
            val hash = if (same) before.getJSONObject(key).getString("hash") else {
                val bytes = copy.bytes()
                file.writeBytes(bytes)
                changed.add(file.path)
                digest(bytes)
            }
            if (mine != null && mine != file && mine.path.lowercase() !in taken &&
                mine.delete()
            ) changed.add(mine.path)
            after.put(
                key, JSONObject().put("path", file.relativeTo(root).path)
                    .put("hash", hash).put("source", copy.source)
            )
        }
        // Last, so that a full memory card never leaves less than before.
        before.keys().asSequence().toList().filter { it !in copies }.forEach { key ->
            val old = untouched(key)
            if (old == null) {
                if (file(key) != null) left++
            } else if (old.path.lowercase() !in taken && old.delete()) changed.add(old.path)
        }
        store.edit().putString("written", after.toString()).commit()
        synchronized(folders) {
            listOf("Notes", "Calendar", Backup.SETTINGS).forEach { File(root, it).delete() } // Only when empty.
        }
        if (left > 0 && Prefs(context).filesPassword.isNotEmpty()) {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(context, L.s(R.string.r_files_left, left), Toast.LENGTH_LONG).show()
            }
        }
        // So that a computer sees the files over USB.
        if (changed.isNotEmpty()) {
            MediaScannerConnection.scanFile(context, changed.toTypedArray(), null, null)
        }
    }

    /** First line of a note without the characters file systems refuse. */
    private fun fileName(title: String): String = title
        .replace(Regex("[\\p{Cntrl}/\\\\:*?\"<>|]"), " ").trim().take(40)
        .trimEnd { it.isHighSurrogate() || it == '.' || it == ' ' }
        .trimStart('.', ' ').ifEmpty { L.s(R.string.v_notes) }

    private fun calendarText(entries: List<OwnEvents.Entry>): String {
        val day = SimpleDateFormat("yyyy-MM-dd EEE", L.locale())
        val time = SimpleDateFormat("yyyy-MM-dd EEE HH:mm", L.locale())
        return entries.joinToString("\n") {
            (if (it.allDay) day else time).format(Date(it.begin)) + "  " + it.title +
                (if (it.repeats) "  " + OwnEvents.repeatLabel(it.repeat) else "") +
                it.details.lines().filter { line -> line.isNotBlank() }
                    .joinToString("") { line -> "\n    $line" }
        } + "\n"
    }

    /** The format other calendars can import. */
    private fun calendarFile(entries: List<OwnEvents.Entry>): String {
        val day = SimpleDateFormat("yyyyMMdd", Locale.ROOT)
        val time = SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", Locale.ROOT)
            .apply { timeZone = TimeZone.getTimeZone("UTC") }
        val lines = mutableListOf("BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//Kireii Launcher//EN")
        entries.forEach {
            lines += listOf(
                "BEGIN:VEVENT", "UID:${it.id}@kireii-launcher", "DTSTAMP:" + time.format(Date(it.id))
            )
            if (it.allDay) {
                val next = Calendar.getInstance().apply {
                    timeInMillis = it.begin
                    add(Calendar.DAY_OF_MONTH, 1)
                }
                lines += "DTSTART;VALUE=DATE:" + day.format(Date(it.begin))
                lines += "DTEND;VALUE=DATE:" + day.format(next.time)
            } else {
                lines += "DTSTART:" + time.format(Date(it.begin))
                lines += "DTEND:" + time.format(Date(it.begin + 60 * 60 * 1000L))
            }
            fun plain(text: String) = text.replace("\\", "\\\\").replace(";", "\\;")
                .replace(",", "\\,").replace("\n", "\\n")
            OwnEvents.rule(it)?.let { rule -> lines += "RRULE:$rule" }
            lines += fold("SUMMARY:" + plain(it.title))
            if (it.details.isNotEmpty()) lines += fold("DESCRIPTION:" + plain(it.details))
            lines += "END:VEVENT"
        }
        lines += "END:VCALENDAR"
        return lines.joinToString("\r\n", postfix = "\r\n")
    }

    /** Lines longer than 75 bytes go on in the next one after a space. */
    private fun fold(line: String): String {
        val out = StringBuilder()
        var bytes = 0
        var i = 0
        while (i < line.length) {
            val end = i + Character.charCount(line.codePointAt(i))
            val sign = line.substring(i, end)
            val size = sign.toByteArray().size
            if (bytes + size > 74) {
                out.append("\r\n ")
                bytes = 1
            }
            out.append(sign)
            bytes += size
            i = end
        }
        return out.toString()
    }
}
