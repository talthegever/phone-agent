package com.phoneagent.app.speech

import android.speech.SpeechRecognizer

/**
 * Whether the mic opens again after an error, for one turn to speak that began
 * at [startedAt]. Times are in milliseconds, from any one clock.
 *
 * Android ends a turn at the first sound that isn't words, even one second in,
 * so without this a cough or a chair costs the user their turn.
 */
class Patience(private val startedAt: Long) {
    private var readyAt: Long? = null
    private var hiccups = 0

    /** The mic is open. Only the first time in a turn counts. */
    fun ready(now: Long) {
        if (readyAt == null) readyAt = now
    }

    fun listenAgain(error: Int, now: Long): Boolean = when (error) {
        SpeechRecognizer.ERROR_NO_MATCH,
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
        -> now - (readyAt ?: startedAt) < MIN_WAIT_MS

        // The speech service is still closing the turn before this one.
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
        SpeechRecognizer.ERROR_SERVER_DISCONNECTED,
        -> hiccups++ < MAX_HICCUPS

        else -> false
    }

    private companion object {
        /** The user asked for about four seconds. Silence alone already gets five from Android. */
        const val MIN_WAIT_MS = 4_000L
        const val MAX_HICCUPS = 2
    }
}
