package com.phoneagent.app.reminder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ReminderIdsTest {
    private var stored = 0
    private fun ids() = ReminderIds(load = { stored }, save = { stored = it })

    @Test
    fun consecutiveIdsDiffer() {
        val ids = ids()
        assertNotEquals(ids.next(), ids.next())
    }

    @Test
    fun aNewInstanceOverTheSameStoreDoesNotRepeatAnId() {
        val before = ids().next()
        val after = ids().next()
        assertNotEquals(before, after)
    }

    @Test
    fun wrapsToOneInsteadOfOverflowing() {
        stored = Int.MAX_VALUE
        assertEquals(1, ids().next())
        assertEquals(1, stored)
    }
}
