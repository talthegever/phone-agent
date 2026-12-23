package com.phoneagent.app.rules

import com.phoneagent.app.intent.ActionIntent
import com.phoneagent.app.intent.ActionIntent.CreateCalendarEvent
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class PhoneRulesEventTest {
    // A Sunday.
    private val now = ZonedDateTime.parse("2026-11-15T18:10:00+02:00[Asia/Jerusalem]")

    private fun at(time: String) = OffsetDateTime.parse("2026-${time}:00+02:00")

    private fun event(title: String, start: String, end: String? = null) =
        CreateCalendarEvent(title, at(start), end?.let { at(it) })

    private fun check(table: List<Pair<String, ActionIntent?>>) {
        val failures = table.mapNotNull { (command, expected) ->
            val actual = PhoneRules.parse(command, now)
            if (actual == expected) null else "'$command': expected $expected, got $actual"
        }
        assertEquals(emptyList<String>(), failures)
    }

    private fun checkNull(commands: List<String>) = check(commands.map { it to null })

    @Test
    fun eventsParse() {
        check(
            listOf(
                "add a dentist appointment tomorrow at 3pm" to event("dentist appointment", "11-16T15:00"),
                "schedule lunch with dana on wednesday at noon" to event("lunch with dana", "11-18T12:00"),
                "meeting with yossi tomorrow from 2pm to 3:30pm" to
                    event("meeting with yossi", "11-16T14:00", "11-16T15:30"),
                "set up a meeting with Dana tomorrow at 3 p.m." to event("meeting with Dana", "11-16T15:00"),
                "add yoga to my calendar tomorrow at 7am" to event("yoga", "11-16T07:00"),
                "add yoga tomorrow at 7am to my calendar" to event("yoga", "11-16T07:00"),
                "add to my calendar yoga tomorrow at 7am" to event("yoga", "11-16T07:00"),
                "add dinner with dana at 7" to event("dinner with dana", "11-15T19:00"),
            ),
        )
    }

    @Test
    fun forBeforeTheTimeAndNewMeetingsParse() {
        check(
            listOf(
                "schedule a meeting with dana for tomorrow at 3pm" to event("meeting with dana", "11-16T15:00"),
                "schedule a new meeting with dana tomorrow at 3pm" to
                    event("new meeting with dana", "11-16T15:00"),
                "add yoga to my calendar for tomorrow at 7am" to event("yoga", "11-16T07:00"),
                "schedule a meeting with dana, tomorrow at 3pm" to event("meeting with dana", "11-16T15:00"),
            ),
        )
    }

    @Test
    fun everythingElseIsLeftToTheServer() {
        checkNull(
            listOf(
                "please add to my calendar tomorrow morning",
                "add to my calendar tomorrow at 3pm",
                "add an event to my calendar tomorrow at 3pm",
                "create an event tomorrow at 3pm",
                "add a dentist appointment tomorrow",
                "add a dentist appointment tomorrow at 3",
                "schedule a 30 minute meeting tomorrow at 3pm",
                "schedule lunch tomorrow at noon for an hour",
                "cancel my meeting tomorrow at 3pm",
                "meeting with yossi moved to tomorrow at 3pm",
                "meeting with yossi cancelled tomorrow at 3pm",
                "call with dana tomorrow at 3pm",
                "add milk at 3pm",
                "schedule a recurring meeting with dana tomorrow at 9am",
                "meeting with yossi delayed tomorrow at 3pm",
                "meeting with yossi finished tomorrow at 3pm",
                "meeting with yossi confirmed tomorrow at 3pm",
                "meeting with yossi ran tomorrow at 3pm",
                "meeting with yossi went tomorrow at 3pm",
                "schedule a party with dana 12/25-12/27 at 7pm",
                "schedule a meeting with dana 7.30-8.30 at 7pm",
                "schedule a party with dana 25.12-27.12 at 7pm",
                "schedule a party with dana 25/12/26-27/12/26 at 7pm",
                "add , to my calendar tomorrow at 7am",
                "schedule lunch for 2",
                "add a new event to my calendar tomorrow at 3pm",
                "add a new reminder to my calendar tomorrow at 8am",
                "add another event to my calendar tomorrow at 3pm",
                "meeting with yossi called off tomorrow at 3pm",
                "meeting with yossi starts tomorrow at 3pm",
                "meeting with yossi ends tomorrow at 3pm",
                "meeting with yossi pushed tomorrow at 3pm",
                "add milk to the shopping list at 3pm",
                "add dinner to the shopping list at 5pm",
                "schedule a text message to dana about lunch at 5pm",
                "add a reminder to my calendar tomorrow at 8am",
                "schedule a meeting every friday at 9am",
                "schedule a meeting with dana tomorrow from 3pm to 2pm",
                "schedule a meeting tomorrow at 3pm and call mom",
            ),
        )
    }

    @Test
    fun daysAndDatesTheTimeDidNotConsumeAreNotSwallowed() {
        checkNull(
            listOf(
                "add lunch with dana the day after tomorrow at noon",
                "schedule a meeting with dana a week from friday at 3pm",
                "meeting with dana tomorrow and friday at 3pm",
                "meeting with dana fridays at 3pm",
                "schedule a meeting with dana weekdays at 9am",
                "add dinner with dana on my mom's birthday at 7pm",
                "meeting at 3pm on december 5",
                "add meeting on fifth with dana at 3pm",
                "add dinner with dana the 25 at 7pm",
                "add yoga everyday tomorrow at 7am to my calendar",
            ),
        )
    }
}
