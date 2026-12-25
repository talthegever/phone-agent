package com.phoneagent.app.diagnostics

import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * A log on disk that keeps the newest entries: once [file] passes [maxBytes]
 * it becomes the ".old" file, replacing the previous one. A log that can't be
 * written is never a reason for the app to fail.
 */
class LogFile(
    private val file: File,
    private val maxBytes: Long,
    private val clock: () -> LocalDateTime = LocalDateTime::now,
) {
    private val old = File(file.path + ".old")

    @Synchronized
    fun append(text: String, error: Throwable? = null) {
        val entry = if (error == null) text else "$text\n${error.stackTraceToString().trimEnd()}"
        // Later lines are indented, so that every entry still starts with its time.
        val body = entry.take(MAX_ENTRY).replace("\r", "").replace("\t", "").replace("\n", "\n    ")
        try {
            if (file.length() > maxBytes) {
                old.delete()
                file.renameTo(old)
            }
            file.appendText("${clock().format(TIME)}  $body\n", Charsets.UTF_8)
        } catch (e: IOException) {
            // Nowhere left to report it.
        }
    }

    /** Everything kept, oldest first. */
    @Synchronized
    fun lines(): List<String> = listOf(old, file).flatMap {
        try {
            if (it.isFile) it.readLines(Charsets.UTF_8) else emptyList()
        } catch (e: IOException) {
            emptyList()
        }
    }

    private companion object {
        const val MAX_ENTRY = 8_000
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT)
    }
}
