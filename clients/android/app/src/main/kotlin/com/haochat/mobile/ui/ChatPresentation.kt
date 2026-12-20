package com.haochat.mobile.ui

import com.haochat.mobile.model.ChatMessage
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

internal enum class ChatUnavailableAction { CALL, VOICE, EMOJI }

internal fun unavailableChatActionNotice(action: ChatUnavailableAction): String = when (action) {
    ChatUnavailableAction.CALL -> "通话能力尚未启用"
    ChatUnavailableAction.VOICE -> "语音能力尚未启用"
    ChatUnavailableAction.EMOJI -> "表情面板正在完善"
}

internal fun unavailableChatActionContentDescription(action: ChatUnavailableAction): String = when (action) {
    ChatUnavailableAction.CALL -> "通话暂不可用"
    ChatUnavailableAction.VOICE -> "语音输入暂不可用"
    ChatUnavailableAction.EMOJI -> "表情面板暂不可用"
}

data class MessageTimelinePresentation(
    val continuation: Boolean,
    val dateLabel: String?,
    val followedByContinuation: Boolean = false,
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
            followedByContinuation = ordered.getOrNull(index + 1)?.let {
                messagesCanShareVisualGroup(message, it, zone)
            } == true,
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
    val previousInstant = parseEventInstant(previous.createdAt) ?: return false
    val currentInstant = parseEventInstant(current.createdAt) ?: return false
    if (currentInstant.isBefore(previousInstant)) return false
    if (previousInstant.atZone(zone).toLocalDate() != currentInstant.atZone(zone).toLocalDate()) return false
    return java.time.Duration.between(previousInstant, currentInstant) <= java.time.Duration.ofMinutes(5)
}

private val clockFormatter = DateTimeFormatter.ofPattern("HH:mm")

internal fun messageClock(raw: String, zone: ZoneId = ZoneId.systemDefault()): String =
    parseEventInstant(raw)?.atZone(zone)?.format(clockFormatter).orEmpty()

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
        val date = parseEventInstant(message.createdAt)?.atZone(zone)?.toLocalDate() ?: return@forEach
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

internal enum class BubbleInteraction { RECALL_NOTICE, SELECT, OPEN }

internal fun bubbleInteraction(message: ChatMessage, selecting: Boolean) = when {
    message.recalledAt != null -> BubbleInteraction.RECALL_NOTICE
    selecting -> BubbleInteraction.SELECT
    else -> BubbleInteraction.OPEN
}

internal fun MessageTimelinePresentation.showFooter(message: ChatMessage, favorite: Boolean): Boolean =
    !followedByContinuation || message.editedAt != null || favorite

internal fun selectionExcerpt(message: ChatMessage): String = when {
    message.recalledAt != null -> "消息已撤回"
    message.messageType == "VOICE" -> "语音消息"
    message.messageType == "FILE" -> "受控文件"
    else -> message.content.take(180)
}
