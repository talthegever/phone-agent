package com.phoneagent.app.diagnostics

import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.FileProvider
import com.phoneagent.app.BuildConfig
import com.phoneagent.app.permissions.PermissionManager
import com.phoneagent.app.reminder.NotificationHelper
import com.phoneagent.app.reminder.ReminderScheduler
import com.phoneagent.app.settings.SettingsStore
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What the user sends when something didn't work: the state of the phone, then the log. */
object Report {
    private const val COPIED_LINES = 200

    /** The app, the phone, and every setting that is known to stop a command from working. */
    fun state(context: Context): List<String> = listOf(
        "app" to { "${BuildConfig.VERSION_NAME} (${BuildConfig.GIT_COMMIT})" },
        "phone" to { "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}, ${Build.VERSION.INCREMENTAL}" },
        "language, time zone" to { "${Locale.getDefault()}, ${ZoneId.systemDefault()}" },
        "missing permissions" to {
            PermissionManager.missingPermissions(context).joinToString { it.substringAfterLast('.') }.ifEmpty { "none" }
        },
        "exact alarms allowed" to { PermissionManager.canScheduleExactAlarms(context) },
        "notifications allowed" to { NotificationManagerCompat.from(context).areNotificationsEnabled() },
        "reminder channel importance" to {
            context.getSystemService(NotificationManager::class.java)
                .getNotificationChannel(NotificationHelper.CHANNEL_ID)?.importance ?: "not created yet"
        },
        "exempt from battery saving" to {
            context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
        },
        "speech service" to { Settings.Secure.getString(context.contentResolver, "voice_recognition_service") },
        "server" to { SettingsStore(context).run { if (isConfigured) "$serverHost:$serverPort" else "none" } },
        "reminders waiting" to { ReminderScheduler(context).waiting() },
    ).map { (name, value) ->
        // One unreadable setting must not cost the whole report.
        "$name: ${runCatching { value() }.getOrElse { "unreadable (${it.message})" }}"
    }

    private fun text(context: Context, log: List<String>): String =
        (state(context) + "" + log).joinToString("\n")

    /** The end of the log, short enough to paste into a chat. */
    fun copy(context: Context) {
        val text = text(context, AppLog.lines().takeLast(COPIED_LINES))
        context.getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText("PhoneAgent log", text))
    }

    /** Opens the share sheet with the whole log as a text file. */
    fun share(context: Context) {
        val folder = File(context.cacheDir, "reports")
        folder.deleteRecursively()
        folder.mkdirs()
        val time = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT))
        val file = File(folder, "phoneagent-log-$time.txt")
        file.writeText(text(context, AppLog.lines()), Charsets.UTF_8)

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.reports", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            // The share sheet itself reads the grant from the clip.
            clipData = ClipData.newRawUri(file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "Send the log"))
    }
}
