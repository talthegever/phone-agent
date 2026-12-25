package com.phoneagent.app

import android.app.Application
import com.phoneagent.app.diagnostics.AppLog

/** Starts the log before anything else runs, reminders and boot included, and records crashes in it. */
class PhoneAgentApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppLog.start(this)
        AppLog.d("--- process started, app ${BuildConfig.VERSION_NAME} (${BuildConfig.GIT_COMMIT})")

        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            AppLog.e("crash on thread ${thread.name}", error)
            previous?.uncaughtException(thread, error)
        }
    }
}
