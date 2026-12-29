package kireii.launcher.system

import kireii.launcher.prefs.Prefs
import org.json.JSONArray
import org.json.JSONObject

/** The user's own cards for the outside screen: a text left and right of the time. */
object OutsideTexts {
    class Text(val id: String, val left: String, val right: String)

    private const val PREFIX = "own"

    fun isOwn(id: String) = id.startsWith(PREFIX)

    fun list(prefs: Prefs): List<Text> {
        val stored = prefs.outsideTexts
        if (stored == null) {
            // Up to V1.4 there was a single text with a mode of its own.
            val old = if ((prefs.outsideLeft + prefs.outsideRight).isBlank()) emptyList()
                else listOf(Text(PREFIX + 1, prefs.outsideLeft, prefs.outsideRight))
            write(prefs, old)
            if (prefs.outsideMode == "own") {
                prefs.outsideMode =
                    if (old.isEmpty()) OutsideScreen.BY_TIME else OutsideScreen.FAVORITES
                if (old.isNotEmpty()) prefs.outsideEmotes = setOf(old[0].id)
            }
            return old
        }
        return try {
            val array = JSONArray(stored)
            List(array.length()) {
                val o = array.getJSONObject(it)
                Text(o.getString("id"), o.getString("left"), o.getString("right"))
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun find(prefs: Prefs, id: String): Text? = list(prefs).firstOrNull { it.id == id }

    /** Saves a text, or a new one when [id] is empty. A new one becomes a favourite. */
    fun save(prefs: Prefs, id: String, left: String, right: String): String {
        val texts = list(prefs)
        if (texts.any { it.id == id }) {
            write(prefs, texts.map { if (it.id == id) Text(id, left, right) else it })
            return id
        }
        val number = (texts.mapNotNull { it.id.removePrefix(PREFIX).toIntOrNull() }.maxOrNull() ?: 0) + 1
        val new = Text(PREFIX + number, left, right)
        write(prefs, listOf(new) + texts)
        prefs.outsideEmotes = prefs.outsideEmotes + new.id
        return new.id
    }

    fun delete(prefs: Prefs, id: String) {
        write(prefs, list(prefs).filter { it.id != id })
        prefs.outsideEmotes = prefs.outsideEmotes - id
    }

    private fun write(prefs: Prefs, texts: List<Text>) {
        val array = JSONArray()
        texts.forEach {
            array.put(JSONObject().put("id", it.id).put("left", it.left).put("right", it.right))
        }
        prefs.outsideTexts = array.toString()
    }
}
