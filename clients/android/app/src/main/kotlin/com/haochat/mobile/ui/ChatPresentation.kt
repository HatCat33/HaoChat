package com.haochat.mobile.ui

import com.haochat.mobile.model.ChatMessage
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

fun buildMessageDateMarkers(
    messages: List<ChatMessage>,
    zone: ZoneId = ZoneId.systemDefault(),
    today: LocalDate = LocalDate.now(zone),
): Map<String, String> {
    var previousDate: LocalDate? = null
    val markers = linkedMapOf<String, String>()
    messages.sortedBy(ChatMessage::sequence).forEach { message ->
        val date = parseMessageInstant(message.createdAt)?.atZone(zone)?.toLocalDate() ?: return@forEach
        if (date != previousDate) markers[message.id] = formatMessageDate(date, today)
        previousDate = date
    }
    return markers
}

private fun formatMessageDate(date: LocalDate, today: LocalDate): String = when (date) {
    today -> "今天"
    today.minusDays(1) -> "昨天"
    else -> if (date.year == today.year) date.format(DateTimeFormatter.ofPattern("M月d日"))
    else date.format(DateTimeFormatter.ofPattern("yyyy年M月d日"))
}

private fun parseMessageInstant(raw: String): Instant? = runCatching { Instant.parse(raw) }.getOrElse {
    runCatching { OffsetDateTime.parse(raw).toInstant() }.getOrNull()
}
