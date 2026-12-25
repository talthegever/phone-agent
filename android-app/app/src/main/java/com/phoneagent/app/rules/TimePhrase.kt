package com.phoneagent.app.rules

import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

internal data class TimeSpan(val start: OffsetDateTime, val end: OffsetDateTime?)

/** The am and pm readings of one bare clock. */
internal data class Halves(val am: OffsetDateTime, val pm: OffsetDateTime)

/** Spoken time phrases. Every word must be part of the phrase, or the answer is null. */
internal object TimePhrase {
    /** The number words the rules know. */
    val NUMBER_WORDS: Map<String, Int> = mapOf(
        "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6,
        "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10, "eleven" to 11, "twelve" to 12,
        "fifteen" to 15, "twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50,
    )

    private val AMOUNT = Regex("[0-9]{1,3}")
    private val MINUTE_UNITS = setOf("minute", "minutes", "min", "mins")
    private val HOUR_UNITS = setOf("hour", "hours", "hr", "hrs")

    private val MERIDIEMS = setOf("am", "pm", "a.m.", "p.m.", "a.m", "p.m")
    private val MERIDIEM_CLOCK = Regex("([0-9]{1,2})(?::([0-9]{2}))?(am|pm|a\\.m\\.?|p\\.m\\.?)")
    private val FULL_CLOCK = Regex("([0-9]{1,2}):([0-9]{2})")
    private val BARE_CLOCK = Regex("([1-9]|1[0-2])(?::([0-9]{2}))?")

    /** A spoken clock: one reading when explicit, the am and pm readings when bare. */
    private data class Clock(val readings: List<LocalTime>) {
        val explicit get() = readings.size == 1
    }

    /** A clock and how many words it took. */
    private data class Parsed(val clock: Clock, val length: Int)

    /** One point in time, or null unless every word is part of it. [words] are lowercase tokens. */
    fun moment(words: List<String>, now: ZonedDateTime): OffsetDateTime? = when (words.firstOrNull()) {
        null -> null
        "in" -> relative(words.drop(1), now)
        "at" -> atMoment(words.drop(1), now)
        else -> dayMoment(words, now)
    }

    /** A moment (end = null) or a from-to range. */
    fun span(words: List<String>, now: ZonedDateTime): TimeSpan? =
        moment(words, now)?.let { TimeSpan(it, null) } ?: range(words, now)

    /** "at CLOCK" and nothing more, with no am or pm: when that clock next comes round in each half of the day. */
    fun halves(words: List<String>, now: ZonedDateTime): Halves? {
        if (words.firstOrNull() != "at") return null
        val (clock, length) = clock(words.drop(1)) ?: return null
        if (clock.explicit || length != words.size - 1) return null
        val (am, pm) = clock.readings.map { next(listOf(it), now) ?: return null }
        return Halves(am, pm)
    }

    /** [word] as a time of day that needs no am or pm added, or null. */
    fun clockTime(word: String): LocalTime? =
        if (word == "midnight") LocalTime.MIDNIGHT else explicitClock(word)?.readings?.single()

    private fun relative(words: List<String>, now: ZonedDateTime): OffsetDateTime? {
        val duration = duration(words) ?: return null
        // Duration arithmetic on a ZonedDateTime is real elapsed time, across clock changes too.
        return now.plus(duration).truncatedTo(ChronoUnit.SECONDS).toOffsetDateTime()
    }

    private fun duration(words: List<String>): Duration? {
        when (words.joinToString(" ")) {
            "a minute" -> return Duration.ofMinutes(1)
            "an hour" -> return Duration.ofHours(1)
            "half an hour" -> return Duration.ofMinutes(30)
            "an hour and a half" -> return Duration.ofMinutes(90)
        }
        if (words.size == 2) {
            val amount = amount(words[0]) ?: return null
            return when (words[1]) {
                in MINUTE_UNITS -> Duration.ofMinutes(amount)
                in HOUR_UNITS -> Duration.ofHours(amount)
                else -> null
            }
        }
        // Hours, optional "and", minutes.
        val minutesAt = when {
            words.size == 4 -> 2
            words.size == 5 && words[2] == "and" -> 3
            else -> return null
        }
        if (words[1] !in HOUR_UNITS || words[minutesAt + 1] !in MINUTE_UNITS) return null
        val hours = amount(words[0]) ?: return null
        val minutes = amount(words[minutesAt]) ?: return null
        return Duration.ofHours(hours).plusMinutes(minutes)
    }

    private fun amount(word: String): Long? {
        val value = NUMBER_WORDS[word] ?: word.takeIf { AMOUNT.matches(it) }?.toInt()
        return value?.takeIf { it >= 1 }?.toLong()
    }

    /** What follows a leading "at": midnight, a clock, or an explicit clock and then a day. */
    private fun atMoment(words: List<String>, now: ZonedDateTime): OffsetDateTime? {
        if (words == listOf("midnight")) return next(listOf(LocalTime.MIDNIGHT), now)
        val (clock, length) = clock(words) ?: return null
        val rest = words.drop(length)
        if (rest.isEmpty()) return next(clock.readings, now)
        if (!clock.explicit) return null
        val date = day(rest, now) ?: return null
        return resolve(date.atTime(clock.readings.single()), now)
    }

