package kireii.launcher.system

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipInputStream
import kireii.launcher.prefs.Prefs

/**
 * Exact copies of the lists and of the launcher's settings, to be loaded again
 * on this phone or on another one. [FileCopies] keeps them up to date in the
 * folder; the settings can also be saved at a chosen moment.
 */
object Backup {
    const val LISTS = "Backup"
    const val SETTINGS = "Settings"
    private const val LISTS_FILE = "$LISTS.json"
    private const val SETTINGS_FILE = "settings.json"
    private const val MAX_BYTES = 150L * 1024 * 1024

    private val STORES = listOf("notes", "todos", "events")
    /** What belongs to one phone or must not leave it. */
    private val PRIVATE = setOf(
        "filesPassword", "keepFiles", "notificationSound", "ringtone", "seenVersion", "cameraRefused",
        "hotspotRouteDiagnostic"
    )
    private val PICTURES = listOf("custom_icons", "sounds")
    private const val WALLPAPER = "wallpaper.img"

    private fun store(context: Context, name: String) =
        context.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE)

    private fun array(context: Context, name: String) = try {
        JSONArray(store(context, name).getString(name, "[]"))
    } catch (_: Exception) {
        JSONArray()
    }

    private fun flowers(context: Context) =
        store(context, "flowers").getStringSet("days", null).orEmpty()

    // ---- Lists ----

    /** Notes, to-dos, entries and flowers; null when there are none. */
    fun lists(context: Context): String? {
        val all = JSONObject().put("launcher", "Kireii Launcher")
        var count = 0
        STORES.forEach { name -> array(context, name).let { count += it.length(); all.put(name, it) } }
        val days = flowers(context).sorted()
        all.put("flowers", JSONArray(days))
        return if (count + days.size == 0) null else all.toString(1)
    }

    /** How much there is of each list, and how much of it is not here yet. */
    class Lists(val all: List<Int>, val new: List<Int>)

    private fun objects(array: JSONArray?) =
        if (array == null) emptyList() else (0 until array.length()).map { array.getJSONObject(it) }

    private fun strings(array: JSONArray?) =
        if (array == null) emptyList() else (0 until array.length()).map { array.getString(it) }

    /** Entries of the file that are not on this phone, by number and by text. */
    private fun missing(context: Context, name: String, data: JSONObject): List<JSONObject> {
        fun what(o: JSONObject) = when (name) {
            "events" -> o.getString("title") + "\n" + o.getLong("begin")
            else -> o.getString("text")
        }
        val here = objects(array(context, name))
        val ids = here.map { it.getLong("id") }.toSet()
        val texts = here.map { what(it) }.toSet()
        return objects(data.optJSONArray(name)).filter {
            // Each has to be complete, or the whole list could not be read later.
            when (name) {
                "notes" -> it.getLong("changed")
                "todos" -> it.getBoolean("done")
                else -> it.getBoolean("allDay")
            }
            it.getLong("id") !in ids && what(it) !in texts
        }
    }

    private val DAY = Regex("\\d{4}-\\d\\d-\\d\\d")

    private fun days(data: JSONObject) = strings(data.optJSONArray("flowers")).filter { DAY.matches(it) }

    fun look(context: Context, data: JSONObject) = Lists(
        STORES.map { objects(data.optJSONArray(it)).size } + days(data).size,
        STORES.map { missing(context, it, data).size } + (days(data) - flowers(context)).size
    )

    /** Adds what is missing. Nothing on the phone is changed or removed. */
    fun add(context: Context, data: JSONObject) {
        val more = STORES.associateWith { missing(context, it, data) }
        more.forEach { (name, entries) ->
            if (entries.isEmpty()) return@forEach
            val all = array(context, name)
            entries.forEach { all.put(it) }
            store(context, name).edit().putString(name, all.toString()).commit()
        }
        store(context, "flowers").edit()
            .putStringSet("days", flowers(context) + days(data)).commit()
        Reminders.check(context)
        FileCopies.update(context)
    }

    // ---- Settings ----

    private fun kept(key: String) = key !in PRIVATE && !key.contains("Asked")

    private fun settingsText(context: Context): String {
        val out = JSONObject()
        store(context, "settings").all.toSortedMap().forEach { (key, value) ->
            if (!kept(key)) return@forEach
            val (type, plain) = when (value) {
                is Boolean -> "b" to value
                is Int -> "i" to value
                is Long -> "l" to value.toString()
                is Float -> "f" to value.toDouble()
                is String -> "s" to value
                is Set<*> -> "set" to JSONArray(value.map { it.toString() }.sorted())
                else -> return@forEach
            }
            out.put(key, JSONArray().put(type).put(plain))
        }
        return JSONObject().put("launcher", "Kireii Launcher").put("settings", out).toString(1)
    }

    /** Own icons, sounds and the wallpaper. */
    private fun files(context: Context): List<Pair<String, File>> =
        PICTURES.flatMap { folder ->
            File(context.filesDir, folder).listFiles().orEmpty().filter { it.isFile }
                .sortedBy { it.name }.map { "$folder/${it.name}" to it }
        } + listOf(WALLPAPER to File(context.filesDir, WALLPAPER)).filter { it.second.isFile }

    /** Changes whenever a new copy of the settings is needed. */
    fun settingsState(context: Context): String = settingsText(context) +
        files(context).joinToString { it.first + it.second.length() + "-" + it.second.lastModified() }

    fun settings(context: Context): ByteArray {
        val all = LinkedHashMap<String, ByteArray>()
        all[SETTINGS_FILE] = settingsText(context).toByteArray()
        files(context).forEach { (name, file) -> all[name] = file.readBytes() }
        return LockedZip.plain(all)
    }

    private fun settingsFolder() = File(FileCopies.folder(), SETTINGS)

    /** Saves the settings as they are now under a name of their own. */
    fun saveSettings(context: Context, name: String): File {
        val time = SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.ROOT).format(Date())
        val file = File(settingsFolder(), "$name $time.zip")
        val password = Prefs(context).filesPassword
        val bytes = settings(context)
        val content =
            if (password.isEmpty()) bytes else LockedZip.locked("$SETTINGS.zip", bytes, password)
        synchronized(FileCopies.folders) {
            settingsFolder().mkdirs()
            file.writeBytes(content)
        }
        return file
    }

    fun loadSettings(context: Context, files: Map<String, ByteArray>) {
        val data = JSONObject(String(files.getValue(SETTINGS_FILE))).getJSONObject("settings")
        val here = store(context, "settings")
        val edit = here.edit()
        here.all.keys.filter { kept(it) }.forEach { edit.remove(it) }
        data.keys().forEach { key -> if (kept(key)) put(edit, key, data.getJSONArray(key)) }
        // Everything was readable: only now is something changed.
        PICTURES.forEach { File(context.filesDir, it).listFiles().orEmpty().forEach { f -> f.delete() } }
        File(context.filesDir, WALLPAPER).delete()
        files.forEach { (name, bytes) ->
            val folder = name.substringBefore('/', "")
            val file = name.substringAfter('/')
            val target = when {
                name == WALLPAPER -> File(context.filesDir, WALLPAPER)
                folder in PICTURES && file.isNotEmpty() && File(file).name == file && file != ".." ->
                    File(File(context.filesDir, folder).apply { mkdirs() }, file)
                else -> return@forEach
            }
            target.writeBytes(bytes)
        }
        edit.commit()
    }

    private fun put(edit: SharedPreferences.Editor, key: String, value: JSONArray) {
        when (value.getString(0)) {
            "b" -> edit.putBoolean(key, value.getBoolean(1))
            "i" -> edit.putInt(key, value.getInt(1))
            "l" -> edit.putLong(key, value.getString(1).toLong())
            "f" -> edit.putFloat(key, value.getDouble(1).toFloat())
            "s" -> edit.putString(key, value.getString(1))
            "set" -> edit.putStringSet(key, strings(value.getJSONArray(1)).toSet())
        }
    }

    // ---- Files in the folder ----

    /** Files that may hold the lists, the newest first. */
    fun listFiles(): List<File> = FileCopies.folder().listFiles().orEmpty().filter {
        it.isFile && (it.extension.lowercase() == "zip" ||
            it.name.startsWith(LISTS) && it.extension.lowercase() == "json")
    }.sortedByDescending { it.lastModified() }

    /** Files that may hold settings; the locked file of the folder holds them too. */
    fun settingsFiles(): List<File> =
        (settingsFolder().listFiles().orEmpty().toList() + FileCopies.folder().listFiles().orEmpty())
            .filter { it.isFile && it.extension.lowercase() == "zip" }
            .sortedByDescending { it.lastModified() }

    class WrongPassword : Exception()

    private fun read(file: File): ByteArray {
        if (file.length() > MAX_BYTES) throw IOException("size")
        return file.readBytes()
    }

    private fun unzip(bytes: ByteArray): Map<String, ByteArray> {
        val files = LinkedHashMap<String, ByteArray>()
        var total = 0L
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory) continue
                val out = ByteArrayOutputStream()
                val part = ByteArray(16384)
                while (true) {
                    val n = zip.read(part)
                    if (n < 0) break
                    total += n
                    if (total > MAX_BYTES) throw IOException("size")
                    out.write(part, 0, n)
                }
                files[entry.name] = out.toByteArray()
            }
        }
        return files
    }

    /** The files inside; throws [WrongPassword] when [password] does not open it. */
    private fun content(file: File, password: String): Map<String, ByteArray> {
        val bytes = read(file)
        if (!LockedZip.isLocked(bytes)) return unzip(bytes)
        return unzip(LockedZip.unlocked(bytes, password) ?: throw WrongPassword())
    }

    /** Null when the file holds no lists. */
    fun openLists(file: File, password: String): JSONObject? {
        val bytes = if (file.extension.lowercase() == "json") read(file)
            else content(file, password)[LISTS_FILE] ?: return null
        return JSONObject(String(bytes)).takeIf { it.has("launcher") }
    }

    /** Null when the file holds no settings. */
    fun openSettings(file: File, password: String): Map<String, ByteArray>? {
        val files = content(file, password)
        if (SETTINGS_FILE in files) return files
        return files["$SETTINGS/$SETTINGS.zip"]?.let { unzip(it) }?.takeIf { SETTINGS_FILE in it }
    }
}
