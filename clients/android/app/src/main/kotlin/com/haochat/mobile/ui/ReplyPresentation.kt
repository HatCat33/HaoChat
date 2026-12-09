package com.haochat.mobile.ui

import com.haochat.mobile.model.ChatMessage

internal fun replyPreview(message: ChatMessage?): String = when {
    message == null -> "原消息暂不在当前记录中"
    message.recalledAt != null -> "原消息已撤回"
    message.messageType == "FILE" -> "文件消息"
    message.content.isBlank() -> "消息内容不可用"
    else -> message.content.replace(Regex("\\s+"), " ").take(80)
}
