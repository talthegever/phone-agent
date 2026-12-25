package com.phoneagent.app.action

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import com.phoneagent.app.diagnostics.AppLog
import com.phoneagent.app.intent.ActionIntent
import com.phoneagent.app.reminder.ClockAlarm
import com.phoneagent.app.reminder.ClockApp
import com.phoneagent.app.reminder.ReminderScheduler
import com.phoneagent.app.resolver.AppResolver
import com.phoneagent.app.resolver.ContactResolver
import java.time.ZonedDateTime
import java.util.TimeZone

/**
 * The deterministic dispatcher described in design.txt section 3/4: exactly
 * one function per ActionIntent case, each calling a fixed Android API.
 * Nothing here is built dynamically from model output: a server answer has
 * passed IntentMapper's schema check by the time it reaches this class, and the
 * phone's own rules build the sealed type directly.
 *
 * Call execute() from a background thread; several branches query content
 * providers (contacts, calendar) and none of them should run on the UI thread.
 */
class ActionExecutor(
    private val context: Context,
    private val appResolver: AppResolver = AppResolver(context),
    private val contactResolver: ContactResolver = ContactResolver(context),
    private val reminderScheduler: ReminderScheduler = ReminderScheduler(context),
    private val clockApp: ClockApp = ClockApp(context),
) {
    fun execute(action: ActionIntent): ExecutionResult = try {
        when (action) {
            is ActionIntent.OpenApp -> openApp(action.appName)
            is ActionIntent.CloseApp -> closeApp()
            is ActionIntent.Call -> call(action)
            is ActionIntent.CreateCalendarEvent -> createCalendarEvent(action)
            is ActionIntent.CreateReminder -> createReminder(action)
            ActionIntent.Unknown -> ExecutionResult.Failure("Didn't understand that command.")
        }
    } catch (e: SecurityException) {
        // A required runtime permission wasn't granted. This must surface as
        // a Failure that says so - letting it propagate would crash the app.
        AppLog.e("missing permission for $action", e)
        ExecutionResult.Failure("Missing a required permission (${e.message}).")
    } catch (e: Exception) {
        // Anything else the phone throws is an execution failure too, not a
        // server problem.
        AppLog.e("execution failed for $action", e)
        ExecutionResult.Failure("That didn't work on the phone (${e.message}).")
    }

    private fun openApp(appName: String): ExecutionResult {
        val resolved = appResolver.resolve(appName)
            ?: return ExecutionResult.Failure("No installed app matches \"$appName\".")

        val launchIntent = context.packageManager.getLaunchIntentForPackage(resolved.packageName)
            ?: return ExecutionResult.Failure("${resolved.label} can't be launched.")

        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(launchIntent)
        return ExecutionResult.Success("Opened ${resolved.label}.")
    }

    /**
     * Deferred (CLAUDE.md decision 5b). A normal app can't close another
     * app, and the earlier attempts here reported success without closing
     * anything. Until a real mechanism exists this says so instead.
     */
    private fun closeApp(): ExecutionResult =
        ExecutionResult.Failure("Closing apps isn't supported yet.")

    private fun call(action: ActionIntent.Call): ExecutionResult {
        action.phoneNumber?.let { return dial(it, action.contactName) }
        val name = action.contactName ?: return ExecutionResult.Failure("Couldn't tell who to call.")
        val contacts = contactResolver.resolve(name)
        return when (contacts.size) {
            0 -> ExecutionResult.Failure("Couldn't find a number for \"$name\".")
            1 -> contacts.single().let { dial(it.phoneNumber, it.displayName) }
            else -> ExecutionResult.Choose("${contacts.size} numbers fit \"$name\". Which one?", contacts)
        }
    }

    private fun dial(number: String, name: String?): ExecutionResult {
        val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(dialIntent)
        return ExecutionResult.Success("Opened dialer for ${if (name == null) number else "$name, $number"}.")
    }

    private fun createCalendarEvent(action: ActionIntent.CreateCalendarEvent): ExecutionResult {
        if (PastTime.isPast(action.startTime)) {
            val start = TimeText.format(action.startTime)
            return ExecutionResult.Failure("That start time ($start) has already passed.")
        }

        val givenEnd = action.endTime
        if (givenEnd != null && EventEnd.isInvalid(action.startTime, givenEnd)) {
            val start = TimeText.format(action.startTime)
            return ExecutionResult.Failure(
                if (givenEnd.isEqual(action.startTime)) {
                    "That event would end at the same time it starts ($start)."
                } else {
                    "That event would end (${TimeText.format(givenEnd)}) before it starts ($start)."
                },
            )
        }

        val calendarId = defaultCalendarId()
            ?: return ExecutionResult.Failure("No writable calendar found to add the event to.")

        val endMillis = (action.endTime ?: action.startTime.plusHours(1))
            .toInstant().toEpochMilli()

        val values = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, calendarId)
            put(CalendarContract.Events.TITLE, action.title)
            put(CalendarContract.Events.DTSTART, action.startTime.toInstant().toEpochMilli())
            put(CalendarContract.Events.DTEND, endMillis)
            put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
        }

        val event = context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
            ?: return ExecutionResult.Failure("Couldn't create the calendar event.")
        AppLog.d("calendar $calendarId, event ${event.lastPathSegment}")

        val start = TimeText.format(action.startTime)
        val until = givenEnd?.let { " until ${TimeText.format(it)}" }.orEmpty()
        return ExecutionResult.Success("Added \"${action.title}\" to your calendar for $start$until.")
    }

    private fun createReminder(action: ActionIntent.CreateReminder): ExecutionResult {
        if (PastTime.isPast(action.time)) {
            return ExecutionResult.Failure("That time (${TimeText.format(action.time)}) has already passed.")
        }

        val minute = ClockAlarm.minuteFor(action.time, ZonedDateTime.now())
        if (minute != null) {
            val alarm = "\"${action.title}\" for ${TimeText.format(minute.toOffsetDateTime())}"
            when (clockApp.setAlarm(action.title, minute)) {
                ClockApp.Outcome.SET -> return ExecutionResult.Success("Alarm set in the Clock app: $alarm.")
                ClockApp.Outcome.SENT -> return ExecutionResult.Success(
                    "Alarm sent to the Clock app: $alarm. Another alarm rings before it, so I couldn't check it was set.",
                )
                // A reminder must not be lost, so PhoneAgent keeps this one itself.
                ClockApp.Outcome.NOT_SET -> Unit
            }
        }

        return if (reminderScheduler.schedule(action.title, action.time)) {
            val why = if (minute == null) {
                "the Clock app only takes the next 24 hours"
            } else {
                "I couldn't see the alarm in the Clock app"
            }
            ExecutionResult.Success(
                "Reminder set: \"${action.title}\" for ${TimeText.format(action.time)}. PhoneAgent will ring, as $why.",
            )
        } else {
            ExecutionResult.Failure("Couldn't schedule the reminder (exact-alarm permission missing?).")
        }
    }

    /**
     * A calendar the event can actually be written to: visible, with at
     * least contributor access, the account's primary calendar first.
     * "First visible calendar" isn't good enough - that can be a read-only
     * holidays or birthdays calendar.
     */
    private fun defaultCalendarId(): Long? {
        val projection = arrayOf(CalendarContract.Calendars._ID)
        context.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            projection,
            "${CalendarContract.Calendars.VISIBLE} = 1 AND " +
                "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ?",
            arrayOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString()),
            "${CalendarContract.Calendars.IS_PRIMARY} DESC, ${CalendarContract.Calendars._ID} ASC",
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                return cursor.getLong(cursor.getColumnIndexOrThrow(CalendarContract.Calendars._ID))
            }
        }
        return null
    }
}
