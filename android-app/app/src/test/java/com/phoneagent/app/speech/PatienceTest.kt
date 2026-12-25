package com.phoneagent.app.speech

import android.speech.SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS
import android.speech.SpeechRecognizer.ERROR_NETWORK
import android.speech.SpeechRecognizer.ERROR_NO_MATCH
import android.speech.SpeechRecognizer.ERROR_RECOGNIZER_BUSY
import android.speech.SpeechRecognizer.ERROR_SERVER_DISCONNECTED
import android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT
import org.junit.Assert.assertEquals
import org.junit.Test

class PatienceTest {
    /** Seen on the phone, 2026-12-25 14:39:25: a short noise ended the wait 1.3 s after "ready". */
    @Test
    fun aNoiseDoesNotEndTheWait() {
        val patience = Patience(startedAt = 0)
        patience.ready(200)

        assertEquals(true, patience.listenAgain(ERROR_NO_MATCH, 1_500))
    }

    @Test
    fun theWaitIsCountedFromTheFirstReady() {
        val patience = Patience(startedAt = 0)
        patience.ready(1_000)

        assertEquals(true, patience.listenAgain(ERROR_NO_MATCH, 4_900))
        patience.ready(5_100)
        assertEquals(false, patience.listenAgain(ERROR_NO_MATCH, 6_000))
    }

    @Test
    fun aFullSilenceEndsIt() {
        val patience = Patience(startedAt = 0)
        patience.ready(200)

        assertEquals(false, patience.listenAgain(ERROR_NO_MATCH, 5_300))
        assertEquals(false, patience.listenAgain(ERROR_SPEECH_TIMEOUT, 5_300))
    }

    /** Seen at 14:39:12: the speech service was still closing, and it cost one of the question's repeats. */
    @Test
    fun aServiceHiccupIsTriedAgainTwice() {
        val patience = Patience(startedAt = 0)

        assertEquals(true, patience.listenAgain(ERROR_SERVER_DISCONNECTED, 20))
        assertEquals(true, patience.listenAgain(ERROR_RECOGNIZER_BUSY, 300))
        assertEquals(false, patience.listenAgain(ERROR_SERVER_DISCONNECTED, 600))
    }

    @Test
    fun otherErrorsAreReportedAtOnce() {
        val patience = Patience(startedAt = 0)

        assertEquals(false, patience.listenAgain(ERROR_NETWORK, 100))
        assertEquals(false, patience.listenAgain(ERROR_INSUFFICIENT_PERMISSIONS, 100))
    }
}
