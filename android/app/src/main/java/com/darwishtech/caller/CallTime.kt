package com.darwishtech.caller

import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The hour for today's calls, and the day for older ones. */
fun callTime(millis: Long, now: ZonedDateTime = ZonedDateTime.now()): String {
    val time = Instant.ofEpochMilli(millis).atZone(now.zone)
    fun format(pattern: String) = time.format(DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH))
    return when (time.toLocalDate()) {
        now.toLocalDate() -> format("h:mm ") + if (time.hour < 12) "ص" else "م"
        now.toLocalDate().minusDays(1) -> "امبارح"
        else -> format(if (time.year == now.year) "d/M" else "d/M/yyyy")
    }
}
