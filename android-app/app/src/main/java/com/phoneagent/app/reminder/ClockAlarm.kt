package com.phoneagent.app.reminder

import java.time.OffsetDateTime
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/**
 * Which reminders the Clock app can hold. It is given an hour and a minute and
 * rings the next time they come round, so it can't be given a later day.
 */
object ClockAlarm {
    /** Closer than this, the minute may have started before the Clock app gets it: it would ring tomorrow. */
    private const val MIN_LEAD_SECONDS = 10L

    /** The minute to give the Clock app for [time], or null if it would ring at another moment. */
    fun minuteFor(time: OffsetDateTime, now: ZonedDateTime): ZonedDateTime? {
        val minute = time.toInstant().plusSeconds(30).truncatedTo(ChronoUnit.MINUTES).atZone(now.zone)
        if (minute.isBefore(now.plusSeconds(MIN_LEAD_SECONDS))) return null

        val local = now.toLocalDateTime()
        val today = local.toLocalDate().atTime(minute.toLocalTime())
        val rings = if (today.isAfter(local)) today else today.plusDays(1)
        // A wall-clock time that a clock change repeats could ring at either one.
        val isOneMoment = now.zone.rules.getValidOffsets(rings).size == 1
        return minute.takeIf { isOneMoment && rings == it.toLocalDateTime() }
    }
}
