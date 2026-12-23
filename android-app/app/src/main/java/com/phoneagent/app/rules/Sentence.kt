package com.phoneagent.app.rules

/** A command split into words: [words] keep the user's spelling, [lower] is the same list in lowercase. */
internal class Sentence private constructor(val words: List<String>, val lower: List<String>) {
    companion object {
        private const val MAX_LENGTH = 200

        // \p{Z} covers the no-break spaces speech recognition writes inside times.
        private val SPACES = Regex("[ \\t\\n\\r\\f\\x0B\\p{Z}]+")
        private val JOINERS = setOf("and", "then", "also", "plus", "&")
        /** The words that start a command. */
        val VERBS = setOf(
            "open", "launch", "close", "call", "dial", "remind", "set", "add", "create", "schedule",
        )

        /** Null for an empty or overlong command, and for two commands joined into one. */
        fun of(text: String): Sentence? {
            if (text.length > MAX_LENGTH) return null
            var words = text.replace('’', '\'')
                .split(SPACES)
                .joinToString(" ")
                .trim()
                .trimEnd('.', '!', '?', ',', ' ')
                .split(" ")
                .filter { it.isNotEmpty() }
            if (words.firstOrNull()?.lowercase() == "please") words = words.drop(1)
            if (words.lastOrNull()?.lowercase() == "please") words = words.dropLast(1)
            if (words.isEmpty()) return null
            val lower = words.map { it.lowercase() }
            return if (isJoined(lower)) null else Sentence(words, lower)
        }

        /**
         * A joiner (a word, or punctuation at the end of one), any more joiners or
         * "please", and then a command verb.
         */
        private fun isJoined(words: List<String>): Boolean {
            var joining = false
            for (word in words) {
                val bare = word.trimEnd(',', ';', '.', '!', '?')
                if (joining && bare in VERBS) return true
                val joiner = word in JOINERS || bare != word
                joining = joiner || (joining && word == "please")
            }
            return false
        }
    }
}
