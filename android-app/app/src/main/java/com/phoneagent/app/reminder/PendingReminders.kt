package com.phoneagent.app.reminder

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

@Serializable
data class PendingReminder(val id: Int, val title: String, val atMillis: Long)

/**
 * The reminders that have not fired yet. Android forgets every alarm when the
 * phone restarts or the app is force-stopped, so they are set again from here.
 * [load] and [save] are the persistent store.
 */
class PendingReminders(
    private val load: () -> String?,
    private val save: (String) -> Unit,
    private val onUnreadable: (Exception) -> Unit = {},
) {
    fun all(): List<PendingReminder> {
        val stored = load() ?: return emptyList()
        return try {
            Json.decodeFromString(FORMAT, stored)
        } catch (e: IllegalArgumentException) {
            onUnreadable(e)
            emptyList()
        }
    }

    fun add(reminder: PendingReminder) = change { all -> all.filter { it.id != reminder.id } + reminder }

    fun remove(id: Int) = change { all -> all.filter { it.id != id } }

    // The screen and the receivers each make their own instance over one store.
    private fun change(edit: (List<PendingReminder>) -> List<PendingReminder>) = synchronized(LOCK) {
        save(Json.encodeToString(FORMAT, edit(all())))
    }

    private companion object {
        val LOCK = Any()
        val FORMAT = ListSerializer(PendingReminder.serializer())
    }
}
