package kireii.launcher.system

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Short notes, kept only inside the launcher on this phone. */
object Notes {

    class Note(val id: Long, val text: String, val changed: Long) {
        val title: String get() = text.trim().lineSequence().first().take(80)
    }

    private fun store(context: Context) =
        context.applicationContext.getSharedPreferences("notes", Context.MODE_PRIVATE)

    /** Newest first. */
    fun list(context: Context): List<Note> = try {
        val array = JSONArray(store(context).getString("notes", "[]"))
        (0 until array.length()).map { array.getJSONObject(it) }
            .map { Note(it.getLong("id"), it.getString("text"), it.getLong("changed")) }
            .sortedByDescending { it.changed }
    } catch (_: Exception) {
        emptyList()
    }

    fun find(context: Context, id: Long): Note? = list(context).firstOrNull { it.id == id }

    /** Saves a note and returns its id; an empty text removes the note. */
    fun save(context: Context, id: Long, text: String): Long {
        val notes = list(context)
        val old = notes.firstOrNull { it.id == id }
        if (old?.text == text || (old == null && text.isBlank())) return id
        val now = System.currentTimeMillis()
        val newId = old?.id ?: maxOf(now, (notes.maxOfOrNull { it.id } ?: 0) + 1)
        val kept = notes.filter { it.id != newId }
        write(context, if (text.isBlank()) kept else listOf(Note(newId, text, now)) + kept)
        return newId
    }

    fun delete(context: Context, ids: Set<Long>) =
        write(context, list(context).filter { it.id !in ids })

    private fun write(context: Context, notes: List<Note>) {
        val array = JSONArray()
        notes.forEach {
            array.put(
                JSONObject().put("id", it.id).put("text", it.text).put("changed", it.changed)
            )
        }
        // Written at once: a note must survive a battery taken out.
        store(context).edit().putString("notes", array.toString()).commit()
        FileCopies.update(context)
    }
}
