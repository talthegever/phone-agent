package com.phoneagent.app.rules

import com.phoneagent.app.intent.ActionIntent
import java.time.ZonedDateTime

/**
 * Commands understood on the phone, with no server. A rule matches the whole
 * sentence or not at all; null means "ask the server".
 */
object PhoneRules {
    private val PHONE_NUMBER = Regex("\\+?[0-9 ()-]+")
    private val PHONE_DIGITS = 3..15

    private val CONTACT_WORD = Regex("[\\p{L}\\p{M}'.-]+")
    private val APP_WORD = Regex("[\\p{L}\\p{M}0-9'.+&-]+")
    private const val MAX_NAME_WORDS = 4

    /** Words that may end in "." inside a name, besides an initial. */
    private val ABBREVIATIONS = "dr mr mrs ms st jr sr".split(" ").toSet()

    /** After the first word of a name these ask for something more: "open youtube play ...". */
    private val REQUEST_VERBS = "play message search text send cancel stop".split(" ").toSet()

    /** Words that make what follows a longer request rather than a name. */
    private val NOT_IN_A_NAME = (
        "a an and or but then to for from in on at with by if when while after before until till " +
            "unless instead not no don't never wait it this that these those me my him her them us " +
            "up off out back again now later soon please today tomorrow tonight yesterday morning " +
            "afternoon evening noon midnight every next " +
            "his your our their via using thanks urgently asap tmrw weekend daily weekly"
        ).split(" ").toSet()
    private val NOT_IN_A_CONTACT = NOT_IN_A_NAME + TimePhrase.NUMBER_WORDS.keys + setOf("the", "of", "zero")

    /**
     * What [text] asks for. The sentence is read as it was heard, and only if no
     * rule matches it, again with its repeats taken out one by one.
     */
    fun parse(text: String, now: ZonedDateTime): ActionIntent? = read(text, now) as? ActionIntent

    /** The question to ask first, for a sentence that is clear except for am or pm. [parse] is null for it. */
    fun question(text: String, now: ZonedDateTime): AmOrPm? = read(text, now) as? AmOrPm

    /**
     * For an app or a contact, the same command with a repeat taken out, or null.
     * "open chrome chrome" could be a name, so it is only to be tried when nothing has it.
     */
    fun alternative(text: String, now: ZonedDateTime): ActionIntent? {
        val first = parse(text, now)
        if (first !is ActionIntent.OpenApp && first !is ActionIntent.Call) return null
        return Repeats.versions(text)
            .mapNotNull { match(it, now) }
            .firstOrNull { it != first && it::class == first::class }
    }

    /** The first version of [text] that is a command or a question: an [ActionIntent] or an [AmOrPm]. */
    private fun read(text: String, now: ZonedDateTime): Any? =
        Repeats.versions(text).firstNotNullOfOrNull { version ->
            match(version, now) ?: Sentence.of(version)?.let { EventRule.question(it, now) }
        }

    private fun match(text: String, now: ZonedDateTime): ActionIntent? {
        val sentence = Sentence.of(text) ?: return null
        return openOrClose(sentence)
            ?: call(sentence)
            ?: ReminderRule.match(sentence, now)
            ?: EventRule.match(sentence, now)
    }

    private fun openOrClose(sentence: Sentence): ActionIntent? {
        val verb = sentence.lower.first()
        if (verb != "open" && verb != "launch" && verb != "close") return null
        var from = 1
        var to = sentence.words.size
        if (sentence.lower.getOrNull(from) == "the") from++
        if (to > from && sentence.lower[to - 1].let { it == "app" || it == "application" }) to--
        val name = name(sentence, from, to, APP_WORD, NOT_IN_A_NAME) ?: return null
        return if (verb == "close") ActionIntent.CloseApp(name) else ActionIntent.OpenApp(name)
    }

    private fun call(sentence: Sentence): ActionIntent? {
        val verb = sentence.lower.first()
        if (verb != "call" && verb != "dial") return null
        val rest = sentence.words.drop(1).joinToString(" ")
        if (PHONE_NUMBER.matches(rest)) {
            val digits = rest.filter { it in '0'..'9' }
            if (digits.length in PHONE_DIGITS) {
                val plus = if (rest.startsWith("+")) "+" else ""
                return ActionIntent.Call(null, plus + digits)
            }
        }
        val name = name(sentence, 1, sentence.words.size, CONTACT_WORD, NOT_IN_A_CONTACT) ?: return null
        return ActionIntent.Call(name, null)
    }

    /** The words from [from] until [to] as a name in the user's spelling, or null if they are not one. */
    private fun name(sentence: Sentence, from: Int, to: Int, word: Regex, blocked: Set<String>): String? {
        if (to - from !in 1..MAX_NAME_WORDS) return null
        val words = sentence.words.subList(from, to)
        if (!words.all { isNameWord(it, word) }) return null
        val lower = sentence.lower.subList(from, to)
        if (lower.any { it in blocked }) return null
        // As the first word these can be a name ("April", "call recorder"); later they are not part of one.
        val later = lower.drop(1).map { it.trimEnd('.') }
        // "google play" and "google play store" are apps, so "play" may end a name or come before "store".
        val app = later.takeLast(2) == listOf("play", "store") || later.lastOrNull() == "play"
        val checked = if (app) later - "play" else later
        if (checked.any { isDayMonthOrVerb(it) }) return null
        return words.joinToString(" ")
    }

    /** [allowed] has no digits for contacts, so for them "letter or digit" means a letter. */
    private fun isNameWord(word: String, allowed: Regex): Boolean =
        allowed.matches(word) &&
            word.any { it.isLetterOrDigit() } &&
            (!word.endsWith(".") || isAbbreviation(word.dropLast(1)))

    private fun isAbbreviation(word: String): Boolean =
        word.lowercase() in ABBREVIATIONS || (word.length == 1 && word[0].isLetter())

    private fun isDayMonthOrVerb(word: String): Boolean =
        word in CalendarWords.ALL || word in Sentence.VERBS || word in REQUEST_VERBS
}
