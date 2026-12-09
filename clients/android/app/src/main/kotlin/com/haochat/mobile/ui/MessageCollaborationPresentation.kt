package com.haochat.mobile.ui

import com.haochat.mobile.model.ChatMessage
import com.haochat.mobile.model.MessageConfirmation

internal fun messageStatusLabels(message: ChatMessage): List<String> = buildList {
    if (message.important) add("重要")
    if (message.editedAt != null) add("已编辑")
}

internal fun canConfirmImportant(
    message: ChatMessage,
    currentUserId: String?,
    confirmation: MessageConfirmation?,
): Boolean = message.important && message.recalledAt == null && message.senderUserId != currentUserId &&
    confirmation?.confirmedByMe != true

internal fun confirmationProgress(confirmation: MessageConfirmation?): String? = confirmation?.let {
    "${it.confirmedCount}/${it.requiredCount} 人已确认"
}

internal fun directMessageActions(
    message: ChatMessage,
    currentUserId: String?,
    confirmation: MessageConfirmation?,
): List<String> = buildList {
    if (message.important && message.recalledAt == null && message.senderUserId != currentUserId) {
        if (canConfirmImportant(message, currentUserId, confirmation)) add("CONFIRM")
        add("REPLY")
    }
}

internal fun canEditMessage(message: ChatMessage, currentUserId: String?): Boolean =
    message.senderUserId == currentUserId && message.recalledAt == null && message.messageType == "TEXT"

internal fun canRecallMessage(message: ChatMessage, currentUserId: String?): Boolean =
    message.senderUserId == currentUserId && message.recalledAt == null

internal fun focusedMessageDisplayIndex(messages: List<ChatMessage>, focusedMessageId: String?): Int? {
    if (focusedMessageId == null) return null
    return messages.asReversed().indexOfFirst { it.id == focusedMessageId }.takeIf { it >= 0 }
}

internal fun shouldShowJumpToLatest(firstVisibleItemIndex: Int, totalMessages: Int): Boolean =
    totalMessages > 1 && firstVisibleItemIndex > 1

internal fun composerSendEnabled(draft: String, messageSending: Boolean, fileReading: Boolean): Boolean =
    draft.isNotBlank() && !messageSending && !fileReading

internal fun messageDraftCounter(draft: String): String = "${draft.length.coerceAtMost(4000)}/4000"
