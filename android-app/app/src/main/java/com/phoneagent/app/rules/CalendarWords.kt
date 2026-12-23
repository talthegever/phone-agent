package com.phoneagent.app.rules

/** Weekday and month names and their abbreviations, in lowercase. */
internal object CalendarWords {
    val ALL: Set<String> = (
        "monday tuesday wednesday thursday friday saturday sunday " +
            "january february march april may june july august september october november december " +
            "mon tue tues wed thu thur thurs fri sat sun jan feb mar apr jun jul aug sep sept oct nov dec"
        ).split(" ").toSet()
}
