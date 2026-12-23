package com.phoneagent.app.rules

/** "to my calendar", "on the calendar" and the like: where an event goes, not part of its title. */
internal object CalendarPhrase {
    const val LENGTH = 3

    fun startsAt(lower: List<String>, index: Int): Boolean =
        lower.getOrNull(index) in setOf("to", "on", "in") &&
            lower.getOrNull(index + 1) in setOf("my", "the") &&
            lower.getOrNull(index + 2) == "calendar"
}
