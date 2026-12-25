package com.phoneagent.app.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.phoneagent.app.diagnostics.AppLog
import java.time.Instant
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
    private val pending = PendingReminders(
        load = { preferences.getString(KEY_PENDING, null) },
        save = { preferences.edit().putString(KEY_PENDING, it).commit() },
        onUnreadable = { AppLog.e("the stored reminders can't be read", it) },
    )

    /** Returns true if scheduled, false if the OS refused (e.g. exact-alarm
     * permission not granted on this Android version). */
    fun schedule(title: String, time: OffsetDateTime): Boolean {
        val reminder = PendingReminder(reminderIds.next(), title, time.toInstant().toEpochMilli())
        // Stored first, so there is never an alarm that a restart would lose.
        pending.add(reminder)
        val isSet = setAlarm(reminder)
        if (!isSet) pending.remove(reminder.id)
        return isSet
    }

    /**
     * Sets every waiting reminder again: after a restart or a force-stop
     * Android has dropped the alarms, and setting one that still exists only
     * replaces it. One whose time has passed fires at once.
     */
    fun restore(why: String) {
        val reminders = pending.all()
        val set = reminders.count { setAlarm(it) }
        AppLog.d("reminders set again ($why): $set of ${reminders.size}")
    }

    /** To be called when reminder [id] fires. */
    fun fired(id: Int) = pending.remove(id)

    fun waiting(): Int = pending.all().size

    private fun setAlarm(reminder: PendingReminder): Boolean {
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(ReminderReceiver.EXTRA_TITLE, reminder.title)
            putExtra(ReminderReceiver.EXTRA_ID, reminder.id)
            putExtra(ReminderReceiver.EXTRA_DUE, reminder.atMillis)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            reminder.id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return try {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                reminder.atMillis,
                pendingIntent,
            )
            AppLog.d("alarm ${reminder.id} set for ${Instant.ofEpochMilli(reminder.atMillis)}")
            true
        } catch (e: SecurityException) {
            AppLog.e("alarm ${reminder.id} refused", e)
            false
        }
    }

    private companion object {
        const val KEY_LAST_ID = "last_reminder_id"
        const val KEY_PENDING = "pending"
    }
}
