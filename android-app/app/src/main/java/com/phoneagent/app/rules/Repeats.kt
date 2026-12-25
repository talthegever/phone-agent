package com.phoneagent.app.rules

/** Words said twice in a row: "remind me remind me to ...", as speech recognition writes a false start. */
internal object Repeats {
    /** Longer than any command said twice; it bounds the search. */
    private const val MAX_WORDS = 80

    /** A phrase with a number in it is only a slip if it starts with one of these. */
    private val STARTS_A_PHRASE = Sentence.VERBS + setOf("in", "at")

    /** [text] and then, one at a time, [text] with one repeat fewer. */
    fun versions(text: String): Sequence<String> = generateSequence(text) { withoutFirst(it) }

    /** [text] without the first copy of its first repeated phrase, or null if nothing repeats. */
    private fun withoutFirst(text: String): String? {
        val words = text.split(Sentence.SPACES).filter { it.isNotEmpty() }
        if (words.size > MAX_WORDS) return null
        val bare = words.map { it.lowercase().trimEnd(',', ';', '.', '!', '?') }
        for (at in bare.indices) {
            for (length in (bare.size - at) / 2 downTo 1) {
                val phrase = bare.subList(at, at + length)
                if (phrase == bare.subList(at + length, at + 2 * length) && isSlip(phrase)) {
                    return (words.take(at) + words.drop(at + length)).joinToString(" ")
                }
            }
        }
        return null
    }

    /** Not "at 10 to 10 to ..." (9:50), "555 555 1234" or "five five": those are numbers, not repeats. */
    private fun isSlip(phrase: List<String>): Boolean =
        phrase.none { Title.isNumber(it) } || (phrase.size > 1 && phrase.first() in STARTS_A_PHRASE)
}
