package com.haochat.mobile.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.haochat.mobile.model.ChatMessage

@Preview(name = "群聊 · 连续消息", group = "消息时间线", widthDp = 393, showBackground = true)
@Preview(name = "群聊 · 大字", group = "消息时间线", widthDp = 320, fontScale = 1.5f, showBackground = true)
@Composable
private fun LiveMessageRows() = PreviewTheme {
    val first = ChatMessage("1", "group", "member", 1, "方案已经更新。", "TEXT",
        "2026-12-19T03:00:00Z", null, senderDisplayName = "设计同事")
    val rows = listOf(first, first.copy(id = "2", sequence = 2, content = "请大家今天核对新版本，有问题直接回复。"),
        first.copy(id = "3", sequence = 3, senderUserId = "me", content = "收到，我下午核对。"),
        first.copy(id = "4", sequence = 4, recalledAt = "2026-12-19T03:01:00Z"),
        first.copy(id = "5", sequence = 5, content = "下一次评审时间已确定。", important = true))
    val timeline = buildMessageTimelinePresentation(rows)
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            rows.forEach { message ->
                ChatMessageListItem(message, timeline.getValue(message.id), message.senderUserId == "me",
                    null, "me", null, false, false, false, false, {}) { Text(message.content) }
            }
        }
    }
}
