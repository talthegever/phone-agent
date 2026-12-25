package com.phoneagent.app.resolver

import com.phoneagent.app.util.Fuzzy
import java.util.Locale

/** Which contacts a spoken name can mean. Speech recognition writes it in Latin letters only. */
object ContactMatch {
    /** Names this much further than the nearest one are not offered beside it. */
    private const val MARGIN = 0.07

    /** What the family is called in Hebrew, for a word that sounds nothing like it. */
    private val FAMILY = mapOf(
        "mom" to "אמא", "mum" to "אמא", "mommy" to "אמא", "mother" to "אמא",
        "dad" to "אבא", "daddy" to "אבא", "father" to "אבא",
        "grandma" to "סבתא", "grandmother" to "סבתא", "grandpa" to "סבא", "grandfather" to "סבא",
    )
    private val SPELLINGS = mapOf("אמא" to setOf("אמא", "אימא"))

    private class Contact(val entry: ResolvedContact) {
        val words = words(entry.displayName)
        val isHebrew = words.any { HebrewSound.isHebrew(it) }
    }

    /** [at] is the first word of the contact that matched. */
    private class Match(val contact: Contact, val distance: Double, val at: Int, val isWhole: Boolean)

    /**
     * Empty when nobody fits, and more than one when it takes the user to choose.
     * A whole name comes before a part of one, and in each English before Hebrew;
     * last, a slip in the spelling of an English name.
     */
    fun find(spoken: String, contacts: List<ResolvedContact>): List<ResolvedContact> {
        val known = contacts.distinctBy { it.displayName to number(it) }
        val said = words(spoken)
        if (said.isEmpty()) return emptyList()

        val matches = known.mapNotNull { match(said, Contact(it)) }
        for (whole in listOf(true, false)) {
            for (hebrew in listOf(false, true)) {
                val group = matches.filter { it.isWhole == whole && it.contact.isHebrew == hebrew }
                val nearest = group.minOfOrNull { it.distance } ?: continue
                return group.filter { it.distance <= nearest + MARGIN }.sortedBy { it.at }.map { it.contact.entry }
            }
        }
        val slip = Fuzzy.bestMatch(spoken, known) { it.displayName } ?: return emptyList()
        return known.filter { it.displayName == slip.displayName }
    }

    private fun match(said: List<String>, contact: Contact): Match? {
        val words = contact.words
        if (words.size == said.size) {
            distance(said, words)?.let { return Match(contact, it, 0, true) }
        }
        // "Eli Nor" for אלינור.
        if (words.size != said.size && words.isNotEmpty()) {
            distance(said.joinToString(""), words.joinToString(""))?.let { return Match(contact, it, 0, true) }
        }
        return (0..words.size - said.size)
            .mapNotNull { at ->
                distance(said, words.subList(at, at + said.size))?.let { Match(contact, it, at, false) }
            }
            .minByOrNull { it.distance }
    }

    private fun distance(said: List<String>, words: List<String>): Double? {
        val each = said.zip(words) { a, b -> distance(a, b) ?: return null }
        return each.sum()
    }

    private fun distance(said: String, word: String): Double? {
        if (!HebrewSound.isHebrew(word)) return if (said == word) 0.0 else null
        val family = FAMILY[said]
        if (family != null && word in (SPELLINGS[family] ?: setOf(family))) return 0.0
        return HebrewSound.distance(said, word)
    }

    /** Lowercase words, without signs and emoji. */
    private fun words(name: String): List<String> =
        HebrewSound.plain(name)
            .map { if (it.isLetterOrDigit() || it == '\'') it else ' ' }
            .joinToString("")
            .lowercase(Locale.ROOT)
            .split(" ")
            .filter { word -> word.any { it.isLetterOrDigit() } }

    /** The part of a number that is the same with and without a country code. */
    private fun number(contact: ResolvedContact): String =
        contact.phoneNumber.filter { it in '0'..'9' }.takeLast(9)
}
