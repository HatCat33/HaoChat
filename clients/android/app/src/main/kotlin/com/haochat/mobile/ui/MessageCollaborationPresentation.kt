package com.haochat.mobile.ui

import com.haochat.mobile.model.ChatMessage
import com.haochat.mobile.model.MessageConfirmation

internal fun messageStatusLabels(message: ChatMessage): List<String> = buildList {
    if (message.important) add("重要")
    if (message.editedAt != null) add("已编辑")
}

internal fun messageFooterStatusLabels(message: ChatMessage, favorite: Boolean = false): List<String> = buildList {
    addAll(messageStatusLabels(message).filterNot { it == "重要" })
    if (favorite && message.recalledAt == null) add("已收藏")
    if (message.messageType == "VOICE" && message.recalledAt == null) add("受控语音")
    if (message.messageType == "FILE" && message.recalledAt == null) add("受控文件")
}

internal fun messageFooterAccessibilityLabel(
    message: ChatMessage,
    favorite: Boolean,
    confirmation: MessageConfirmation?,
): String? = buildList {
    addAll(messageFooterStatusLabels(message, favorite))
    confirmationProgress(confirmation)?.let(::add)
}.takeIf { it.isNotEmpty() }?.joinToString("，")

internal data class MessageMentionPresentation(val label: String, val emphasized: Boolean)

internal fun messageMentionPresentation(message: ChatMessage, currentUserId: String?): MessageMentionPresentation? = when {
    message.recalledAt != null -> null
    message.mentionAll -> MessageMentionPresentation("@所有人", emphasized = true)
    currentUserId != null && currentUserId in message.mentionedUserIds ->
        MessageMentionPresentation("@我", emphasized = true)
    message.mentionedUserIds.isNotEmpty() ->
        MessageMentionPresentation("提及 ${message.mentionedUserIds.size} 人", emphasized = false)
    else -> null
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

internal fun canCopyMessage(message: ChatMessage): Boolean =
    message.messageType == "TEXT" && message.recalledAt == null && message.content.isNotBlank()

internal fun canSelectMessage(message: ChatMessage): Boolean = message.recalledAt == null

internal data class MessageActionPresentation(
    val id: String,
    val label: String,
    val destructive: Boolean = false,
)

internal fun messageActionPresentations(
    message: ChatMessage,
    currentUserId: String?,
    favorite: Boolean,
    replyShownDirectly: Boolean,
): List<MessageActionPresentation> = buildList {
    if (message.recalledAt != null) return@buildList
    if (!replyShownDirectly) add(MessageActionPresentation("REPLY", "回复"))
    if (canCopyMessage(message)) add(MessageActionPresentation("COPY", "复制"))
    add(MessageActionPresentation("FORWARD", "站内转发"))
    add(MessageActionPresentation("MULTI_SELECT", "多选"))
    add(MessageActionPresentation("FAVORITE", if (favorite) "取消收藏" else "收藏"))
    if (canEditMessage(message, currentUserId)) add(MessageActionPresentation("EDIT", "编辑"))
    if (canRecallMessage(message, currentUserId)) {
        add(MessageActionPresentation("RECALL", "撤回", destructive = true))
    }
}

internal fun toggleMessageSelection(selected: Set<String>, message: ChatMessage, maximum: Int = 50): Set<String> {
    if (!canSelectMessage(message)) return selected
    if (message.id in selected) return selected - message.id
    if (selected.size >= maximum) return selected
    return selected + message.id
}

internal fun selectedForwardMessages(messages: List<ChatMessage>, selected: Set<String>): List<ChatMessage> =
    messages.filter { it.id in selected && canSelectMessage(it) }.sortedBy(ChatMessage::sequence)

internal fun mergedForwardEnabled(messages: List<ChatMessage>, selected: Set<String>): Boolean =
    selectedForwardMessages(messages, selected).size in 2..50

internal fun messageSelectionSummary(messages: List<ChatMessage>, selected: Set<String>): String =
    "已选择 ${selectedForwardMessages(messages, selected).size} 条消息"

internal fun messageActionPanelSummary(message: ChatMessage, mine: Boolean): String {
    val sender = if (mine) "我发送的消息" else message.senderDisplayName?.takeIf(String::isNotBlank) ?: "对方消息"
    val type = when (message.messageType) {
        "VOICE" -> "语音"
        "FILE" -> "文件"
        else -> "文本"
    }
    return "$sender · $type · ${formatConversationTime(message.createdAt)}"
}

internal fun focusedMessageDisplayIndex(messages: List<ChatMessage>, focusedMessageId: String?): Int? {
    if (focusedMessageId == null) return null
    return messages.asReversed().indexOfFirst { it.id == focusedMessageId }.takeIf { it >= 0 }
}

internal fun shouldShowJumpToLatest(firstVisibleItemIndex: Int, totalMessages: Int): Boolean =
    totalMessages > 1 && firstVisibleItemIndex > 1

internal fun composerSendEnabled(draft: String, messageSending: Boolean, fileReading: Boolean): Boolean =
    draft.isNotBlank() && !messageSending && !fileReading

internal fun messageDraftCounter(draft: String): String = "${draft.length.coerceAtMost(4000)}/4000"

internal fun shouldShowMessageDraftCounter(draft: String): Boolean = draft.length >= 3600

internal fun chatTopBarActions(group: Boolean): List<String> = buildList {
    add("SEARCH")
    if (group) add("GROUP_INFO")
}

internal data class ComposerToolPresentation(
    val id: String,
    val label: String,
    val selected: Boolean = false,
    val enabled: Boolean = true,
)

internal fun composerToolPresentations(
    group: Boolean,
    fileReading: Boolean,
    important: Boolean,
    canSendControlledImportant: Boolean = group,
): List<ComposerToolPresentation> = buildList {
    add(ComposerToolPresentation("IMAGE", if (fileReading) "读取中" else "图片", enabled = !fileReading))
    add(ComposerToolPresentation("CAMERA", if (fileReading) "读取中" else "拍摄", enabled = !fileReading))
    add(ComposerToolPresentation("FILE", if (fileReading) "读取中" else "文件", enabled = !fileReading))
    if (canSendControlledImportant) {
        add(ComposerToolPresentation("IMPORTANT", if (important) "已重要" else "重要", selected = important))
    }
    if (group) {
        add(ComposerToolPresentation("POLL", "投票"))
        add(ComposerToolPresentation("CHECK_IN", "签到"))
        add(ComposerToolPresentation("COLLECTION", "收集"))
        add(ComposerToolPresentation("MENTION", "提及"))
        add(ComposerToolPresentation("SEARCH", "查找"))
        add(ComposerToolPresentation("GROUP_INFO", "群详情"))
    }
}

internal fun canSendControlledImportant(groupRole: String?, tenantRole: String?): Boolean =
    groupRole != null && (groupRole in setOf("OWNER", "ADMIN") || tenantRole == "TENANT_ADMIN")

internal fun composerToolsAccessibilityLabel(expanded: Boolean, activeCount: Int): String = buildString {
    append(if (expanded) "收起聊天工具" else "展开聊天工具")
    if (activeCount > 0) append("，$activeCount 项已启用")
}
