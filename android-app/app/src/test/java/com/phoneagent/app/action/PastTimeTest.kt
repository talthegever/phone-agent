package com.phoneagent.app.action

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.OffsetDateTime

class PastTimeTest {
    private val now = OffsetDateTime.parse("2026-11-15T18:10:00+02:00")

    @Test
    fun futureTimeIsNotPast() {
        assertFalse(PastTime.isPast(now.plusMinutes(20), now))
    }

    @Test
    fun timeWellBeforeNowIsPast() {
        assertTrue(PastTime.isPast(now.minusHours(12), now))
    }

    @Test
    fun timeWithinTheToleranceIsNotPast() {
        // "remind me now" resolves to the moment the command was spoken,
        // which is already a few seconds old by the time it gets here.
        assertFalse(PastTime.isPast(now.minusSeconds(30), now))
    }

    @Test
    fun timeJustBeyondTheToleranceIsPast() {
        assertTrue(PastTime.isPast(now.minusSeconds(PastTime.TOLERANCE_SECONDS + 1), now))
    }

    @Test
    fun comparisonIsByInstantNotByWallClockDigits() {
        // 17:30 UTC is 19:30 at +02:00 - later than "now", despite the
        // smaller hour number.
        assertFalse(PastTime.isPast(OffsetDateTime.parse("2026-11-15T17:30:00Z"), now))
    }
}
