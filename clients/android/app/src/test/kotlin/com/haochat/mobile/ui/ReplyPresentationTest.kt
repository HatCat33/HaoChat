package com.haochat.mobile.ui

import com.haochat.mobile.model.ChatMessage
import org.junit.Test
import kotlin.test.assertEquals

class ReplyPresentationTest {
    @Test
    fun `reply preview is bounded and normalizes message content`() {
        val message = message(content = "第一行\n  第二行 " + "长".repeat(100))
        assertEquals(80, replyPreview(message).length)
        assertEquals("第一行 第二行", replyPreview(message(content = "第一行\n  第二行")))
    }

    @Test
    fun `reply preview explains missing recalled and file sources`() {
        assertEquals("原消息暂不在当前记录中", replyPreview(null))
        assertEquals("原消息已撤回", replyPreview(message(recalled = true)))
        assertEquals("文件消息", replyPreview(message(type = "FILE", content = "")))
    }

    private fun message(content: String = "内容", type: String = "TEXT", recalled: Boolean = false) = ChatMessage(
        "message", "conversation", "sender", 7, content, type, "2026-12-05T10:00:00Z",
        if (recalled) "2026-12-05T10:01:00Z" else null,
    )
}
