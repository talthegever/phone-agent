package com.phoneagent.app.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Sets the reminders again after the phone restarts or the app is updated.
 * MIUI delivers the restart only to apps with "Autostart" turned on; without
 * it the reminders come back when the app is next opened (MainActivity).
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> ReminderScheduler(context).restore("phone restarted")
            Intent.ACTION_MY_PACKAGE_REPLACED -> ReminderScheduler(context).restore("app updated")
        }
    }
}
