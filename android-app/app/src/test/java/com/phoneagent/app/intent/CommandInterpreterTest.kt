package com.phoneagent.app.intent

import com.phoneagent.app.intent.Interpretation.Asks
import com.phoneagent.app.intent.Interpretation.Dropped
import com.phoneagent.app.intent.Interpretation.NotUnderstood
import com.phoneagent.app.intent.Interpretation.Source
import com.phoneagent.app.intent.Interpretation.Understood
import com.phoneagent.app.network.BrainServerException
import com.phoneagent.app.rules.AmOrPm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.time.OffsetDateTime
import java.time.ZonedDateTime

class CommandInterpreterTest {
    private val now = ZonedDateTime.parse("2026-11-15T18:10:00+02:00[Asia/Jerusalem]")

    /** Deliberately matched by no rule, with spacing a tidy-up would change. */
    private val unmatched = "  Could you   put Spotify on, please?  "

    private fun interpret(text: String, askServer: ((String) -> String)?): Interpretation =
        CommandInterpreter(askServer).interpret(text, now)

    @Test
    fun `a rule match needs no server`() {
        assertEquals(
            Understood(ActionIntent.OpenApp("spotify"), Source.PHONE),
            interpret("open spotify", askServer = null),
        )
    }

    @Test
    fun `a rule match never calls the server`() {
        assertEquals(
            Understood(ActionIntent.OpenApp("spotify"), Source.PHONE),
            interpret("open spotify") { fail("the server must not be asked"); "" },
        )
    }

    @Test
    fun `a repeated name comes with a second reading`() {
        assertEquals(
            Understood(ActionIntent.OpenApp("chrome chrome"), Source.PHONE, ActionIntent.OpenApp("chrome")),
            interpret("open chrome chrome", askServer = null),
        )
    }

    @Test
    fun `a repeated reply answers the question`() {
        val asks = interpret("add lunch at 1", askServer = null) as Asks

        assertEquals(
            Understood(asks.question.pm, Source.PHONE),
            CommandInterpreter(null).interpret("PM. PM.", now, asks),
        )
    }

    @Test
    fun `an unmatched sentence reaches the server verbatim`() {
        val asked = mutableListOf<String>()

        val result = interpret(unmatched) {
            asked += it
            """{"intent":"OpenApp","slots":{"app_name":"spotify"}}"""
        }

        assertEquals(listOf(unmatched), asked)
        assertEquals(Understood(ActionIntent.OpenApp("spotify"), Source.SERVER), result)
    }

    @Test
    fun `no rule and no server says so`() {
        assertEquals(
            NotUnderstood("No simple command matched, and no server is set up (see Settings)."),
            interpret(unmatched, askServer = null),
        )
    }

    @Test
    fun `an Unknown from the server is not understood`() {
        assertEquals(
            NotUnderstood("Didn't understand that command."),
            interpret(unmatched) { """{"intent":"Unknown","slots":{}}""" },
        )
    }

    @Test
    fun `a reply that is not JSON is not understood`() {
        assertEquals(
            NotUnderstood("Didn't understand that command."),
            interpret(unmatched) { "<html>Bad Gateway</html>" },
        )
    }

    @Test
    fun `a server error carries its message and cause`() {
        val error = BrainServerException("model provider rejected the key")

        val result = interpret(unmatched) { throw error } as NotUnderstood

        assertEquals("the server couldn't process that (model provider rejected the key)", result.reason)
        assertSame(error, result.cause)
    }

    @Test
    fun `an unreachable server carries its message and cause`() {
        val error = IOException("timeout")

        val result = interpret(unmatched) { throw error } as NotUnderstood

        assertEquals("couldn't reach the server (timeout)", result.reason)
        assertSame(error, result.cause)
    }

    private val lunch = "add lunch with dana at 1"
    private val oneAm = lunchAt("2026-11-16T01:00:00+02:00")
    private val onePm = lunchAt("2026-11-16T13:00:00+02:00")
    private val asks = Asks(AmOrPm("1 AM or 1 PM?", am = oneAm, pm = onePm), retriesLeft = 2)

    private fun lunchAt(time: String) =
        ActionIntent.CreateCalendarEvent("lunch with dana", OffsetDateTime.parse(time), null)

    private fun reply(text: String, open: Asks = asks): Interpretation =
        CommandInterpreter { fail("the server must not be asked"); "" }.interpret(text, now, open)

    @Test
    fun `an event that could be at night is asked about on the phone`() {
        assertEquals(asks, interpret(lunch) { fail("the server must not be asked"); "" })
    }

    @Test
    fun `the reply settles the question`() {
        assertEquals(Understood(onePm, Source.PHONE), reply("PM"))
        assertEquals(Understood(oneAm, Source.PHONE), reply("1 a.m."))
    }

    @Test
    fun `an unclear reply repeats the question twice, then nothing is done`() {
        val second = reply("banana")
        assertEquals(asks.copy(retriesLeft = 1), second)
        val third = reply("banana", second as Asks)
        assertEquals(asks.copy(retriesLeft = 0), third)
        assertEquals(
            Dropped("No clear AM or PM, so nothing was added."),
            reply("banana", third as Asks),
        )
    }

    @Test
    fun `silence counts as an unclear reply`() {
        assertEquals(asks.copy(retriesLeft = 1), asks.unanswered())
        assertEquals(
            Dropped("No clear AM or PM, so nothing was added."),
            asks.copy(retriesLeft = 0).unanswered(),
        )
    }

    @Test
    fun `another command the phone knows replaces the question`() {
        assertEquals(Understood(ActionIntent.OpenApp("spotify"), Source.PHONE), reply("open spotify"))
    }

    @Test
    fun `repeating the command asks afresh`() {
        assertEquals(asks, reply(lunch, asks.copy(retriesLeft = 0)))
    }
}
