package com.phoneagent.app.action

import java.time.OffsetDateTime

/** An event's end, when given, has to come after its start. */
object EventEnd {
    fun isInvalid(start: OffsetDateTime, end: OffsetDateTime?): Boolean =
        end != null && !end.toInstant().isAfter(start.toInstant())
}