    /** A day, an optional "at", and an explicit clock. */
    private fun dayMoment(words: List<String>, now: ZonedDateTime): OffsetDateTime? {
        val dayLength = if (words.first() == "on") 2 else 1
        val date = day(words.take(dayLength), now) ?: return null
        var rest = words.drop(dayLength)
        if (rest.firstOrNull() == "at") rest = rest.drop(1)
        val (clock, length) = clock(rest) ?: return null
        if (!clock.explicit || length != rest.size) return null
        return resolve(date.atTime(clock.readings.single()), now)
    }

    /** [day] from clock to clock [day], with at most one day. */
    private fun range(words: List<String>, now: ZonedDateTime): TimeSpan? {
        val from = words.indexOf("from")
        if (from < 0) return null
        var date = if (from == 0) null else day(words.take(from), now) ?: return null

        var rest = words.drop(from + 1)
        val (startClock, startLength) = clock(rest) ?: return null
        rest = rest.drop(startLength)
        if (rest.firstOrNull() !in setOf("to", "until", "till")) return null
        rest = rest.drop(1)
        val (endClock, endLength) = clock(rest) ?: return null
        rest = rest.drop(endLength)
        if (!startClock.explicit || !endClock.explicit) return null
        if (rest.isNotEmpty()) {
            if (date != null) return null
            date = day(rest, now) ?: return null
        }

        val startTime = startClock.readings.single()
        val start = if (date == null) {
            next(listOf(startTime), now)
        } else {
            resolve(date.atTime(startTime), now)
        } ?: return null
        val end = resolve(start.toLocalDate().atTime(endClock.readings.single()), now) ?: return null
        return if (end.isAfter(start)) TimeSpan(start, end) else null
    }

    /** "today", "tomorrow", a weekday or "on" + weekday; the words must be nothing else. */
    private fun day(words: List<String>, now: ZonedDateTime): LocalDate? {
        val today = now.toLocalDate()
        if (words == listOf("today")) return today
        if (words == listOf("tomorrow")) return today.plusDays(1)
        val name = when {
            words.size == 1 -> words[0]
            words.size == 2 && words[0] == "on" -> words[1]
            else -> return null
        }
        val weekday = DayOfWeek.values().firstOrNull { it.name.lowercase() == name } ?: return null
        val ahead = (weekday.value - today.dayOfWeek.value + 7) % 7
        // Said on that same weekday it could mean today or next week.
        return if (ahead == 0) null else today.plusDays(ahead.toLong())
    }

    /** A clock at the start of [words]: two words if the second belongs to it, else one. */
    private fun clock(words: List<String>): Parsed? {
        val first = words.firstOrNull() ?: return null
        val second = words.getOrNull(1)
        if (second in MERIDIEMS) {
            explicitClock(first + second)?.let { return Parsed(it, 2) }
        }
        if (second == "o'clock") {
            bareClock(first)?.let { return Parsed(it, 2) }
        }
        val single = explicitClock(first) ?: bareClock(first) ?: return null
        return Parsed(single, 1)
    }

    private fun explicitClock(word: String): Clock? {
        if (word == "noon") return Clock(listOf(LocalTime.NOON))
        MERIDIEM_CLOCK.matchEntire(word)?.let { match ->
            val (hourText, minuteText, meridiem) = match.destructured
            val hour = hourText.toInt()
            val minute = minuteText.ifEmpty { "0" }.toInt()
            if (hour !in 1..12 || minute > 59) return null
            val offset = if (meridiem.startsWith("p")) 12 else 0
            return Clock(listOf(LocalTime.of(hour % 12 + offset, minute)))
        }
        val match = FULL_CLOCK.matchEntire(word) ?: return null
        val (hourText, minuteText) = match.destructured
        val hour = hourText.toInt()
        val minute = minuteText.toInt()
        if ((hour != 0 && hour !in 13..23) || minute > 59) return null
        return Clock(listOf(LocalTime.of(hour, minute)))
    }

    private fun bareClock(word: String): Clock? {
        val hour: Int
        val minute: Int
        val spoken = NUMBER_WORDS[word]
        if (spoken != null) {
            hour = spoken
            minute = 0
        } else {
            val match = BARE_CLOCK.matchEntire(word) ?: return null
            hour = match.groupValues[1].toInt()
            minute = match.groupValues[2].ifEmpty { "0" }.toInt()
        }
        if (hour > 12 || minute > 59) return null
        return Clock(listOf(LocalTime.of(hour % 12, minute), LocalTime.of(hour % 12 + 12, minute)))
    }

    /** The first time any of [readings] comes round strictly after [now]. */
    private fun next(readings: List<LocalTime>, now: ZonedDateTime): OffsetDateTime? {
        val today = now.toLocalDate()
        val earliest = readings
            .flatMap { listOf(today.atTime(it), today.plusDays(1).atTime(it)) }
            .filter { isAfter(it, now) }
            .minOrNull() ?: return null
        return resolve(earliest, now)
    }

    /** Whether any occurrence of [local] is still to come: it happens twice when the clocks fall back. */
    private fun isAfter(local: LocalDateTime, now: ZonedDateTime): Boolean {
        val offsets = now.zone.rules.getValidOffsets(local)
        // A time the clocks skip has no instant, so compare wall clocks.
        if (offsets.isEmpty()) return local.isAfter(now.toLocalDateTime())
        return offsets.any { local.toInstant(it).isAfter(now.toInstant()) }
    }

    /** Null for a wall-clock time that a clock change skips or repeats: it names no single moment. */
    private fun resolve(local: LocalDateTime, now: ZonedDateTime): OffsetDateTime? {
        val offset = now.zone.rules.getValidOffsets(local).singleOrNull() ?: return null
        return local.atOffset(offset)
    }
}
