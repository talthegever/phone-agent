package com.phoneagent.app.speech

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Wraps Android's built-in SpeechRecognizer. Exposes plain transcript text
 * only - no NLU happens here (see design.txt section 12 for the tradeoff of
 * using this vs. a fully-offline engine like Vosk).
 */
class SpeechModule(private val context: Context) {
    private var recognizer: SpeechRecognizer? = null

    fun startListening(onResult: (String) -> Unit, onError: (String) -> Unit) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onError("Speech recognition isn't available on this device.")
            return
        }

        // A second tap on the mic must not leave an earlier recognizer alive.
        stop()

        val r = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = r
        r.setRecognitionListener(
            object : RecognitionListener {
                override fun onResults(results: Bundle) {
                    val matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val text = matches?.firstOrNull()
                    // Before the callback, which may start listening again.
                    stop()
                    if (text != null) onResult(text) else onError("Didn't catch that.")
                }

                override fun onError(error: Int) {
                    stop()
                    onError("Speech recognition error ($error).")
                }

                override fun onReadyForSpeech(params: Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() = Unit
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
        }
        r.startListening(intent)
    }

    companion object {
        private const val COMMAND_LANGUAGE = "en-US"
    }

    fun stop() {
        recognizer?.destroy()
        recognizer = null
    }
}
