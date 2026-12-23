package com.phoneagent.app.intent

import com.phoneagent.app.intent.Interpretation.NotUnderstood
import com.phoneagent.app.intent.Interpretation.Source
import com.phoneagent.app.intent.Interpretation.Understood
import com.phoneagent.app.network.BrainServerException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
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
}
