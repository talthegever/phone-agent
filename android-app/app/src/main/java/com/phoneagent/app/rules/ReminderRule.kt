package com.phoneagent.app.rules

import com.phoneagent.app.intent.ActionIntent
import java.time.OffsetDateTime
import java.time.ZonedDateTime

/** "remind me ..." and "set a reminder ...", with the title before the time or after it. */
internal object ReminderRule {
    private val VERBS = setOf("set", "create", "add")

    fun match(s: Sentence, now: ZonedDateTime): ActionIntent.CreateReminder? {
        val verb = s.lower.first()
        if (verb == "remind") {
            if (!isRemindMe(s, 0)) return null
            val at = afterRemindMe(s)
            return if (s.lower.getOrNull(at) == "to") titleFirst(s, at + 1, now) else timeFirst(s, at, now, false)
        }
        if (verb !in VERBS) return null
        var at = if (s.lower.getOrNull(1) == "a") 2 else 1
        if (s.lower.getOrNull(at) != "reminder") return null
        at++
        // "add a reminder ... to my calendar" is not a reminder called "my calendar".
        if ((at until s.lower.size).any { CalendarPhrase.startsAt(s.lower, it) }) return null
        return if (s.lower.getOrNull(at) == "to") titleFirst(s, at + 1, now) else timeFirst(s, at, now, true)
    }

    private fun isRemindMe(s: Sentence, at: Int): Boolean =
        s.lower.getOrNull(at) == "remind" && s.lower.getOrNull(at + 1) == "me"

    /**
     * The index after the opening "remind me". A false start is transcribed as
     * it was said, so "remind me (to) remind me ..." counts as one opening.
     */
    private fun afterRemindMe(s: Sentence): Int {
        var at = 2
        while (true) {
            val next = if (s.lower.getOrNull(at) == "to") at + 1 else at
            if (!isRemindMe(s, next)) return at
            at = next + 2
        }
    }

    /** TITLE WHEN, from the word at [from]. */
    private fun titleFirst(s: Sentence, from: Int, now: ZonedDateTime): ActionIntent.CreateReminder? {
        val split = Title.split(s.lower, from, s.lower.size) { TimePhrase.moment(it, now) } ?: return null
        return reminder(s, from, split.end, split.time)
    }

    /** WHEN to TITLE, from the word at [from]. */
    private fun timeFirst(
        s: Sentence,
        from: Int,
        now: ZonedDateTime,
        forAllowed: Boolean,
    ): ActionIntent.CreateReminder? {
        val to = (from until s.lower.size).firstOrNull { s.lower[it] == "to" } ?: return null
        val words = s.lower.subList(from, to)
        val time = if (forAllowed && words.firstOrNull() == "for") {
            // "for tomorrow at 8am" drops the "for"; in "for 6pm" it stands for "at".
            val rest = words.drop(1)
            TimePhrase.moment(rest, now) ?: TimePhrase.moment(listOf("at") + rest, now)
        } else {
            TimePhrase.moment(words, now)
        } ?: return null
        // "at ten to six": the first "to" was part of the clock.
        val first = s.lower.getOrNull(to + 1) ?: return null
        if (Title.isNumber(Title.bare(first))) return null
        return reminder(s, to + 1, s.lower.size, time)
    }

    private fun reminder(s: Sentence, from: Int, to: Int, time: OffsetDateTime): ActionIntent.CreateReminder? {
        if (!Title.isSafe(s.lower.subList(from, to))) return null
        return ActionIntent.CreateReminder(Title.text(s.words.subList(from, to)), time)
    }
}
