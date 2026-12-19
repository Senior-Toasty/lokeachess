package com.lokeachess.core.chess.catalog

import java.text.Normalizer
import java.util.Locale

/**
 * How a typed query is turned into the form the catalog stores in `openings.search_key`, so a
 * search can compare like with like instead of asking SQLite for a case- and accent-insensitive
 * collation it does not have.
 *
 * The fold is the generator's `fold_search` (`scripts/build_openings_db.py`): NFD, combining
 * marks removed, the letters that do not decompose mapped explicitly, lower-cased, every other
 * character replaced by a space and runs of spaces collapsed. `OpeningSearchTest` runs the same
 * examples through both implementations' rules, and the asset test checks the Kotlin fold against
 * the stored column for every row.
 */
object OpeningSearch {

    /** Letters that do not decompose under NFD, folded the way the generator folds them. */
    private val FOLD = mapOf(
        'ø' to "o",
        'æ' to "ae",
        'œ' to "oe",
        'ß' to "ss",
        'đ' to "d",
        'ð' to "d",
        'þ' to "th",
        'ł' to "l",
        'ı' to "i",
        'ħ' to "h",
        'ŋ' to "n",
        'ŧ' to "t",
    )

    /**
     * Spelling variants that a folded comparison still misses. The dataset uses one spelling
     * ("Defense", "Center"), so a player typing the other is folded onto it. Keys and values are
     * already folded.
     */
    private val SPELLING = mapOf(
        "defence" to "defense",
        "centre" to "center",
        "colour" to "color",
        "favour" to "favor",
        "organise" to "organize",
        "recognise" to "recognize",
    )

    /** The `search_key` form of [text]; empty when nothing searchable is left. */
    fun fold(text: String): String {
        val decomposed = Normalizer.normalize(text, Normalizer.Form.NFD)
        val builder = StringBuilder(decomposed.length)
        for (char in decomposed) {
            if (isCombiningMark(char)) continue
            // Lower-cased before the map so a query may type either case of a mapped letter.
            // The dataset's own keys are ASCII whatever the case (the asset test checks every
            // one of them against this fold).
            val lowered = char.lowercaseChar()
            val replacement = FOLD[lowered]
            if (replacement != null) {
                builder.append(replacement)
                continue
            }
            builder.append(if (lowered.isLetterOrDigit()) lowered else ' ')
        }
        val folded = builder.toString().lowercase(Locale.ROOT)
        return folded.split(' ').filter { it.isNotEmpty() }.joinToString(" ") { word ->
            SPELLING[word] ?: word
        }
    }

    /**
     * [fold] with every space removed, for the pass that ignores punctuation and spacing:
     * "anderssens opening" and "Anderssen's Opening" both reach "anderssensopening".
     */
    fun foldCompact(text: String): String = fold(text).replace(" ", "")

    /**
     * The ECO prefix a query is, or null. "b" is the whole B volume, "b9" every B9x code,
     * "b90" one code; anything else is a name query.
     */
    fun ecoPrefix(query: String): String? {
        val trimmed = query.trim().uppercase(Locale.ROOT)
        if (trimmed.isEmpty() || trimmed.length > 3) return null
        if (trimmed[0] !in 'A'..'E') return null
        if (trimmed.length >= 2 && !trimmed[1].isDigit()) return null
        if (trimmed.length == 3 && !trimmed[2].isDigit()) return null
        return trimmed
    }

    /**
     * The inclusive code range an ECO prefix covers, so the query is an index range on
     * `(eco, name)` rather than a `LIKE` the `NOCASE` collation would defeat.
     */
    fun ecoRange(prefix: String): Pair<String, String> {
        val upper = prefix.padEnd(3, '9')
        val lower = prefix.padEnd(3, '0')
        return lower to upper
    }

    private fun isCombiningMark(char: Char): Boolean {
        val type = Character.getType(char)
        return type == Character.NON_SPACING_MARK.toInt() ||
            type == Character.COMBINING_SPACING_MARK.toInt() ||
            type == Character.ENCLOSING_MARK.toInt()
    }
}
