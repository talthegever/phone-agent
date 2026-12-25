package com.phoneagent.app.rules

import com.phoneagent.app.intent.ActionIntent
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import java.util.Locale

/** Calendar events: "add/create/schedule/set up TITLE WHEN", or "meeting with ... WHEN". */
internal object EventRule {
    private val VERBS = setOf("add", "create", "schedule")

    /** Speech recognition often writes "add lunch at 1" as "at lunch at 1:00". */
    private const val MISHEARD_ADD = "at"
    private val ARTICLES = setOf("a", "an", "the", "my")
    private val NOUNS = (
        "appointment meeting lunch dinner breakfast brunch call interview lesson class party date " +
            "session visit"
        ).split(" ").toSet()

    private val NOT_FIRST = "event reminder alarm timer note task it this that something".split(" ").toSet()

    /** A sentence with one of these talks about an event rather than creating one. */
    private val ABOUT_AN_EVENT = (
        "cancel canceled cancelled cancelling move moved postpone postponed reschedule rescheduled " +
            "delete remove change changed is isn't was wasn't"
        ).split(" ").toSet()

    /** Without a verb, these make the sentence a report about an event. */
    private val NEWS_ABOUT_AN_EVENT = "called off start starts started end ends ended pushed delayed finished confirmed ran went".split(" ").toSet()

    private val FILLERS = setOf("new", "another")

    private val HEAD_ENDS = setOf("with", "at", "for", "about")
    private const val MAX_HEAD_WORDS = 4

    /** Before this hour an event is asked about, unless its am or pm was said. */
    private const val NIGHT_ENDS = 6

    /** [night] is set when the time is a guess worth checking: at night, and nobody said am. */
    private class Found(val title: String, val time: TimeSpan, val night: Halves?)

    fun match(s: Sentence, now: ZonedDateTime): ActionIntent.CreateCalendarEvent? =
        find(s, now)?.takeIf { it.night == null }?.let { event(it.title, it.time.start, it.time.end) }

    /** "add lunch with dana at 1", said in the evening: 1 at night is next, but probably not meant. */
    fun question(s: Sentence, now: ZonedDateTime): AmOrPm? {
        val found = find(s, now) ?: return null
        val halves = found.night ?: return null
        val hour = halves.am.hour.let { if (it == 0) 12 else it }
        val clock = if (halves.am.minute == 0) "$hour" else "$hour:%02d".format(Locale.ROOT, halves.am.minute)
        return AmOrPm("$clock AM or $clock PM?", event(found.title, halves.am), event(found.title, halves.pm))
    }

    private fun event(title: String, start: OffsetDateTime, end: OffsetDateTime? = null) =
        ActionIntent.CreateCalendarEvent(title, start, end)

    private fun find(s: Sentence, now: ZonedDateTime): Found? {
        val verbLength = when {
            s.lower.first() in VERBS || s.lower.first() == MISHEARD_ADD -> 1
            s.lower.first() == "set" && s.lower.getOrNull(1) == "up" -> 2
            else -> 0
        }
        var from = verbLength
        var to = s.lower.size
        var inCalendar = false
        if (verbLength > 0) {
            if (CalendarPhrase.startsAt(s.lower, from)) {
                from += CalendarPhrase.LENGTH
                inCalendar = true
            } else if (CalendarPhrase.startsAt(s.lower, to - CalendarPhrase.LENGTH)) {
                to -= CalendarPhrase.LENGTH
                inCalendar = true
            }
            if (s.lower.getOrNull(from) in ARTICLES) from++
        }

        val split = Title.split(s.lower, from, to) { TimePhrase.span(it, now) } ?: return null
        var end = split.end
        // "for tomorrow at 3pm": the time parses without the "for", so it is not part of the title.
        if (end > from && s.lower[end - 1] == "for") end--
        // The calendar can also be named between the title and the time.
        val before = end - CalendarPhrase.LENGTH
        if (verbLength > 0 && !inCalendar && before >= from && CalendarPhrase.startsAt(s.lower, before)) {
            end = before
            inCalendar = true
        }

        val title = s.lower.subList(from, end)
        if (!Title.isSafe(title)) return null
        val bare = title.map { Title.bare(it) }
        // "a new event" names no event any more than "an event" does.
        val named = bare.dropWhile { it in FILLERS }.firstOrNull() ?: return null
        // "add a add a dentist appointment": a false start, which Repeats takes out.
        if (named == "set" || bare.any { it in VERBS }) return null
        if (named in NOT_FIRST || bare.any { it in ABOUT_AN_EVENT }) return null
        if (verbLength == 0 && bare.any { it in NEWS_ABOUT_AN_EVENT }) return null
        val isEvent = when {
            verbLength == 0 -> isNounPhrase(title)
            inCalendar && s.lower.first() != MISHEARD_ADD -> true
            else -> isHeadedByNoun(title)
        }
        if (!isEvent) return null
        val night = if (split.time.start.hour < NIGHT_ENDS) {
            TimePhrase.halves(s.lower.subList(split.end, to), now)
        } else {
            null
        }
        return Found(Title.text(s.words.subList(from, end)), split.time, night)
    }

    /** NOUN or "NOUN with ...". Without a verb "call ..." is a request to call someone. */
    private fun isNounPhrase(title: List<String>): Boolean =
        title.first() in NOUNS && title.first() != "call" && (title.size == 1 || title[1] == "with")

    /** A few words ending in a noun, so that "add milk to the list" is not an event. */
    private fun isHeadedByNoun(title: List<String>): Boolean {
        val head = title.takeWhile { it !in HEAD_ENDS }
        return head.size <= MAX_HEAD_WORDS && head.lastOrNull() in NOUNS && "to" !in title
    }
}
