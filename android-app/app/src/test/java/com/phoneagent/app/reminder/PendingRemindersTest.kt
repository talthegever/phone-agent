package com.phoneagent.app.reminder

import org.junit.Assert.assertEquals
import org.junit.Test

class PendingRemindersTest {
    private var stored: String? = null
    private val problems = mutableListOf<Exception>()
    private fun pending() = PendingReminders({ stored }, { stored = it }, { problems += it })

    private val milk = PendingReminder(1, "buy milk", 1_000)
    private val mom = PendingReminder(2, "להתקשר ל\"אמא\"", 2_000)

    @Test
    fun remindersSurviveARestart() {
        pending().add(milk)
        pending().add(mom)
        assertEquals(listOf(milk, mom), pending().all())
    }

    @Test
    fun aFiredReminderIsForgottenAndTheOthersStay() {
        pending().add(milk)
        pending().add(mom)
        pending().remove(milk.id)
        assertEquals(listOf(mom), pending().all())
    }

    @Test
    fun theSameTitleTwiceIsTwoReminders() {
        pending().add(milk)
        pending().add(milk.copy(id = 3))
        assertEquals(2, pending().all().size)
    }

    @Test
    fun theSameIdReplaces() {
        pending().add(milk)
        pending().add(milk.copy(title = "buy bread"))
        assertEquals(listOf(milk.copy(title = "buy bread")), pending().all())
    }

    @Test
    fun nothingStoredIsEmptyAndNoProblem() {
        assertEquals(emptyList<PendingReminder>(), pending().all())
        assertEquals(0, problems.size)
    }

    @Test
    fun anUnreadableStoreIsReportedAndStartsOver() {
        stored = "not json"
        assertEquals(emptyList<PendingReminder>(), pending().all())
        assertEquals(1, problems.size)
        pending().add(milk)
        assertEquals(listOf(milk), pending().all())
    }
}
