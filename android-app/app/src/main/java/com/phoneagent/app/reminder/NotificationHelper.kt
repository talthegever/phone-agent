package com.phoneagent.app.reminder

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.phoneagent.app.R
import com.phoneagent.app.diagnostics.AppLog

object NotificationHelper {
    const val CHANNEL_ID = "reminder_alarms"

    /** Up to 1.1. A channel's sound can't be changed, so the one that rings is a new channel. */
    private const val SILENT_CHANNEL_ID = "reminders"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.reminder_channel_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.reminder_channel_description)
            // The alarm sound and the alarm volume, so a silenced phone still rings.
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            enableVibration(true)
        }
        manager.deleteNotificationChannel(SILENT_CHANNEL_ID)
        manager.createNotificationChannel(channel)
    }

    fun show(context: Context, notificationId: Int, heading: String, title: String) {
        ensureChannel(context)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(heading)
            .setContentText(title)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .build()

        try {
            NotificationManagerCompat.from(context)
                .notify(notificationId, notification)
            val allowed = NotificationManagerCompat.from(context).areNotificationsEnabled()
            AppLog.d("notification $notificationId posted" + if (allowed) "" else ", but notifications are turned off")
        } catch (e: SecurityException) {
            // POST_NOTIFICATIONS wasn't granted - nothing else to do from a
            // broadcast receiver with no UI to ask for it.
            AppLog.e("notification $notificationId refused", e)
        }
    }
}
