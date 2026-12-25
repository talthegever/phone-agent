package com.phoneagent.app.diagnostics

import java.io.File
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LogFileTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var file: File

    @Before
    fun setUp() {
        file = File(folder.root, "log.txt")
    }

    private fun log(maxBytes: Long = 100_000) =
        LogFile(file, maxBytes) { LocalDateTime.parse("2026-12-25T11:45:03.120") }

    @Test
    fun entriesAreKeptInOrderWithTheTime() {
        val log = log()
        log.append("heard: open spotify")
        log.append("did: Opened Spotify.")
        assertEquals(
            listOf(
                "2026-12-25 11:45:03.120  heard: open spotify",
                "2026-12-25 11:45:03.120  did: Opened Spotify.",
            ),
            log.lines(),
        )
    }

    @Test
    fun entriesSurviveARestart() {
        log().append("before")
        val log = log()
        log.append("after")
        assertEquals(listOf("before", "after"), log.lines().map { it.substringAfter("  ") })
    }

    @Test
    fun hebrewIsKept() {
        log().append("no contact matches: אמא")
        assertTrue(log().lines().single().endsWith("no contact matches: אמא"))
    }

    @Test
    fun anErrorBringsItsStackTraceIndented() {
        val log = log()
        log.append("server request failed", IllegalStateException("boom"))
        val lines = log.lines()
        assertTrue(lines[0].endsWith("server request failed"))
        assertEquals("    java.lang.IllegalStateException: boom", lines[1])
        assertTrue(lines.drop(1).all { it.startsWith("    ") })
    }

    @Test
    fun theOldestEntriesGoWhenItIsFullAndTheNewestStay() {
        val log = log(maxBytes = 1_000)
        repeat(200) { log.append("entry $it") }
        val lines = log.lines()
        assertTrue(lines.last().endsWith("entry 199"))
        assertTrue("${lines.size} lines", lines.size in 20..60)
        assertEquals("consecutive", lines.size, 200 - lines.first().substringAfter("entry ").toInt())
    }

    @Test
    fun aHugeEntryIsCut() {
        val log = log()
        log.append("x".repeat(50_000))
        assertTrue(log.lines().single().length < 10_000)
    }

    @Test
    fun aLogThatCannotBeWrittenDoesNotBreakTheApp() {
        // The path is a folder, so writing to it fails.
        file.mkdir()
        log().append("lost")
        assertEquals(emptyList<String>(), log().lines())
    }
}
