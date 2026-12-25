package com.phoneagent.app.speech

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.phoneagent.app.diagnostics.AppLog

/**
 * Wraps Android's built-in SpeechRecognizer. Exposes plain transcript text
 * only - no NLU happens here (see design.txt section 12 for the tradeoff of
 * using this vs. a fully-offline engine like Vosk).
 */
class SpeechModule(private val context: Context) {
    private var recognizer: SpeechRecognizer? = null
    private val main = Handler(Looper.getMainLooper())

    /** One turn to speak. It ends with a result or an error; see [Patience] for when the mic reopens within it. */
    fun startListening(onResult: (String) -> Unit, onError: (String) -> Unit) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onError("Speech recognition isn't available on this device.")
            return
        }

        listen(Patience(SystemClock.elapsedRealtime()), onResult, onError)
    }

    private fun listen(patience: Patience, onResult: (String) -> Unit, onError: (String) -> Unit) {
        // A second tap on the mic must not leave an earlier recognizer alive.
        stop()

        val r = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = r
        r.setRecognitionListener(
            object : RecognitionListener {
                override fun onResults(results: Bundle) {
                    val matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val text = matches?.firstOrNull()
                    val scores = results.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)
                    AppLog.d("mic: results $matches, confidence ${scores?.toList()}")
                    // Before the callback, which may start listening again.
                    stop()
                    if (text != null) onResult(text) else onError("Didn't catch that.")
                }

                override fun onError(error: Int) {
                    stop()
                    if (patience.listenAgain(error, SystemClock.elapsedRealtime())) {
                        AppLog.d("mic: error $error, ${errorName(error)}; still listening")
                        // Reopened at once, the speech service answers "disconnected".
                        main.postDelayed({ listen(patience, onResult, onError) }, REOPEN_DELAY_MS)
                    } else {
                        onError("Speech recognition error ($error, ${errorName(error)}).")
                    }
                }

                override fun onReadyForSpeech(params: Bundle?) {
                    AppLog.d("mic: ready")
                    patience.ready(SystemClock.elapsedRealtime())
                }

                override fun onBeginningOfSpeech() = AppLog.d("mic: speech started")
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() = AppLog.d("mic: speech ended")
                override fun onPartialResults(partialResults: Bundle?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            },
        )

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            // English-only is a deliberate decision (CLAUDE.md decision 3).
            // Without this the recognizer follows the device locale, which
            // on this phone is Hebrew.
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, COMMAND_LANGUAGE)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, COMMAND_LANGUAGE)
            // Only the first is used; the others go to the log.
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
        }
        r.startListening(intent)
    }

    companion object {
        private const val COMMAND_LANGUAGE = "en-US"
        private const val REOPEN_DELAY_MS = 250L

        private fun errorName(error: Int): String = when (error) {
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "network timeout"
            SpeechRecognizer.ERROR_NETWORK -> "network"
            SpeechRecognizer.ERROR_AUDIO -> "audio recording"
            SpeechRecognizer.ERROR_SERVER -> "speech server"
            SpeechRecognizer.ERROR_CLIENT -> "client"
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "no speech heard"
            SpeechRecognizer.ERROR_NO_MATCH -> "nothing recognised"
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "recogniser busy"
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "no microphone permission"
            SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> "too many requests"
            SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> "speech server disconnected"
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> "language not supported"
            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "language not downloaded"
            else -> "unknown"
        }
    }

    fun stop() {
        main.removeCallbacksAndMessages(null)
        recognizer?.destroy()
        recognizer = null
    }
}
