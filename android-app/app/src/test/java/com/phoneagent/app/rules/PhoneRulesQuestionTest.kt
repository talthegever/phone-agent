package com.phoneagent.app.rules

import com.phoneagent.app.intent.ActionIntent
import com.phoneagent.app.intent.ActionIntent.CreateCalendarEvent
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/** Events with no am or pm whose next clock time is between midnight and 6 in the morning. */
class PhoneRulesQuestionTest {
    // A Sunday.
    private val evening = ZonedDateTime.parse("2026-11-15T18:10:00+02:00[Asia/Jerusalem]")

    private fun event(title: String, start: String) =
        CreateCalendarEvent(title, OffsetDateTime.parse("2026-${start}:00+02:00"), null)

    private fun question(command: String, now: ZonedDateTime = evening): AmOrPm? {
        val question = PhoneRules.question(command, now)
        if (question != null) assertEquals("'$command' must not also be acted on", null, PhoneRules.parse(command, now))
        return question
    }

    @Test
    fun aNightTimeNobodyNamedIsAskedAbout() {
        val table = listOf(
            "add lunch with dana at 1" to
                AmOrPm("1 AM or 1 PM?", event("lunch with dana", "11-16T01:00"), event("lunch with dana", "11-16T13:00")),
            "meeting with Yossi at 1:30" to
                AmOrPm("1:30 AM or 1:30 PM?", event("meeting with Yossi", "11-16T01:30"), event("meeting with Yossi", "11-16T13:30")),
            "add yoga at five o'clock to my calendar" to
                AmOrPm("5 AM or 5 PM?", event("yoga", "11-16T05:00"), event("yoga", "11-16T17:00")),
            "schedule lunch at 12" to
                AmOrPm("12 AM or 12 PM?", event("lunch", "11-16T00:00"), event("lunch", "11-16T12:00")),
        )
        assertEquals(table, table.map { (command, _) -> command to question(command) })
    }

    @Test
    fun aQuestionAskedAtNightOffersTodaysTimes() {
        val night = ZonedDateTime.parse("2026-11-16T00:30:00+02:00[Asia/Jerusalem]")
        assertEquals(
            AmOrPm("1 AM or 1 PM?", event("lunch", "11-16T01:00"), event("lunch", "11-16T13:00")),
            question("add lunch at 1", night),
        )
    }

    @Test
    fun nothingElseIsAskedAbout() {
        val commands = listOf(
            "add dinner with dana at 7",
            "add breakfast at 6",
            "add lunch with dana at 1am",
            "add lunch with dana at 1pm",
            "add lunch with dana at 01:00",
            "add a party at midnight",
            "add lunch with dana tomorrow at 1",
            "add milk at 1",
            "remind me to call mom at 1",
            "open spotify",
        )
        assertEquals(emptyList<String>(), commands.filter { question(it) != null })
    }

    @Test
    fun theSixOClockLimitIsExclusive() {
        val late = ZonedDateTime.parse("2026-11-15T23:10:00+02:00[Asia/Jerusalem]")
        assertNotNull(question("add breakfast at 5:59", late))
        assertEquals(null, question("add breakfast at 6", late))
        assertEquals(event("breakfast", "11-16T06:00"), PhoneRules.parse("add breakfast at 6", late))
    }

    @Test
    fun aTimeTheClocksSkipIsNotAskedAbout() {
        // The clocks jump from 02:00 to 03:00 that night.
        val before = ZonedDateTime.parse("2026-03-26T18:10:00+02:00[Asia/Jerusalem]")
        assertEquals(null, question("add lunch at 2:30", before))
        assertEquals(null, PhoneRules.parse("add lunch at 2:30", before))
    }

    private val am = event("lunch", "11-16T01:00")
    private val pm = event("lunch", "11-16T13:00")

    private fun checkReplies(question: AmOrPm, expected: ActionIntent?, replies: List<String>) =
        assertEquals(emptyList<String>(), replies.filter { question.answer(it) != expected })

    @Test
    fun clearRepliesChoose() {
        val question = AmOrPm("1 AM or 1 PM?", am, pm)
        checkReplies(
            question,
            pm,
            listOf(
                "PM", "pm", "p.m.", "P.M", "p m", "1 PM", "1pm", "1 p.m.", "1:00 PM", "at 1 PM", "one pm",
                "pm please", "13:00", "afternoon", "in the afternoon", "1 in the afternoon",
            ),
        )
        checkReplies(
            question,
            am,
            listOf("AM", "a.m.", "a m", "1 AM", "at 1:00 a.m.", "morning", "in the morning", "1 in the morning"),
        )
    }

    @Test
    fun noonAndMidnightAnswerTwelve() {
        val question = AmOrPm("12 AM or 12 PM?", event("lunch", "11-16T00:00"), event("lunch", "11-16T12:00"))
        checkReplies(question, question.pm, listOf("noon", "at noon", "12 PM"))
        checkReplies(question, question.am, listOf("midnight", "at midnight", "12 AM"))
    }

    @Test
    fun unclearRepliesDoNotChoose() {
        checkReplies(
            AmOrPm("1 AM or 1 PM?", am, pm),
            null,
            listOf(
                "", "1", "yes", "2 PM", "1:30 pm", "am or pm", "not am", "I am", "noon", "midnight", "night",
                "1 am pm", "pm tomorrow", "2 in the afternoon", "at",
            ),
        )
    }
}
