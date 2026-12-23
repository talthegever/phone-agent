package com.phoneagent.app.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import java.time.OffsetDateTime

class ReminderScheduler(private val context: Context) {

    // Ids come from a counter, not the title: an id is the alarm's identity,
    // so two reminders sharing one would replace each other. Alarms outlive
    // the process, so the counter is persisted, with commit() so it is on disk
    // before the alarm that uses it exists.
    private val preferences =
        context.getSharedPreferences("phoneagent_reminders", Context.MODE_PRIVATE)
    private val reminderIds = ReminderIds(
        load = { preferences.getInt(KEY_LAST_ID, 0) },
        save = { preferences.edit().putInt(KEY_LAST_ID, it).commit() },
    )

    /** Returns true if scheduled, false if the OS refused (e.g. exact-alarm
     * permission not granted on this Android version). */
    fun schedule(title: String, time: OffsetDateTime): Boolean {
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val triggerAtMillis = time.toInstant().toEpochMilli()
        val requestCode = reminderIds.next()

        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(ReminderReceiver.EXTRA_TITLE, title)
            putExtra(ReminderReceiver.EXTRA_ID, requestCode)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return try {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pendingIntent,
            )
            true
        } catch (e: SecurityException) {
            false
        }
    }

    private companion object {
        const val KEY_LAST_ID = "last_reminder_id"
    }
}
