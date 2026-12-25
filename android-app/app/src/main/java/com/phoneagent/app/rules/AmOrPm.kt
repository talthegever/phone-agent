package com.phoneagent.app.rules

import com.phoneagent.app.intent.ActionIntent.CreateCalendarEvent

/** An event that is clear except for its half of the day: the question to ask, and what each reply means. */
data class AmOrPm(val text: String, val am: CreateCalendarEvent, val pm: CreateCalendarEvent) {
    /** The event [reply] chooses, or null when it isn't clearly one of the two. */
    fun answer(reply: String): CreateCalendarEvent? =
        Repeats.versions(reply).firstNotNullOfOrNull { choice(it) }

    private fun choice(reply: String): CreateCalendarEvent? {
        val said = Sentence.of(reply)?.lower?.joinToString(" ")?.removePrefix("at ") ?: return null
        val match = HALF.matchEntire(said)
        val time = if (match == null) {
            TimePhrase.clockTime(said)
        } else {
            val (clock, half) = match.destructured
            val isPm = half.startsWith("p") || half == "afternoon"
            if (clock.isEmpty()) return if (isPm) pm else am
            val digits = TimePhrase.NUMBER_WORDS[clock]?.toString() ?: clock
            TimePhrase.clockTime(digits + if (isPm) "pm" else "am")
        }
        // A clock that is neither of the two ("2 PM") is not an answer.
        return listOf(am, pm).firstOrNull { it.startTime.toLocalTime() == time }
    }

    private companion object {
        /** "pm", "p.m.", "1 pm", "1:30pm", "one p m", "in the afternoon", "1 in the afternoon". */
        val HALF = Regex(
            "(?:([0-9]{1,2}(?::[0-9]{2})?|[a-z]+) ?)?(?:in the )?(a\\.? ?m\\.?|p\\.? ?m\\.?|morning|afternoon)",
        )
    }
}
