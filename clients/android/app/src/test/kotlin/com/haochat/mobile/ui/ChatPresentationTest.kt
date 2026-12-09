package com.haochat.mobile.ui

import com.haochat.mobile.model.ChatMessage
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Test
import kotlin.test.assertEquals

class ChatPresentationTest {
    @Test
    fun `date markers appear once per local day in sequence order`() {
        val messages = listOf(
            message("third", 3, "2026-12-05T02:00:00Z"),
            message("first", 1, "2026-12-03T16:30:00Z"),
            message("second", 2, "2026-12-04T03:00:00Z"),
            message("fourth", 4, "2026-12-05T08:00:00Z"),
        )

        val markers = buildMessageDateMarkers(
            messages,
            zone = ZoneId.of("Asia/Shanghai"),
            today = LocalDate.of(2026, 12, 5),
        )

        assertEquals(mapOf("first" to "昨天", "third" to "今天"), markers)
    }

    @Test
    fun `markers label yesterday and cross year dates`() {
        val messages = listOf(
            message("old", 1, "2025-12-30T16:00:00Z"),
            message("yesterday", 2, "2026-12-03T16:00:00Z"),
        )

        val markers = buildMessageDateMarkers(
            messages,
            zone = ZoneId.of("Asia/Shanghai"),
            today = LocalDate.of(2026, 12, 5),
        )

        assertEquals(mapOf("old" to "2025年12月31日", "yesterday" to "昨天"), markers)
    }

    @Test
    fun `invalid message time is ignored without hiding later markers`() {
        val messages = listOf(
            message("invalid", 1, "not-a-time"),
            message("valid", 2, "2026-12-05T01:00:00Z"),
        )

        val markers = buildMessageDateMarkers(
            messages,
            zone = ZoneId.of("Asia/Shanghai"),
            today = LocalDate.of(2026, 12, 5),
        )

        assertEquals(mapOf("valid" to "今天"), markers)
    }

    @Test
    fun `chat header distinguishes context and connection without inventing read state`() {
        val group = chatHeaderSummary(true, 12, true, 8)
        assertEquals("内部群 · 12 位成员", group.context)
        assertEquals("实时在线 · 已同步 8 条", group.connection)

        val directOffline = chatHeaderSummary(false, null, false, -1)
        assertEquals("企业单聊", directOffline.context)
        assertEquals("离线补偿中 · 已缓存 0 条", directOffline.connection)

        assertEquals("内部群", chatHeaderSummary(true, null, true, 0).context)
    }

    @Test
    fun `group identity chip removes duplicate label from secondary context`() {
        assertEquals("12 位成员", chatHeaderContextWithIdentityTag(true, "内部群 · 12 位成员"))
        assertEquals(null, chatHeaderContextWithIdentityTag(true, "内部群"))
        assertEquals("企业单聊", chatHeaderContextWithIdentityTag(false, "企业单聊"))
    }

    private fun message(id: String, sequence: Long, createdAt: String) = ChatMessage(
        id, "conversation", "sender", sequence, "消息", "TEXT", createdAt, null,
    )
}
