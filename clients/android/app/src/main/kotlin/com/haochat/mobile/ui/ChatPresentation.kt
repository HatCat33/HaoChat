package com.haochat.mobile.ui

import com.haochat.mobile.model.ChatMessage
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

data class MessageTimelinePresentation(
    val continuation: Boolean,
    val dateLabel: String?,
)

fun buildMessageTimelinePresentation(
    messages: List<ChatMessage>,
    zone: ZoneId = ZoneId.systemDefault(),
    today: LocalDate = LocalDate.now(zone),
): Map<String, MessageTimelinePresentation> {
    val ordered = messages.sortedBy(ChatMessage::sequence)
    val dateMarkers = buildMessageDateMarkers(ordered, zone, today)
    return ordered.mapIndexed { index, message ->
        val previous = ordered.getOrNull(index - 1)
        message.id to MessageTimelinePresentation(
            continuation = previous != null && messagesCanShareVisualGroup(previous, message, zone),
            dateLabel = dateMarkers[message.id],
        )
    }.toMap(linkedMapOf())
}

fun messagesCanShareVisualGroup(
    previous: ChatMessage,
    current: ChatMessage,
    zone: ZoneId = ZoneId.systemDefault(),
): Boolean {
    if (!previous.isGroupablePlainText() || !current.isGroupablePlainText()) return false
    if (previous.senderUserId != current.senderUserId || current.sequence != previous.sequence + 1) return false
    val previousInstant = parseMessageInstant(previous.createdAt) ?: return false
    val currentInstant = parseMessageInstant(current.createdAt) ?: return false
    if (currentInstant.isBefore(previousInstant)) return false
    if (previousInstant.atZone(zone).toLocalDate() != currentInstant.atZone(zone).toLocalDate()) return false
    return java.time.Duration.between(previousInstant, currentInstant).toMinutes() <= 5
}

private fun ChatMessage.isGroupablePlainText(): Boolean =
    messageType == "TEXT" && recalledAt == null && !important && replyToMessageId == null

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
