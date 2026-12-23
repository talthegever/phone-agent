package com.phoneagent.app.rules

import com.phoneagent.app.intent.ActionIntent
import com.phoneagent.app.intent.ActionIntent.Call
import com.phoneagent.app.intent.ActionIntent.CloseApp
import com.phoneagent.app.intent.ActionIntent.OpenApp
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class PhoneRulesAppAndCallTest {
    // A Sunday.
    private val now = ZonedDateTime.parse("2026-11-15T18:10:00+02:00[Asia/Jerusalem]")

    private fun check(table: List<Pair<String, ActionIntent?>>) {
        val failures = table.mapNotNull { (command, expected) ->
            val actual = PhoneRules.parse(command, now)
            if (actual == expected) null else "'${command.take(60)}': expected $expected, got $actual"
        }
        assertEquals(emptyList<String>(), failures)
    }

    @Test
    fun openAndCloseParse() {
        check(
            listOf(
                "open spotify" to OpenApp("spotify"),
                "Open Spotify." to OpenApp("Spotify"),
                "please open spotify" to OpenApp("spotify"),
                "open spotify please" to OpenApp("spotify"),
                "launch the camera" to OpenApp("camera"),
                "open the camera app" to OpenApp("camera"),
                "open google maps" to OpenApp("google maps"),
                "open 9gag" to OpenApp("9gag"),
                "close chrome" to CloseApp("chrome"),
                "open call recorder" to OpenApp("call recorder"),
                "open play store" to OpenApp("play store"),
                "open google play" to OpenApp("google play"),
                "open google play store" to OpenApp("google play store"),
            ),
        )
    }

    @Test
    fun callsParse() {
        check(
            listOf(
                "call mom" to Call("mom", null),
                "dial mom" to Call("mom", null),
                "call ביבי" to Call("ביבי", null),
                "call Dr. Cohen" to Call("Dr. Cohen", null),
                "call Mrs. J. Cohen" to Call("Mrs. J. Cohen", null),
                "call April" to Call("April", null),
                "call May" to Call("May", null),
                "call Jan Cohen" to Call("Jan Cohen", null),
                "dial 054-555-1234" to Call(null, "0545551234"),
                "call 054 555 1234" to Call(null, "0545551234"),
                "call +972 54-555-1234" to Call(null, "+972545551234"),
            ),
        )
    }

    @Test
    fun everythingElseIsLeftToTheServer() {
        val commands = listOf(
            "", "   ", "open", "open the", "open the app", "call", "call 5",
            "call mom and open spotify", "call mom, open spotify", "open spotify then call mom",
            "call mom and dad", "call me an uber", "call me", "call a taxi", "call the bank",
            "call mom at 5pm", "call mom tomorrow", "call mom on speaker", "call back", "call it off",
            "call nine one one", "call 054-555-1234 tomorrow", "call +", "don't call mom",
            "video call mom", "open spotify and play music", "open spotify or youtube",
            "open spotify in 20 minutes", "open settings no wait chrome", "open a new tab", "open up",
            "start spotify", "start a timer", "what's the weather like",
            "asdkjf random gibberish blah", "open " + "a".repeat(4995),
        )
        check(commands.map { it to null })
    }

    @Test
    fun wordsThatAreNotPartOfANameAreNotSwallowed() {
        val commands = listOf(
            // A day or month after the name.
            "call mom Friday", "open spotify Monday", "call mom sept", "close chrome fri",
            // A second command.
            "open spotify call mom", "close chrome open spotify", "open spotify. call mom",
            "call mom. open spotify", "open spotify. play music",
            // A word with no letter or digit.
            "call -", "call '", "open +", "open &", "open AT & T",
            "call his mom", "call mom via whatsapp",
            // A verb for something to do inside the app, or after the call.
            "open youtube play despacito", "open whatsapp message dana", "open whatsapp search dana",
            "open whatsapp text dana", "open whatsapp send hi", "open spotify cancel", "open spotify stop",
            // A full stop that ends a sentence, not an abbreviation.
            "call mom. play music", "call dan. thanks",
        ) + "his your our their via using thanks urgently asap tmrw weekend daily weekly"
            .split(" ")
            .flatMap { listOf("call mom $it", "open spotify $it") }
        check(commands.map { it to null })
    }
}
