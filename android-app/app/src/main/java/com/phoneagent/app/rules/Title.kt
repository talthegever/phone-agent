package com.phoneagent.app.rules

/** What is left of a reminder or an event once its time is taken off. */
internal object Title {
    /** A title and the time that followed it. */
    data class Split<T>(val end: Int, val time: T)

    /**
     * The first point in `from until to` where all the remaining words are a time, so
     * the longest time phrase wins. The title is the words before it.
     */
    fun <T : Any> split(lower: List<String>, from: Int, to: Int, time: (List<String>) -> T?): Split<T>? {
        for (end in from until to) {
            val found = time(lower.subList(end, to)) ?: continue
            return Split(end, found)
        }
        return null
    }

    /** Words that say when or how often. One left in a title means the time was only half understood. */
    private val TIME_WORDS = CalendarWords.ALL + (
        "today tomorrow tonight yesterday tmrw tmr tomorow tommorow tommorrow morning afternoon " +
            "evening night noon midnight now later am pm a.m. p.m. a.m p.m o'clock minute minutes min " +
            "mins hour hours hr hrs second seconds day days week weeks weekend month months year " +
            "years every each daily weekly monthly next last this " +
            // Plurals, repeats, other spellings and holidays.
            "mondays tuesdays wednesdays thursdays fridays saturdays sundays mornings afternoons " +
            "evenings nights weekends weekday weekdays everyday everynight fortnight fortnightly " +
            "biweekly bi-weekly bimonthly quarterly yearly annual annually hourly nightly tonite " +
            "2nite tmrow tomorrows 2morrow 2moro tomoro weds to-morrow christmas xmas easter halloween thanksgiving hanukkah " +
            "chanukah passover purim sukkot hashanah kippur valentine"
        ).split(" ")

    private val CLOCK_OR_DATE = Regex(
        "[0-9]:[0-9]{2}|[0-9](am|pm|a\\.m|p\\.m)|[0-9][./-][0-9]|[0-9](st|nd|rd|th)",
    )
    private val BEFORE_A_NUMBER =
        "at in by from until till before after around past on".split(" ").toSet()
    private val DANGLING = (
        "on by until till before after from since or and to at in for around about except not " +
            "the a an past half quarter " +
            // "the coming friday": the weekday went with the time and left these behind.
            "coming following upcoming starting beginning some other"
        ).split(" ").toSet()
    private val ORDINAL_ENDINGS = listOf("st", "nd", "rd", "th")
    private val SPELLED_ORDINALS = (
        "first second third fourth fifth sixth seventh eighth ninth tenth eleventh twelfth " +
            "thirteenth fourteenth fifteenth sixteenth seventeenth eighteenth nineteenth " +
            "twentieth thirtieth"
        ).split(" ").toSet()
    private val YEARLY_OCCASIONS = setOf("birthday", "anniversary")

    /** A word without the punctuation around it or a possessive "'s". */
    fun bare(word: String): String =
        word.trim { !it.isLetterOrDigit() }.removeSuffix("'s")

    /** False if the title is empty, or holds what could be part of a time or a date. */
    fun isSafe(lower: List<String>): Boolean {
        if (lower.isEmpty()) return false
        val words = lower.map { bare(it) }
        if (words.any { it in TIME_WORDS || CLOCK_OR_DATE.containsMatchIn(it) }) return false
        if (words.zipWithNext().any { (first, second) -> first in BEFORE_A_NUMBER && isNumber(second) }) {
            return false
        }
        if ((0..words.size - 3).any { isOnTheOrdinal(words, it) }) return false
        // "on christmas", "on my birthday": probably a date.
        if (words.takeLast(3).dropLast(1).contains("on")) return false
        val on = words.indexOf("on")
        if (on >= 0 && words.drop(on).any { it in YEARLY_OCCASIONS }) return false
        // "pay rent first friday": the weekday went with the time.
        if (isOrdinal(words.last())) return false
        // "the 25": a day of the month.
        if (words.size >= 2 && words[words.size - 2] == "the" && isNumber(words.last())) return false
        return words.last() !in DANGLING
    }

    private fun isNumber(word: String): Boolean =
        word.firstOrNull() in '0'..'9' || word in TimePhrase.NUMBER_WORDS

    private fun isOrdinal(word: String): Boolean = word.substringAfterLast('-') in SPELLED_ORDINALS

    private fun isOnTheOrdinal(words: List<String>, at: Int): Boolean =
        words[at] == "on" && words[at + 1] == "the" && ORDINAL_ENDINGS.any { words[at + 2].endsWith(it) }
}
