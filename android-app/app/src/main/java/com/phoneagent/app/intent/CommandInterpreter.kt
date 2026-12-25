package com.phoneagent.app.intent

import com.phoneagent.app.network.BrainServerException
import com.phoneagent.app.rules.AmOrPm
import com.phoneagent.app.rules.PhoneRules
import java.time.ZonedDateTime

/** What a command was taken to mean, or why it was not understood. */
sealed class Interpretation {
    enum class Source { PHONE, SERVER }

    /** [alternative] is a second reading, for when nothing on the phone has the name in [action]. */
    data class Understood(
        val action: ActionIntent,
        val source: Source,
        val alternative: ActionIntent? = null,
    ) : Interpretation()

    data class NotUnderstood(val reason: String, val cause: Exception? = null) : Interpretation()

    /** Understood except for am or pm. The reply goes back to [CommandInterpreter.interpret] with this. */
    data class Asks(val question: AmOrPm, val retriesLeft: Int = MAX_RETRIES) : Interpretation() {
        /** What a reply that settles nothing, or silence, leads to: the same question, then [Dropped]. */
        fun unanswered(): Interpretation =
            if (retriesLeft > 0) {
                copy(retriesLeft = retriesLeft - 1)
            } else {
                Dropped("No clear AM or PM, so nothing was added.")
            }
    }

    /** The question was never answered, so nothing is done. */
    data class Dropped(val reason: String) : Interpretation()

    private companion object {
        const val MAX_RETRIES = 2
    }
}

/**
 * The phone's rules first, the server only for what no rule matches
 * (CLAUDE.md decision 8). Nothing here executes anything.
 *
 * [askServer] returns the server's raw JSON; null when no server is
 * configured. Blocking: call off the UI thread.
 */
class CommandInterpreter(private val askServer: ((String) -> String)?) {
    /** [open] is the question [text] may be the reply to, if one is open. */
    fun interpret(
        text: String,
        now: ZonedDateTime = ZonedDateTime.now(),
        open: Interpretation.Asks? = null,
    ): Interpretation {
        open?.question?.answer(text)?.let { return Interpretation.Understood(it, Interpretation.Source.PHONE) }
        PhoneRules.parse(text, now)?.let {
            return Interpretation.Understood(it, Interpretation.Source.PHONE, PhoneRules.alternative(text, now))
        }
        PhoneRules.question(text, now)?.let { return Interpretation.Asks(it) }
        // A reply that settles nothing is no command for the server either.
        if (open != null) return open.unanswered()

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

        val answered = IntentMapper.fromJson(raw)
        return if (answered is ActionIntent.Unknown) {
            Interpretation.NotUnderstood("Didn't understand that command.")
        } else {
            Interpretation.Understood(answered, Interpretation.Source.SERVER)
        }
    }
}
