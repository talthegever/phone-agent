package com.phoneagent.app.rules

import com.phoneagent.app.intent.ActionIntent
import com.phoneagent.app.intent.ActionIntent.CreateReminder
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class PhoneRulesReminderTest {
    // A Sunday.
    private val now = ZonedDateTime.parse("2026-11-15T18:10:00+02:00[Asia/Jerusalem]")

    private fun reminder(title: String, at: String) =
        CreateReminder(title, OffsetDateTime.parse("2026-${at}:00+02:00"))

    private fun check(table: List<Pair<String, ActionIntent?>>) {
        val failures = table.mapNotNull { (command, expected) ->
            val actual = PhoneRules.parse(command, now)
            if (actual == expected) null else "'$command': expected $expected, got $actual"
        }
        assertEquals(emptyList<String>(), failures)
    }

    private fun checkNull(commands: List<String>) = check(commands.map { it to null })

    @Test
    fun remindersParse() {
        check(
            listOf(
                "remind me to take out the trash in 20 minutes" to reminder("take out the trash", "11-15T18:30"),
                "set a reminder to call the bank at 9pm" to reminder("call the bank", "11-15T21:00"),
                "remind me tomorrow at 8am to take my pills" to reminder("take my pills", "11-16T08:00"),
                "Remind me to call Dana tomorrow at 8 a.m." to reminder("call Dana", "11-16T08:00"),
                "remind me at 6 to buy milk and eggs" to reminder("buy milk and eggs", "11-16T06:00"),
                "remind me in an hour to go to the gym" to reminder("go to the gym", "11-15T19:10"),
                "set a reminder for 9pm to lock the door" to reminder("lock the door", "11-15T21:00"),
                "create a reminder for tomorrow at 8am to call Dana" to reminder("call Dana", "11-16T08:00"),
                "remind me to take 2 pills at 9:00\u202FPM" to reminder("take 2 pills", "11-15T21:00"),
                "add reminder at 9pm to lock the door" to reminder("lock the door", "11-15T21:00"),
            ),
        )
    }

    /** Seen on the phone, 2026-12-25: a false start is transcribed as said. */
    @Test
    fun aRepeatedOpeningIsOneReminder() {
        check(
            listOf(
                "remind me remind me to test in 2 minutes" to reminder("test", "11-15T18:12"),
                "remind me to remind me to test in 2 minutes" to reminder("test", "11-15T18:12"),
                "Remind me remind me remind me to test in 2 minutes" to reminder("test", "11-15T18:12"),
                "remind me remind me in 2 minutes to test" to reminder("test", "11-15T18:12"),
                "remind me remind me" to null,
                "remind me remind me to test" to null,
                "remind me to test in 2 minutes remind me to test in 3 minutes" to null,
            ),
        )
    }

    @Test
    fun everydayTitlesAreNotOverRefused() {
        check(
            listOf(
                "remind me to leave at 9pm" to reminder("leave", "11-15T21:00"),
                "remind me to turn on the heater at 9pm" to reminder("turn on the heater", "11-15T21:00"),
                "remind me to put on sunscreen at 9am" to reminder("put on sunscreen", "11-16T09:00"),
                "remind me to check on dana at 9pm" to reminder("check on dana", "11-15T21:00"),
                "remind me to turn the lights on at 9pm" to reminder("turn the lights on", "11-15T21:00"),
                "remind me to call 050-123-4567 at 9pm" to reminder("call 050-123-4567", "11-15T21:00"),
                "remind me to call 03-1234567 at 9pm" to reminder("call 03-1234567", "11-15T21:00"),
                "remind me to call 1-800-123-4567 at 9pm" to reminder("call 1-800-123-4567", "11-15T21:00"),
                "remind me to call +972-50-123-4567 at 9pm" to
                    reminder("call +972-50-123-4567", "11-15T21:00"),
                "remind me to call mom, tomorrow at 8am" to reminder("call mom", "11-16T08:00"),
                "remind me to call mom; tomorrow at 8am" to reminder("call mom", "11-16T08:00"),
                "remind me to book a table for 2 at 8pm" to reminder("book a table for 2", "11-15T20:00"),
                "remind me to pick up dana from school at 3pm" to
                    reminder("pick up dana from school", "11-16T15:00"),
                "remind me to pay the electricity bill tomorrow at 10am" to
                    reminder("pay the electricity bill", "11-16T10:00"),
            ),
        )
    }

    @Test
    fun timesTheSpeakerDidNotMeanAreNotSet() {
        checkNull(
            listOf(
                "remind me to renew my passport 12/2026 at 9am",
                "remind me to renew my passport 12-2026 at 9am",
                "remind me to renew my passport 25-12-2026 at 9am",
                "remind me to renew my passport 25-12-26 at 9am",
                "remind me to renew my passport 2026-12-25 at 9am",
                "remind me to pay the bill quarterly at 9am",
                "remind me to pay the bill biweekly at 9am",
                "remind me to pay the bill bi-weekly at 9am",
                "remind me to pay the bill bimonthly at 9am",
                "remind me to work on christmas at 9am",
                "remind me to tell dana the meeting is at 3pm",
                "remind me to tell dana the meeting's at 3pm",
                "remind me to tell dana her flight is tomorrow at 9am",
                "remind me to tell dana the party is on wednesday at 9pm",
                "remind me to go to the meeting that starts at 3pm",
                "remind me to check if the store opens at 9am",
                "remind me to call mom on rosh hashanah eve at 5pm",
                "remind me to fast on erev yom kippur at 5pm",
                "remind me to check on my birthday at 9am",
                "remind me to drink water regularly at 9am",
                "remind me to drink water repeatedly at 9am",
                "remind me to drink water always at 9am",
                "remind me to drink water everynight at 9pm",
                "remind me to drink water repeat at 9pm",
                "remind me to drink water repeating at 9pm",
                "remind me to drink water recurring at 9pm",
                "remind me at 10 to 6 to call mom",
                "remind me at five to nine to leave",
                "set a reminder for 10 to 6 to call mom",
                "remind me after shabbat at 8pm to call mom",
                "remind me to call mom after shabbat at 8pm",
                "remind me to call mom after the holidays at 9am",
                "remind me to eat before the meeting at 3pm",
                "remind me to submit the homework due friday at 9am",
                "remind me to call mom during the break at 3pm",
                "remind me to call mom until the guests come at 9pm",
                "remind me to call mom till the guests come at 9pm",
                "remind me to call mom first of friday at 9am",
                "remind me to call mom but friday at 9am",
                "remind me to call mom between friday at 9am",
                "remind me to call mom through friday at 9am",
                "remind me to call mom rather than friday at 9am",
                "remind me to turn off the heater on christmas at 6pm",
                "remind me to call mom on christmas at 9am",
                "remind me to turn on the heater on christmas at 6pm",
                "remind me to call mom 25-12 at 9am",
                "remind me to call mom 25/12 at 9am",
                "remind me to call mom 25.12 at 9am",
            ),
        )
    }

    @Test
    fun incompleteOrHalfUnderstoodRemindersAreLeftToTheServer() {
        checkNull(
            listOf(
                "remind me to call mom", "remind me at 9pm", "remind me to at 9pm",
                "remind me tomorrow at 8 to call mom", "remind me to call mom tomorrow at 8",
                "remind me to call mom tomorrow", "remind me to buy milk on friday at 6",
                "remind me to buy milk tmrw at 6",
                "remind me the day after tomorrow at 8am to call mom",
                "remind me to call mom the day after tomorrow at 8am",
                "remind me to take out the trash every friday at 8am",
                "remind me every day at 8am to take my pills",
                "remind me to pay rent next friday at 8am",
                "remind me to pay rent on the 5th at 9am",
                "remind me to pay rent on the fifth at 9am",
                "remind me to call mom on december 25 at 9am",
                "remind me to call mom on christmas at 9am",
                "remind me to call mom before tomorrow at 8am",
                "remind me in 20 minutes to call mom at 9pm",
                "remind me to look at 5 at 6pm",
                "remind me to call mom at 9pm and open spotify",
                "remind me to buy milk and open spotify at 9pm",
                "remind me at 5 no 6 to call mom",
                "remind me about the meeting at 3pm",
                "don't remind me to call mom at 9pm",
                "set a timer for 20 minutes",
            ),
        )
    }

    @Test
    fun daysDatesAndRepeatsTheTimeDidNotConsumeAreNotSwallowed() {
        checkNull(
            listOf(
                "remind me to exercise everyday at 7am",
                "remind me to water the plants mondays at 9am",
                "remind me to water the plants weekdays at 9am",
                "remind me to water the plants mornings at 9am",
                "remind me to pay the bill fortnightly at 9am",
                "remind me to pay the bill yearly at 9am",
                "remind me to call mom tonite at 9pm",
                "remind me to call mom on my sister's birthday at 9am",
                "remind me to call mom on our wedding anniversary at 9am",
                "remind me to pay rent the first at 9am",
                "remind me to prepare for tomorrow's meeting at 9pm",
                "remind me to call mom 12-25 at 9am",
                "remind me to call mom 2026-12-25 at 9am",
                "remind me to call mom (tomorrow) at 9pm",
                "remind me at 9pm to call mom tomorrow",
                "remind me to call mom in 2 hours and a half",
                "remind me to call mom the coming friday at 9am",
                "remind me to call mom the following friday at 9am",
                "remind me to pay rent first friday at 9am",
                "remind me to water the plants every single friday at 9am",
                "remind me to water the plants other friday at 9am",
                "remind me to take my pills starting friday at 9am",
                "remind me to call mom some friday at 9am",
                "remind me to call mom weds at 9am",
                "remind me to call mom the 25 at 9am",
                "remind me to call mom the twenty-fifth at 9am",
                "remind me to pay on first of each at 9am",
            ),
        )
    }
}
