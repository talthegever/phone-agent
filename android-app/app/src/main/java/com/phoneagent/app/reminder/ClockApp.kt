package com.phoneagent.app.reminder

import android.app.AlarmManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import com.phoneagent.app.diagnostics.AppLog
import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime

/** Sets a real alarm in the phone's Clock app. */
class ClockApp(private val context: Context) {
    enum class Outcome {
        SET,

        /** Sent, but another alarm rings first and hides whether this one was set. */
        SENT,
        /** Refused, or never seen among the phone's alarms. */
        NOT_SET,
    }

    /**
     * Asks for an alarm at [minute] (see [ClockAlarm]). Android gives no answer
     * to that request, so this waits for the phone's next alarm to be this one.
     * Blocking: call off the UI thread.
     */
    fun setAlarm(title: String, minute: ZonedDateTime): Outcome {
        val due = minute.toInstant()
        val before = nextAlarm()
        val request = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, minute.hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, minute.minute)
            .putExtra(AlarmClock.EXTRA_MESSAGE, title)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(request)
        } catch (e: ActivityNotFoundException) {
            AppLog.e("no app takes alarms", e)
            return Outcome.NOT_SET
        } catch (e: SecurityException) {
            AppLog.e("the Clock app refused the alarm", e)
            return Outcome.NOT_SET
        }

        if (before != null && !before.isAfter(due)) {
            AppLog.d("alarm for $due sent to the Clock app; the next alarm was already $before, so it can't be checked")
            return Outcome.SENT
        }
        repeat(CHECKS) {
            Thread.sleep(CHECK_EVERY_MS)
            val next = nextAlarm()
            if (next != null && Duration.between(due, next).abs() < ONE_MINUTE) {
                AppLog.d("alarm for $due is set in the Clock app")
                return Outcome.SET
            }
        }
        AppLog.d("alarm for $due sent to the Clock app, but the next alarm is ${nextAlarm()}")
        return Outcome.NOT_SET
    }

    private fun nextAlarm(): Instant? =
        context.getSystemService(AlarmManager::class.java).nextAlarmClock?.let { Instant.ofEpochMilli(it.triggerTime) }

    private companion object {
        val ONE_MINUTE: Duration = Duration.ofMinutes(1)
        const val CHECKS = 20
        const val CHECK_EVERY_MS = 250L
    }
}
