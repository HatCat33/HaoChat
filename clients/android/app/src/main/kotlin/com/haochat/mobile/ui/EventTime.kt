package com.haochat.mobile.ui

import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Convert only timestamped events. A business date is not UTC midnight. */
internal enum class EventTime(pattern: String) {
    VERSION("uuuu-MM-dd"), AUDIT("uuuu-MM-dd HH:mm:ss xxx"), CALL("uuuu-MM-dd HH:mm"),
    SHORT("M月d日 HH:mm"), CLOCK("HH:mm");

    private val formatter = DateTimeFormatter.ofPattern(pattern, Locale.CHINA)

    fun display(raw: String, zone: ZoneId = ZoneId.systemDefault()): String = try {
        if (raw.length == 10) LocalDate.parse(raw).toString()
        else parseEventInstant(raw)?.atZone(zone)?.format(formatter) ?: "时间不可用"
    } catch (_: DateTimeException) {
        "时间不可用"
    }
}

internal fun parseEventInstant(raw: String?): Instant? {
    if (raw.isNullOrBlank()) return null
    return try {
        Instant.parse(raw)
    } catch (_: DateTimeException) {
        try { OffsetDateTime.parse(raw).toInstant() } catch (_: DateTimeException) { null }
    }
}
