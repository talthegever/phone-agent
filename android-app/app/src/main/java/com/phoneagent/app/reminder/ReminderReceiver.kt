package com.phoneagent.app.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.phoneagent.app.diagnostics.AppLog
import java.time.Duration
import java.time.Instant

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val title = intent.getStringExtra(EXTRA_TITLE) ?: return
        val id = intent.getIntExtra(EXTRA_ID, title.hashCode())
        // Alarms set by a version before EXTRA_DUE don't have it.
        val due = intent.getLongExtra(EXTRA_DUE, 0L).takeIf { it > 0 }?.let(Instant::ofEpochMilli)
        val now = Instant.now()
        val late = due?.let { "${Duration.between(it, now).toMillis() / 1000.0} s after its time" } ?: "due time unknown"
        AppLog.d("alarm $id fired, $late: $title")
        NotificationHelper.show(context, id, ReminderHeading.of(due, now), title)
        ReminderScheduler(context).fired(id)
    }

    companion object {
        const val EXTRA_TITLE = "title"
        const val EXTRA_ID = "id"
        const val EXTRA_DUE = "due"
    }
}
