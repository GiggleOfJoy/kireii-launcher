package kireii.launcher.system

import java.nio.charset.Charset

/**
 * Which characters the outside screen can draw. Its system may not cope with
 * others, so they never reach it.
 */
object OutsideFont {
    const val MAX_LENGTH = 12

    /** The phone's own font, where apps may look into it. */
    private val phoneFont: ((Int) -> Boolean)? by lazy {
        try {
            val type = Class.forName("jp.kyocera.android.bitmapfont.BitmapFontFactory")
            val font = type.getMethod("newInstance").invoke(null)
            val width = type.getMethod("getFontBitmapWidthFromCodePoint", Int::class.java)
            val picture = type.getMethod("getFontBitmapFromCodePoint", Int::class.java)
            val has = { c: Int ->
                (width.invoke(font, c) as Int) > 0 && picture.invoke(font, c) != null
            }
            // Only believed when it knows a letter and refuses a code without one.
            has.takeIf { it('A'.code) && !it(0xE000) }
        } catch (_: Throwable) {
            null
        }
    }

    /** Characters of every Japanese phone. */
    private val japanese by lazy {
        try { Charset.forName("windows-31j") } catch (_: Exception) { Charsets.US_ASCII }.newEncoder()
    }

    @Synchronized
    fun has(codePoint: Int): Boolean {
        if (Character.isISOControl(codePoint) || Character.isSurrogate(codePoint.toChar()) &&
            Character.isBmpCodePoint(codePoint)
        ) return false
        val font = phoneFont ?: return Character.isBmpCodePoint(codePoint) &&
            Character.getType(codePoint) != Character.PRIVATE_USE.toInt() &&
            japanese.canEncode(codePoint.toChar())
        return try { font(codePoint) } catch (_: Throwable) { false }
    }

    private fun codePoints(text: String) = text.codePoints().toArray().toList()

    private fun join(codePoints: List<Int>) =
        buildString { codePoints.forEach { appendCodePoint(it) } }

    /** [text] without what the screen can't draw. */
    fun clean(text: String): String =
        join(codePoints(text.trim()).filter { has(it) }.take(MAX_LENGTH)).trim()

    /** The characters [clean] takes out, each once; not the invisible ones. */
    fun missing(text: String): String = join(
        codePoints(text).distinct().filter {
            !has(it) && !Character.isISOControl(it) &&
                Character.getType(it) != Character.FORMAT.toInt() &&
                Character.getType(it) != Character.NON_SPACING_MARK.toInt()
        }
    )

    /** Text for left and right to start from. */
    val IDEAS: List<Pair<String, String>> by lazy {
        listOf(
            "(=^" to "^=)", "(´" to "｀)♪", "ヽ(^" to "^)ノ", "(≧" to "≦)", "o(^" to "^)o",
            "(*´" to "｀*)", "(*^" to "^*)", "☆(>" to "<)☆", "★☆" to "☆★", "♪♪" to "♪♪",
            "◇◆" to "◆◇", "♡♥" to "♥♡", "✿❀" to "❀✿", "☽☆" to "☆☾", "꒰ঌ" to "໒꒱"
        ).filter { missing(it.first + it.second).isEmpty() }
    }
}
