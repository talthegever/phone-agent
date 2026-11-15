package com.phoneagent.app.action

import java.time.OffsetDateTime

/**
 * Guards CreateReminder / CreateCalendarEvent against a time that has
 * already gone by. A reminder scheduled in the past fires immediately,
 * which looks like success but is almost always a misresolved time ("at 6"
 * read as 6am when it is already afternoon). Reporting it is the
 * deterministic alternative to guessing what was meant.
 */
object PastTime {
    /** Slack for the seconds a command spends in transit and being parsed. */
    const val TOLERANCE_SECONDS = 60L

    fun isPast(time: OffsetDateTime, now: OffsetDateTime = OffsetDateTime.now()): Boolean =
        time.toInstant().isBefore(now.toInstant().minusSeconds(TOLERANCE_SECONDS))
}
