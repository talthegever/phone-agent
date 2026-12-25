package com.phoneagent.app.reminder

import java.time.OffsetDateTime
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class ClockAlarmTest {
    private fun check(now: String, time: String, expected: String?) = assertEquals(
        "$time asked at $now",
        expected?.let { ZonedDateTime.parse("$it[Asia/Jerusalem]") },
        ClockAlarm.minuteFor(OffsetDateTime.parse(time), ZonedDateTime.parse("$now[Asia/Jerusalem]")),
    )

    @Test
    fun theNextDayFitsInTheClockApp() {
        check("2026-12-25T14:18:00+02:00", "2026-12-25T14:23:00+02:00", "2026-12-25T14:23:00+02:00")
        check("2026-12-25T14:18:00+02:00", "2026-12-26T08:00:00+02:00", "2026-12-26T08:00:00+02:00")
        check("2026-12-25T14:18:30+02:00", "2026-12-26T14:18:00+02:00", "2026-12-26T14:18:00+02:00")
    }

    /** The Clock app takes an hour and a minute, so it would ring on the wrong day. */
    @Test
    fun aLaterDayDoesNot() {
        check("2026-12-25T14:18:00+02:00", "2026-12-26T14:19:00+02:00", null)
        check("2026-12-25T14:18:00+02:00", "2026-12-28T09:00:00+02:00", null)
    }

    @Test
    fun secondsGoToTheNearestMinute() {
        check("2026-12-25T14:17:08+02:00", "2026-12-25T14:19:08+02:00", "2026-12-25T14:19:00+02:00")
        check("2026-12-25T14:17:40+02:00", "2026-12-25T14:18:40+02:00", "2026-12-25T14:19:00+02:00")
        check("2026-12-25T23:59:40+02:00", "2026-12-26T00:00:40+02:00", "2026-12-26T00:01:00+02:00")
    }

    /** By the time the Clock app gets it the minute may be gone, and it would ring tomorrow. */
    @Test
    fun aMinuteAboutToStartOrPastDoesNotFit() {
        check("2026-12-25T14:22:55+02:00", "2026-12-25T14:23:00+02:00", null)
        check("2026-12-25T14:23:20+02:00", "2026-12-25T14:23:00+02:00", null)
    }

    @Test
    fun aTimeFromAnotherOffsetIsTheSameMoment() {
        check("2026-12-25T14:18:00+02:00", "2026-12-25T13:00:00Z", "2026-12-25T15:00:00+02:00")
    }

    /** 2026-10-25: 01:00-02:00 happens twice. 2026-03-27: 02:00-03:00 doesn't happen. */
    @Test
    fun clockChanges() {
        check("2026-10-24T22:00:00+03:00", "2026-10-25T01:30:00+03:00", null)
        check("2026-10-24T22:00:00+03:00", "2026-10-25T08:00:00+02:00", "2026-10-25T08:00:00+02:00")
        check("2026-03-26T22:00:00+02:00", "2026-03-27T08:00:00+03:00", "2026-03-27T08:00:00+03:00")
    }
}
