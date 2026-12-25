package com.phoneagent.app.rules

import com.phoneagent.app.intent.ActionIntent.CreateCalendarEvent
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

/** Seen on the phone, 2026-12-25: "add lunch at 1" is often transcribed as "at lunch at 1:00". */
class PhoneRulesHeardTest {
    private val now = ZonedDateTime.parse("2026-12-25T14:38:00+02:00[Asia/Jerusalem]")

    private fun event(title: String, time: String) =
        CreateCalendarEvent(title, OffsetDateTime.parse("2026-$time:00+02:00"), null)

    @Test
    fun atBeforeAnEventIsAdd() {
        assertEquals(event("dentist appointment", "12-26T15:00"), PhoneRules.parse("at a dentist appointment tomorrow at 3 p.m.", now))
        assertEquals(
            AmOrPm("1 AM or 1 PM?", event("lunch", "12-26T01:00"), event("lunch", "12-26T13:00")),
            PhoneRules.question("at lunch at 1:00", now),
        )
    }

    @Test
    fun otherSentencesWithAtStayUnmatched() {
        listOf(
            "at 1", "at 9pm", "at lunch", "at home at 9pm", "at the office tomorrow at 9am", "at my calendar at 9pm",
            "at 9pm remind me to test", "had lunch at 1:00", "at lunch dana called at 3pm",
        ).forEach {
            assertEquals(it, null, PhoneRules.parse(it, now))
            assertEquals(it, null, PhoneRules.question(it, now))
        }
    }
}
