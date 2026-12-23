package com.phoneagent.app.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SentenceTest {
    @Test
    fun noBreakSpacesSeparateWords() {
        assertEquals(listOf("6:00", "PM"), Sentence.of("6:00\u202FPM")?.words)
        assertEquals(listOf("6:00", "PM"), Sentence.of("6:00\u00A0PM")?.words)
    }

    @Test
    fun spellingIsKeptInWordsAndLoweredInLower() {
        val sentence = Sentence.of("Please call Dr. Cohen’s Office please?")
        assertEquals(listOf("call", "Dr.", "Cohen's", "Office"), sentence?.words)
        assertEquals(listOf("call", "dr.", "cohen's", "office"), sentence?.lower)
    }

    @Test
    fun aListIsNotAJoinedCommand() {
        assertNotNull(Sentence.of("buy milk, eggs"))
    }

    @Test
    fun joinedCommandsAreRejected() {
        val joined = listOf(
            "buy milk and call mom", "remind me to buy milk. call mom at 9pm", "buy milk! call mom",
            "buy milk? open spotify", "buy milk, call mom", "buy milk; remind me",
            "buy milk and then please open spotify", "buy milk & dial 100", "buy milk plus add eggs",
        )
        joined.forEach { assertNull("'$it'", Sentence.of(it)) }
    }
}
