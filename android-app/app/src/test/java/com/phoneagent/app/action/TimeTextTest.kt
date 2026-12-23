package com.phoneagent.app.action

import java.time.OffsetDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class TimeTextTest {
    private val zone = ZoneId.of("Asia/Jerusalem")

    @Test
    fun formatsForTheUser() {
        val time = OffsetDateTime.parse("2026-11-15T18:30:00+02:00")
        assertEquals("Sun 15 Nov, 18:30", TimeText.format(time, zone))
    }

    @Test
    fun convertsToTheGivenZone() {
        val time = OffsetDateTime.parse("2026-11-15T16:30:00Z")
        assertEquals("Sun 15 Nov, 18:30", TimeText.format(time, zone))
    }
}
