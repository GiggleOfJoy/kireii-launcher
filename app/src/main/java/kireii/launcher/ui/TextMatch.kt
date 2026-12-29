package kireii.launcher.ui

import java.text.Normalizer

/** Search with typed letters. Capitals, accents and katakana don't matter. */
object TextMatch {
    fun fold(text: String): String {
        val plain = Normalizer.normalize(
            Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase().replace("ß", "ss"),
            Normalizer.Form.NFD
        )
        return buildString {
            for (c in plain) when {
                Character.getType(c) == Character.NON_SPACING_MARK.toInt() -> Unit
                // The same sounds in hiragana.
                c in 'ァ'..'ヶ' -> append(c - 0x60)
                else -> append(c)
            }
        }.trim()
    }

    /**
     * 0 = starts with the query, 1 = a word does, 2 = found inside, null = no
     * match. Numbers also count as the letters on their keys, for phones that
     * type numbers here.
     */
    fun rank(text: String, query: String): Int? {
        val wanted = fold(query)
        if (wanted.isEmpty()) return 0
        val all = fold(text)
        val joined = all.filter { it.isLetterOrDigit() }
        val short = wanted.filter { it.isLetterOrDigit() }.ifEmpty { wanted }
        return when {
            all.startsWith(wanted) || joined.startsWith(short) -> 0
            all.split(' ', '-', '/', '(').any { it.startsWith(wanted) } -> 1
            all.contains(wanted) || joined.contains(short) -> 2
            wanted.all { it in '0'..'9' } -> T9.rank(text, wanted)?.let { it + 1 }
            else -> null
        }
    }
}
