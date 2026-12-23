package com.phoneagent.app.action

import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** How a time is written in messages shown to the user. */
object TimeText {
    private val pattern = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm", Locale.ENGLISH)

    fun format(time: OffsetDateTime, zone: ZoneId = ZoneId.systemDefault()): String =
        time.atZoneSameInstant(zone).format(pattern)
}
