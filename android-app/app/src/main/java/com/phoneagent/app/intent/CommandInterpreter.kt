package com.phoneagent.app.intent

import com.phoneagent.app.network.BrainServerException
import com.phoneagent.app.rules.PhoneRules
import java.time.ZonedDateTime

/** What a command was taken to mean, or why it was not understood. */
sealed class Interpretation {
    enum class Source { PHONE, SERVER }

    data class Understood(val action: ActionIntent, val source: Source) : Interpretation()

    data class NotUnderstood(val reason: String, val cause: Exception? = null) : Interpretation()
}

/**
 * The phone's rules first, the server only for what no rule matches
 * (CLAUDE.md decision 8). Nothing here executes anything.
 *
 * [askServer] returns the server's raw JSON; null when no server is
 * configured. Blocking: call off the UI thread.
 */
class CommandInterpreter(private val askServer: ((String) -> String)?) {
    fun interpret(text: String, now: ZonedDateTime = ZonedDateTime.now()): Interpretation {
        PhoneRules.parse(text, now)?.let {
            return Interpretation.Understood(it, Interpretation.Source.PHONE)
        }

        val ask = askServer ?: return Interpretation.NotUnderstood(
            "No simple command matched, and no server is set up (see Settings).",
        )
        val raw = try {
            ask(text)
        } catch (e: BrainServerException) {
            // The server was reached but couldn't answer - most often its
            // model provider (bad API key, rate limit).
            return Interpretation.NotUnderstood("the server couldn't process that (${e.message})", e)
        } catch (e: Exception) {
            return Interpretation.NotUnderstood("couldn't reach the server (${e.message})", e)
        }

        val action = IntentMapper.fromJson(raw)
        return if (action is ActionIntent.Unknown) {
            Interpretation.NotUnderstood("Didn't understand that command.")
        } else {
            Interpretation.Understood(action, Interpretation.Source.SERVER)
        }
    }
}
