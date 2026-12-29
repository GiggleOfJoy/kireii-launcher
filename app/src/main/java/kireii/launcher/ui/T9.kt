package kireii.launcher.ui

import java.text.Normalizer

/** Search with the number keys: 2 = abc, 3 = def… one press per letter. */
object T9 {
    private const val LETTERS = "abcdefghijklmnopqrstuvwxyz"
    private const val DIGITS = "22233344455566677778889999"

    /** "Über WLAN" -> "8237 9526"; anything that is not a letter or digit splits words. */
    fun encode(text: String): String {
        val plain = Normalizer.normalize(text.lowercase().replace("ß", "ss"), Normalizer.Form.NFD)
        val out = StringBuilder()
        for (c in plain) {
            val i = LETTERS.indexOf(c)
            when {
                i >= 0 -> out.append(DIGITS[i])
                c in '0'..'9' -> out.append(c)
                // Accents separated from their letter by the normalisation.
                Character.getType(c) == Character.NON_SPACING_MARK.toInt() -> Unit
                out.isNotEmpty() && out.last() != ' ' -> out.append(' ')
            }
        }
        return out.toString().trim()
    }

    /** 0 = a word starts with the query, 1 = found inside, null = no match. */
    fun rank(text: String, query: String): Int? {
        if (query.isEmpty()) return 0
        val words = encode(text).split(' ')
        // Without spaces too, so "whatsapp" is found in "Whats App".
        val joined = words.joinToString("")
        return when {
            words.any { it.startsWith(query) } || joined.startsWith(query) -> 0
            joined.contains(query) -> 1
            else -> null
        }
    }
}
