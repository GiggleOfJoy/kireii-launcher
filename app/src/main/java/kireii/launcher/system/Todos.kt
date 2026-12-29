package kireii.launcher.system

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** The to-do list, kept only on this phone. */
object Todos {

    class Todo(val id: Long, val text: String, val done: Boolean)

    private fun store(context: Context) =
        context.applicationContext.getSharedPreferences("todos", Context.MODE_PRIVATE)

    /** What is left to do first, each part in the order it was written. */
    fun list(context: Context): List<Todo> = try {
        val array = JSONArray(store(context).getString("todos", "[]"))
        (0 until array.length()).map { array.getJSONObject(it) }
            .map { Todo(it.getLong("id"), it.getString("text"), it.getBoolean("done")) }
            .sortedBy { it.done }
    } catch (_: Exception) {
        emptyList()
    }

    fun find(context: Context, id: Long): Todo? = list(context).firstOrNull { it.id == id }

    /** Saves the text and returns the id. An empty text changes nothing. */
    fun save(context: Context, id: Long, text: String): Long {
        if (text.isBlank()) return id
        val todos = list(context)
        if (todos.any { it.id == id }) {
            write(context, todos.map { if (it.id == id) Todo(id, text.trim(), it.done) else it })
            return id
        }
        val newId = maxOf(System.currentTimeMillis(), (todos.maxOfOrNull { it.id } ?: 0) + 1)
        write(context, todos + Todo(newId, text.trim(), false))
        return newId
    }

    fun toggle(context: Context, id: Long) = write(
        context, list(context).map { if (it.id == id) Todo(id, it.text, !it.done) else it }
    )

    /** Puts an entry that is still to do [step] places further down; to the top with [TOP]. */
    fun move(context: Context, id: Long, step: Int): Boolean {
        val (done, open) = list(context).partition { it.done }
        val from = open.indexOfFirst { it.id == id }
        val to = if (step == TOP) 0 else from + step
        if (from < 0 || to !in open.indices) return false
        val moved = open.toMutableList().apply { add(to, removeAt(from)) }
        write(context, moved + done)
        return true
    }

    const val TOP = Int.MIN_VALUE

    fun delete(context: Context, ids: Set<Long>) =
        write(context, list(context).filter { it.id !in ids })

    fun clearDone(context: Context) = write(context, list(context).filter { !it.done })

    private fun write(context: Context, todos: List<Todo>) {
        val array = JSONArray()
        todos.forEach {
            array.put(JSONObject().put("id", it.id).put("text", it.text).put("done", it.done))
        }
        store(context).edit().putString("todos", array.toString()).commit()
        FileCopies.update(context)
    }
}
