package com.phoneagent.app.reminder

import com.phoneagent.app.action.TimeText
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** The title of a reminder's notification: a late one says when it was due. */
object ReminderHeading {
    private val LATE = Duration.ofMinutes(5)

    fun of(due: Instant?, now: Instant, zone: ZoneId = ZoneId.systemDefault()): String =
        if (due == null || now.isBefore(due + LATE)) {
            "Reminder"
        } else {
            "Missed reminder (${TimeText.format(due.atZone(zone).toOffsetDateTime(), zone)})"
        }
}
