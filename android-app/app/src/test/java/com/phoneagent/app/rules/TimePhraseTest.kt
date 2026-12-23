package com.phoneagent.app.rules

import java.time.OffsetDateTime
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TimePhraseTest {
    // A Sunday.
    private val now = ZonedDateTime.parse("2026-11-15T18:10:00+02:00[Asia/Jerusalem]")

    private fun words(phrase: String) = phrase.lowercase().split(" ").filter { it.isNotEmpty() }

    private fun at(phrase: String, clock: ZonedDateTime = now) = TimePhrase.moment(words(phrase), clock)

    private fun span(phrase: String, clock: ZonedDateTime = now) = TimePhrase.span(words(phrase), clock)

    private fun time(local: String) = OffsetDateTime.parse("$local+02:00")

    @Test
    fun momentsParse() {
        val table = listOf(
            "2026-11-15T18:30" to listOf("in 20 minutes", "in twenty minutes", "in 20 min"),
            "2026-11-15T18:11" to listOf("in a minute"),
            "2026-11-15T19:10" to listOf("in an hour", "in 1 hour", "in one hour"),
            "2026-11-15T18:40" to listOf("in half an hour"),
            "2026-11-15T19:40" to listOf("in an hour and a half", "in 1 hour and 30 minutes", "in 1 hour 30 minutes"),
            "2026-11-15T21:00" to listOf("at 9pm", "at 9 pm", "at 9 p.m.", "at 9:00 PM", "at 21:00"),
            "2026-11-16T18:00" to listOf("at 6pm"),
            "2026-11-16T06:00" to listOf("at 6", "at six", "at 6 o'clock", "at 6:00"),
            "2026-11-15T19:00" to listOf("at 7"),
            "2026-11-15T18:30" to listOf("at 6:30"),
            "2026-11-16T00:00" to listOf("at 12", "at midnight", "at 12am"),
            "2026-11-16T12:00" to listOf("at noon", "at 12pm"),
            "2026-11-15T08:00" to listOf("today at 8am"),
            "2026-11-16T08:00" to listOf("tomorrow at 8am", "tomorrow 8am", "at 8am tomorrow"),
            "2026-11-18T12:00" to listOf("on wednesday at noon", "wednesday at 12pm", "at noon on wednesday"),
        )
        val failures = table.flatMap { (expected, phrases) ->
            phrases.mapNotNull { phrase ->
                val actual = at(phrase)
                if (actual == time(expected)) null else "'$phrase': expected $expected+02:00, got $actual"
            }
        }
        assertEquals(emptyList<String>(), failures)
    }

    @Test
    fun momentsRejected() {
        val phrases = listOf(
            "", "tomorrow", "at", "in 0 minutes", "in 20", "in 2 days", "at 13pm", "at 0am", "at 25:00",
            "at 6:75pm", "at 6:5pm", "at 18", "at 08:00", "at 1 2pm", "tomorrow at 8", "today at 6",
            "on wednesday at 6", "tomorrow at midnight", "sunday at 9pm", "next friday at 8am",
            "at 9pm at 10pm", "tomorrow at 8am tomorrow", "at 9pm please", "tomorrow in 20 minutes",
            "on sunday at 9pm",
        )
        val failures = phrases.mapNotNull { phrase -> at(phrase)?.let { "'$phrase': expected null, got $it" } }
        assertEquals(emptyList<String>(), failures)
    }

    @Test
    fun spansParse() {
        val table = listOf(
            Triple("tomorrow from 2pm to 3:30pm", "2026-11-16T14:00", "2026-11-16T15:30"),
            Triple("from 2pm to 3:30pm tomorrow", "2026-11-16T14:00", "2026-11-16T15:30"),
            Triple("from 7pm until 8pm", "2026-11-15T19:00", "2026-11-15T20:00"),
            Triple("from 2pm to 3pm", "2026-11-16T14:00", "2026-11-16T15:00"),
            Triple("tomorrow at 3pm", "2026-11-16T15:00", null),
            Triple("from 7pm till 8pm", "2026-11-15T19:00", "2026-11-15T20:00"),
            Triple("from 2 p.m. to 3 p.m. on wednesday", "2026-11-18T14:00", "2026-11-18T15:00"),
        )
        val failures = table.mapNotNull { (phrase, start, end) ->
            val expected = TimeSpan(time(start), end?.let { time(it) })
            val actual = span(phrase)
            if (actual == expected) null else "'$phrase': expected $expected, got $actual"
        }
        assertEquals(emptyList<String>(), failures)
    }

    @Test
    fun spansRejected() {
        val phrases = listOf(
            "tomorrow from 2 to 3pm", "from 3pm to 2pm", "from 2pm to 2pm", "from 11pm to 1am", "from 2pm",
            "tomorrow from 2pm to 3pm tomorrow",
        )
        val failures = phrases.mapNotNull { phrase -> span(phrase)?.let { "'$phrase': expected null, got $it" } }
        assertEquals(emptyList<String>(), failures)
    }

    @Test
    fun clockInSummerTimeGapIsRejected() {
        // Clocks jump from 02:00 to 03:00 this night.
        val beforeJump = ZonedDateTime.parse("2026-03-27T01:00:00+02:00[Asia/Jerusalem]")
        assertNull(at("at 2:30am", beforeJump))
        assertEquals(OffsetDateTime.parse("2026-03-27T04:00:00+03:00"), at("in 2 hours", beforeJump))
    }

    @Test
    fun rangeEndingInSummerTimeGapIsRejected() {
        val beforeJump = ZonedDateTime.parse("2026-03-27T00:30:00+02:00[Asia/Jerusalem]")
        assertNull(span("from 1am to 2:30am", beforeJump))
    }

    // On 2026-10-25 the clocks fall back from 02:00 to 01:00, so 01:00-02:00 happens twice.

    @Test
    fun repeatedClockIsRejectedInTheSecondPass() {
        val secondPass = ZonedDateTime.parse("2026-10-25T01:10:00+02:00[Asia/Jerusalem]")
            .withLaterOffsetAtOverlap()
        assertEquals(OffsetDateTime.parse("2026-10-25T01:10:00+02:00"), secondPass.toOffsetDateTime())
        val failures = listOf("at 1:30am", "at 1:30", "today at 1:30am").mapNotNull { phrase ->
            at(phrase, secondPass)?.let { "'$phrase': expected null, got $it" }
        }
        assertEquals(emptyList<String>(), failures)
        assertEquals(OffsetDateTime.parse("2026-10-25T01:30:00+02:00"), at("in 20 minutes", secondPass))
        assertEquals(OffsetDateTime.parse("2026-10-25T03:00:00+02:00"), at("at 3am", secondPass))
    }

    @Test
    fun repeatedClockIsRejectedInTheFirstPass() {
        val firstPass = ZonedDateTime.parse("2026-10-25T01:50:00+03:00[Asia/Jerusalem]")
        assertEquals(OffsetDateTime.parse("2026-10-25T01:50:00+03:00"), firstPass.toOffsetDateTime())
        assertNull(at("at 1:30am", firstPass))
    }

    @Test
    fun repeatedClockOnANamedDayIsRejected() {
        val eveningBefore = ZonedDateTime.parse("2026-10-24T20:00:00+03:00[Asia/Jerusalem]")
        assertNull(at("tomorrow at 1:30am", eveningBefore))
        assertNull(span("tomorrow from 12:30am to 1:30am", eveningBefore))
        assertNull(span("tomorrow from 1:30am to 3am", eveningBefore))
        assertEquals(
            TimeSpan(
                OffsetDateTime.parse("2026-10-24T23:00:00+03:00"),
                OffsetDateTime.parse("2026-10-24T23:30:00+03:00"),
            ),
            span("from 11pm to 11:30pm", eveningBefore),
        )
    }

    @Test
    fun relativeTimesAreTruncatedToSeconds() {
        val result = at("in 20 minutes", now.withNano(987_654_321))
        assertNotNull(result)
        assertEquals(time("2026-11-15T18:30"), result)
    }
}
