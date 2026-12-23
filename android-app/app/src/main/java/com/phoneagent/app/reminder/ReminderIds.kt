package com.phoneagent.app.reminder

/**
 * A counter for reminder ids. [load] and [save] are the persistent store, so
 * that ids stay unique across process restarts.
 */
class ReminderIds(private val load: () -> Int, private val save: (Int) -> Unit) {
    @Synchronized
    fun next(): Int {
        val last = load()
        val id = if (last == Int.MAX_VALUE) 1 else last + 1
        save(id)
        return id
    }
}
