package com.phoneagent.app.diagnostics

import android.content.Context
import android.util.Log
import java.io.File

/**
 * The app's log: logcat, plus a file the user can share from the app without
 * a debugging connection. It holds what was said, contact names and reminder
 * titles, so it stays out of backups and leaves the phone only when shared.
 */
object AppLog {
    private const val TAG = "PhoneAgent"
    private const val MAX_BYTES = 300_000L

    @Volatile
    private var file: LogFile? = null

    fun start(context: Context) {
        file = LogFile(File(context.noBackupFilesDir, "log.txt"), MAX_BYTES)
    }

    fun d(text: String) {
        Log.d(TAG, text)
        file?.append(text)
    }

    fun e(text: String, error: Throwable? = null) {
        Log.e(TAG, text, error)
        file?.append("ERROR $text", error)
    }

    fun lines(): List<String> = file?.lines().orEmpty()
}
