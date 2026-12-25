package com.phoneagent.app.rules

import com.phoneagent.app.intent.ActionIntent
import com.phoneagent.app.intent.ActionIntent.Call
import com.phoneagent.app.intent.ActionIntent.CreateCalendarEvent
import com.phoneagent.app.intent.ActionIntent.CreateReminder
import com.phoneagent.app.intent.ActionIntent.OpenApp
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

/** The sentence as it was heard is tried first, then with its repeats taken out. */
class PhoneRulesRepeatTest {
    // A Sunday.
    private val now = ZonedDateTime.parse("2026-11-15T18:10:00+02:00[Asia/Jerusalem]")

    private fun at(time: String) = OffsetDateTime.parse("2026-$time:00+02:00")
    private fun reminder(title: String, time: String) = CreateReminder(title, at(time))
    private fun event(title: String, time: String) = CreateCalendarEvent(title, at(time), null)

    private fun check(rule: (String) -> ActionIntent?, table: List<Pair<String, ActionIntent?>>) {
        val failures = table.mapNotNull { (command, expected) ->
            val actual = rule(command)
            if (actual == expected) null else "'$command': expected $expected, got $actual"
        }
        assertEquals(emptyList<String>(), failures)
    }

    private fun checkParse(vararg table: Pair<String, ActionIntent?>) =
        check({ PhoneRules.parse(it, now) }, table.toList())

    @Test
    fun repeatsAreTakenOut() = checkParse(
        "remind me remind me to test in 2 minutes" to reminder("test", "11-15T18:12"),
        "remind me to remind me to test in 2 minutes" to reminder("test", "11-15T18:12"),
        "remind me to test to test in in 2 minutes" to reminder("test", "11-15T18:12"),
        "remind me to to test in 2 2 minutes" to null,
        "remind me to test in 2 minutes in 2 minutes" to reminder("test", "11-15T18:12"),
        "remind me to test in 2 minutes remind me to test in 2 minutes" to reminder("test", "11-15T18:12"),
        "remind me, remind me to test in 2 minutes" to reminder("test", "11-15T18:12"),
        "set a set a reminder to test at 9pm" to reminder("test", "11-15T21:00"),
        "add a add a dentist appointment tomorrow at 3pm" to event("dentist appointment", "11-16T15:00"),
        "add lunch tomorrow tomorrow at 1pm" to event("lunch", "11-16T13:00"),
        "open chrome open chrome" to OpenApp("chrome"),
        "call mom call mom" to Call("mom", null),
    )

    @Test
    fun aRepeatThatIsMeantStays() = checkParse(
        "remind me to say bye bye at 9pm" to reminder("say bye bye", "11-15T21:00"),
        "remind me remind me to say bye bye at 9pm" to reminder("say bye bye", "11-15T21:00"),
        "remind me to call 555 555 1234 at 9pm" to reminder("call 555 555 1234", "11-15T21:00"),
        "call 555 555 1234" to Call(null, "5555551234"),
    )

    /** Taking these out would set another time, or do what was not asked. */
    @Test
    fun aRepeatThatChangesTheMeaningIsNotTakenOut() = checkParse(
        "remind me at 10 to 10 to call mom" to null,
        "remind me at ten to ten to call mom" to null,
        "remind me to test in five five minutes" to null,
        "remind me to test in 20 20 minutes" to null,
        "remind me to call mom the day after the day after tomorrow at 8am" to null,
        "remind me to call mom next next friday at 8am" to null,
        "don't open chrome open chrome" to null,
        "remind me to test in 2 minutes remind me to test in 3 minutes" to null,
    )

    @Test
    fun aQuestionIsStillAsked() {
        assertEquals(
            AmOrPm("1 AM or 1 PM?", event("lunch", "11-16T01:00"), event("lunch", "11-16T13:00")),
            PhoneRules.question("add lunch add lunch at 1", now),
        )
        assertEquals(null, PhoneRules.parse("add lunch add lunch at 1", now))
        assertEquals(null, PhoneRules.question("remind me remind me to test in 2 minutes", now))
    }

    /** For a name nothing on the phone matches. */
    @Test
    fun anAppOrContactHasASecondReading() = check(
        { PhoneRules.alternative(it, now) },
        listOf(
            "open chrome chrome" to OpenApp("chrome"),
            "open open chrome" to OpenApp("chrome"),
            "call mom mom" to Call("mom", null),
            "call call mom" to Call("mom", null),
            "open chrome" to null,
            "call 555 555 1234" to null,
            "remind me to say bye bye at 9pm" to null,
            "remind me remind me to test in 2 minutes" to null,
        ),
    )
}
