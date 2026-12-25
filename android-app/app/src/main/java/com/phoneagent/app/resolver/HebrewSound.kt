package com.phoneagent.app.resolver

import java.text.Normalizer
import java.util.Locale

/**
 * How close a name in Latin letters sounds to one in Hebrew letters. Speech
 * recognition is English only (CLAUDE.md decision 3), so it writes "Abba" for אבא.
 *
 * Each letter pair has a cost and the cheapest alignment wins. Hebrew mostly
 * leaves vowels out, so a missing vowel costs little and a wrong consonant rules
 * the name out.
 */
internal object HebrewSound {
    private const val NEVER = 1000.0

    /** The Latin sounds of each Hebrew letter: free, or with the cost given. */
    private val SOUNDS: Map<String, Map<String, Double>> = mapOf(
        "א" to sounds("a e"),
        "ע" to sounds("a:0.05 e:0.05"),
        "ה" to sounds("h a:0.05 e:0.1 o:0.1"),
        "ו" to sounds("v w o u"),
        "י" to sounds("y i e:0.1 j:0.25"),
        "ב" to sounds("b v w:0.2"),
        "ג" to sounds("g j:0.3"),
        "ג'" to sounds("j g:0.1"),
        "ד" to sounds("d"),
        "ז" to sounds("z s:0.3"),
        "ז'" to sounds("zh j:0.2 z:0.2"),
        "ח" to sounds("kh ch h k:0.3"),
        "ט" to sounds("t"),
        "ת" to sounds("t"),
        "כ" to sounds("k c kh ch q:0.1 h:0.3"),
        "ק" to sounds("k c q"),
        "ל" to sounds("l"),
        "מ" to sounds("m"),
        "נ" to sounds("n"),
        "ס" to sounds("s c:0.1 z:0.3"),
        "פ" to sounds("p f"),
        "צ" to sounds("ts z:0.15 s:0.3"),
        "צ'" to sounds("ch sh:0.3"),
        "ר" to sounds("r"),
        "ש" to sounds("sh s:0.1 ch:0.3"),
    )

    /** An א or ע that opens a name can carry any vowel: "Omer" is עומר, "Imri" is אמרי. */
    private const val OPENING_VOWEL = 0.1

    /** A Latin sound with no Hebrew letter. The consonants are the ones that can be silent. */
    private val SILENT_LATIN = sounds("a:0.08 e:0.08 i:0.15 o:0.15 u:0.1 h:0.2 y:0.2")

    /** A Hebrew letter with no Latin sound. */
    private val SILENT_HEBREW = sounds("א:0.1 ע:0.1 ה:0.15 י:0.3")

    /** Hebrew does write a vowel that ends a name, so דן is not "Dana" and דנה is not "Dan". */
    private const val MISSING_LAST_VOWEL = 0.5
    private const val EXTRA_LAST_HE = 0.3

    private val FINAL_FORMS = mapOf('ך' to 'כ', 'ם' to 'מ', 'ן' to 'נ', 'ף' to 'פ', 'ץ' to 'צ')
    private val LATIN_SOUNDS = listOf(
        "sch" to "sh", "tch" to "ch", "sh" to "sh", "ch" to "ch", "kh" to "kh", "tz" to "ts", "ts" to "ts",
        "zh" to "zh", "th" to "t", "ph" to "f", "ck" to "k", "ee" to "i", "oo" to "u",
    )

    private fun sounds(list: String): Map<String, Double> =
        list.split(" ").associate { it.substringBefore(":") to (it.substringAfter(":", "0").toDouble()) }

    fun isHebrew(text: String): Boolean = text.any { it in 'א'..'ת' }

    /** [text] without vowel points, and with one kind of apostrophe. */
    fun plain(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFKD)
            .filterNot { it in '\u0591'..'\u05C7' }
            .replace('׳', '\'')
            .replace('’', '\'')

    /** 0 is the same sound; null is another name. Both are single words, [hebrew] as [plain] leaves it. */
    fun distance(latin: String, hebrew: String): Double? {
        val from = latinSounds(latin)
        val to = hebrewLetters(hebrew)
        if (from.isEmpty() || to.isEmpty()) return null

        val cost = Array(from.size + 1) { DoubleArray(to.size + 1) { NEVER } }
        cost[0][0] = 0.0
        for (i in 0..from.size) {
            for (j in 0..to.size) {
                val here = cost[i][j]
                if (here >= NEVER) continue
                fun reach(di: Int, dj: Int, by: Double) {
                    if (here + by < cost[i + di][j + dj]) cost[i + di][j + dj] = here + by
                }
                if (i < from.size) reach(1, 0, silentLatin(from, i))
                if (j < to.size) reach(0, 1, silentHebrew(to, j))
                if (i < from.size && j < to.size) reach(1, 1, same(from[i], to[j], j == 0))
                if (i < from.size && j + 1 < to.size) reach(1, 2, vowelPair(from[i], to[j], to[j + 1]))
            }
        }
        val total = cost[from.size][to.size]
        // The small part is for adding up decimals.
        return total.takeIf { it <= 0.1 + 0.05 * from.size + 1e-9 }
    }

    private fun same(latin: String, hebrew: String, first: Boolean): Double =
        SOUNDS[hebrew]?.get(latin)
            ?: if (first && hebrew in "אע" && latin in "iou") OPENING_VOWEL else NEVER

    /** אי and או are one vowel: אימא is "Ima", ליאור is "Lior". */
    private fun vowelPair(latin: String, first: String, second: String): Double {
        val fits = (second == "י" && latin in "ie") || (second == "ו" && latin in "ou")
        return if (!fits) NEVER else if (first == "א") 0.0 else if (first == "ע") 0.05 else NEVER
    }

    private fun silentLatin(sounds: List<String>, at: Int): Double =
        if (at == sounds.lastIndex && sounds[at] in "aiou") MISSING_LAST_VOWEL else SILENT_LATIN[sounds[at]] ?: NEVER

    private fun silentHebrew(letters: List<String>, at: Int): Double =
        if (at == letters.lastIndex && letters[at] == "ה") EXTRA_LAST_HE else SILENT_HEBREW[letters[at]] ?: NEVER

    private fun latinSounds(word: String): List<String> {
        val text = word.lowercase(Locale.ROOT).filter { it in 'a'..'z' }
        val sounds = mutableListOf<String>()
        var at = 0
        while (at < text.length) {
            val group = LATIN_SOUNDS.firstOrNull { text.startsWith(it.first, at) }
            when {
                group != null -> sounds += group.second
                text[at] == 'x' -> sounds += listOf("k", "s")
                // A doubled letter is one sound.
                at == 0 || text[at] != text[at - 1] -> sounds += text[at].toString()
            }
            at += group?.first?.length ?: 1
        }
        return sounds
    }

    private fun hebrewLetters(word: String): List<String> {
        val letters = mutableListOf<String>()
        for (char in word) {
            val letter = (FINAL_FORMS[char] ?: char).toString()
            when {
                char == '\'' -> if (letters.lastOrNull() in setOf("ג", "ז", "צ")) letters[letters.lastIndex] += "'"
                letter !in SOUNDS -> return emptyList()
                // וו and יי are one sound.
                letter in "וי" && letters.lastOrNull() == letter -> Unit
                else -> letters += letter
            }
        }
        return letters
    }
}
