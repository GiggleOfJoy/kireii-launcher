package kireii.launcher.ui

import android.content.Context
import android.graphics.Paint
import kireii.launcher.prefs.Prefs

/**
 * Small accents next to titles. Characters the phone has no glyph for are left out, so no empty boxes appear. Filled hearts
 * are avoided: phones show them as a bright red picture.
 */
object Cute {
    const val APPS = "❀⋆˚"
    const val NOTIFICATIONS = "♡₊˚"
    const val SETTINGS = "⋆｡˚"
    const val NOTES = "✎₊˚"
    const val CALENDAR = "❀˖°"
    const val TODO = "♡⋆˚"
    const val DATE = "⋆˚❀"
    const val QUIET = "˚₊⋆"
    const val HEART = "♡"

    private val paint = Paint()
    private val known = HashMap<String, String>()

    fun mark(context: Context, mark: String): String =
        if (!Prefs(context).accents) "" else drawable(mark)

    /** [text] followed by its accent, or unchanged when accents are off. */
    fun title(context: Context, text: String, mark: String): String =
        (text + " " + mark(context, mark)).trimEnd()

    /** The part of [mark] this phone can draw. */
    fun drawable(mark: String): String = known.getOrPut(mark) {
        mark.filter { paint.hasGlyph(it.toString()) }
    }

    /** Weather sign in text style, so that it takes the colour of the text. */
    fun weather(context: Context, code: Int, night: Boolean): String {
        val sign = when (code) {
            0, 1 -> if (night) "☾" else "☀"
            2, 3, 45, 48 -> "☁"
            in 51..67, in 80..82 -> "☂"
            in 71..77, 85, 86 -> "❄"
            in 95..99 -> "⚡"
            else -> return ""
        }
        val shown = mark(context, sign)
        return if (shown.isEmpty()) "" else "$shown\uFE0E "
    }
}
