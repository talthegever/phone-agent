package com.phoneagent.app.reminder

import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class ReminderHeadingTest {
    private val due = Instant.parse("2026-11-15T16:30:00Z")
    private fun heading(due: Instant?, now: Instant) = ReminderHeading.of(due, now, ZoneId.of("Asia/Jerusalem"))

    @Test
    fun onTimeOrSlightlyLateIsAPlainReminder() {
        assertEquals("Reminder", heading(due, due))
        assertEquals("Reminder", heading(due, due.plusSeconds(299)))
    }

    @Test
    fun aLateReminderSaysWhenItWasDue() {
        assertEquals("Missed reminder (Sun 15 Nov, 18:30)", heading(due, due.plusSeconds(300)))
    }

    @Test
    fun anUnknownDueTimeIsAPlainReminder() {
        assertEquals("Reminder", heading(null, due))
    }
}
