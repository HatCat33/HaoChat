package com.haochat.mobile.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.haochat.mobile.MainUiState
import com.haochat.mobile.SelectedChat
import com.haochat.mobile.model.ChatMessage
import com.haochat.mobile.model.Conversation

@Preview(name = "站内转发 · 外部与禁用", widthDp = 360, fontScale = 1.3f)
@Composable
private fun ForwardDialogPreview() {
    val partner = Conversation("a", "p", "周南", 3, 0, null, null, false, false, "", "EXTERNAL", "海城供应商")
    HaoChatTheme {
        ForwardMessageDialog(MainUiState(selectedChat = SelectedChat("d", "同事", false, ""),
            conversations = listOf(partner, partner.copy(id = "b", title = "李明", peerBlocked = true))),
            listOf(ChatMessage("m", "d", "s", 1, "示例", "TEXT", "", null)), {}, {})
    }
}
