package com.haochat.mobile.ui

import com.haochat.mobile.model.ChatMessage

internal fun replyPreview(message: ChatMessage?): String = when {
    message == null -> "原消息暂不在当前记录中"
    message.recalledAt != null -> "原消息已撤回"
    message.messageType == "VOICE" -> "语音消息"
    message.messageType == "FILE" -> "文件消息"
    message.content.isBlank() -> "消息内容不可用"
    else -> message.content.replace(Regex("\\s+"), " ").take(80)
}

internal fun replyQuoteTitle(message: ChatMessage?): String = when {
    message == null -> "引用消息"
    message.recalledAt != null -> "原消息"
    !message.senderDisplayName.isNullOrBlank() -> "回复 ${message.senderDisplayName}"
    else -> "回复群成员"
}

internal enum class ReplySourceResolution { AVAILABLE, RECALLED, MISSING }

internal fun replySourceResolution(message: ChatMessage?): ReplySourceResolution = when {
    message == null -> ReplySourceResolution.MISSING
    message.recalledAt != null -> ReplySourceResolution.RECALLED
    else -> ReplySourceResolution.AVAILABLE
}

internal fun replyQuoteAccessibilityLabel(message: ChatMessage?): String = when (replySourceResolution(message)) {
    ReplySourceResolution.AVAILABLE -> "${replyQuoteTitle(message)}，点击定位原消息"
    ReplySourceResolution.RECALLED -> "原消息已撤回"
    ReplySourceResolution.MISSING -> "原消息暂不在当前记录中"
}
