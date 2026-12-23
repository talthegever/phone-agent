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
            // Plurals of days and day parts, and other ways to say how often.
            "mondays tuesdays wednesdays thursdays fridays saturdays sundays mornings afternoons " +
            "evenings nights weekends weekday weekdays everyday fortnight fortnightly yearly annual " +
            "annually nightly hourly tonite weds quarterly biweekly bi-weekly bimonthly " +
            "everynight recurring repeating repeat repeatedly regularly always"
        ).split(" ")

    private val CLOCK_OR_DATE = Regex("[0-9]:[0-9]{2}|[0-9](am|pm|a\\.m|p\\.m)|[0-9](st|nd|rd|th)|[0-9][./][0-9]")

    /** Numbers joined by dashes: a date, a range or a phone number. */
    private val DASHED_NUMBERS = Regex("[0-9]+(-[0-9]+)+")

    /** A title that says when something is, relative to something else. */
    private val RELATIVE_WORDS = "before after until till during".split(" ").toSet()
    private val BEFORE_A_NUMBER =
        "at in by from until till before after around past on".split(" ").toSet()
    private val DANGLING = (
        "on by until till before after from since or and to at in for around about except not " +
            "the a an past half quarter " +
            // "the coming friday": the weekday went with the time and left these behind.
            "coming following upcoming starting beginning some other " +
            "due of but between through than"
        ).split(" ").toSet()
    private val SPELLED_ORDINALS = (
        "first second third fourth fifth sixth seventh eighth ninth tenth eleventh twelfth " +
            "thirteenth fourteenth fifteenth sixteenth seventeenth eighteenth nineteenth " +
            "twentieth thirtieth"
        ).split(" ").toSet()
    /** "turn on the heater": an "on" after one of these belongs to the verb, not to a date. */
    private val VERBS_WITH_ON = "turn switch put check".split(" ").toSet()

    /** "turn the lights on": a title starting with one of these may end in "on". */
    private val VERBS_ENDING_IN_ON = "turn switch put".split(" ").toSet()

    private val YEARLY_OCCASIONS = setOf("birthday", "anniversary")

    /** "the meeting is at 3pm": a title ending in one of these leaves the time to its own clause. */
    private val CLAUSE_VERBS = (
        "is are was were be been isn't aren't start starts begin begins open opens close closes end ends " +
            "land lands leave leaves arrive arrives depart departs"
        ).split(" ").toSet()

    /** A word without the punctuation around it or a possessive "'s". */
    fun bare(word: String): String =
        word.trim { !it.isLetterOrDigit() }.removeSuffix("'s")

    /** False if the title is empty, or holds what could be part of a time or a date. */
    fun isSafe(lower: List<String>): Boolean {
        val words = lower.map { bare(it) }.filter { it.isNotEmpty() }
        // Punctuation alone is not a title.
        if (words.isEmpty()) return false
        if (words.any { it in TIME_WORDS || it in RELATIVE_WORDS || CLOCK_OR_DATE.containsMatchIn(it) || hasDashedDate(it) }) {
            return false
        }
        if (words.zipWithNext().any { (first, second) -> first in BEFORE_A_NUMBER && isNumber(second) }) {
            return false
        }
        // "on christmas", "on rosh hashanah eve": probably a date.
        if (words.indices.any { isDateLikeOn(words, it) }) return false
        // "check on my birthday".
        val on = words.indexOf("on")
        if (on >= 0 && words.drop(on).any { it in YEARLY_OCCASIONS }) return false
        // "pay rent first friday": the weekday went with the time.
        if (isOrdinal(words.last())) return false
        // "the 25": a day of the month.
        if (words.size >= 2 && words[words.size - 2] == "the" && isNumber(words.last())) return false
        if (words.last() == "on" && words.first() in VERBS_ENDING_IN_ON) return true
        // Alone it is the thing to do: "remind me to leave".
        if (words.size > 1 && words.last() in CLAUSE_VERBS) return false
        // "the meeting's at 3pm": the same, contracted. Looks like "dana's", so that is refused too.
        if (words.size > 1 && lower.last().endsWith("'s")) return false
        return words.last() !in DANGLING
    }

    /** The words as the user spelled them, without a comma left before the time. */
    fun text(words: List<String>): String = words.joinToString(" ").trimEnd(',', ';', ' ')

    fun isNumber(word: String): Boolean =
        word.firstOrNull() in '0'..'9' || word in TimePhrase.NUMBER_WORDS

    /**
     * Whether dashed numbers in [word] read as a date or a range rather than a phone number:
     * they end in one or two digits ("25-12"), or in a year after such a group ("12-2026").
     */
    private fun hasDashedDate(word: String): Boolean = DASHED_NUMBERS.findAll(word).any { match ->
        val groups = match.value.split('-')
        val last = groups.last().length
        last <= 2 || (last == 4 && groups[groups.size - 2].length <= 2)
    }

    private fun isOrdinal(word: String): Boolean = word.substringAfterLast('-') in SPELLED_ORDINALS

    /** An "on" that belongs to no verb around it. */
    private fun isDateLikeOn(words: List<String>, at: Int): Boolean =
        words[at] == "on" &&
            words.getOrNull(at - 1) !in VERBS_WITH_ON &&
            !(at == words.lastIndex && words.first() in VERBS_ENDING_IN_ON)
}
