package com.phoneagent.app.action

import java.time.OffsetDateTime
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EventEndTest {
    private val start = OffsetDateTime.parse("2026-11-16T14:00:00+02:00")

    @Test
    fun endAfterStartIsValid() {
        assertFalse(EventEnd.isInvalid(start, start.plusHours(1)))
    }

    @Test
    fun missingEndIsValid() {
        assertFalse(EventEnd.isInvalid(start, null))
    }

    @Test
    fun endEqualToStartIsInvalid() {
        assertTrue(EventEnd.isInvalid(start, start))
    }

    @Test
    fun endBeforeStartIsInvalid() {
        assertTrue(EventEnd.isInvalid(start, start.minusHours(1)))
    }

    @Test
    fun comparesInstantsNotWallClocks() {
        // 12:30Z is 14:30 at +02:00: after the start despite the smaller clock.
        assertFalse(EventEnd.isInvalid(start, OffsetDateTime.parse("2026-11-16T12:30:00Z")))
    }
}
