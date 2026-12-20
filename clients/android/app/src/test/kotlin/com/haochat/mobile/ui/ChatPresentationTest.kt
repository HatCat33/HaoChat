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

    @Test
    fun `chat top bar exposes only existing search and group detail actions`() {
        assertEquals(listOf("SEARCH"), chatTopBarActions(group = false))
        assertEquals(listOf("SEARCH", "GROUP_INFO"), chatTopBarActions(group = true))
    }

    @Test
    fun `plain messages from the same sender group only inside a five minute same day window`() {
        val first = message("first", 1, "2026-12-05T01:00:00Z")
        val withinWindow = message("second", 2, "2026-12-05T01:05:00Z")
        val outsideWindow = message("third", 3, "2026-12-05T01:11:00Z")

        assertEquals(true, messagesCanShareVisualGroup(first, withinWindow, ZoneId.of("Asia/Shanghai")))
        assertEquals(false, messagesCanShareVisualGroup(first, withinWindow.copy(createdAt = "2026-12-05T01:05:01Z")))
        assertEquals("09:05", messageClock(withinWindow.createdAt, ZoneId.of("Asia/Shanghai")))
        assertEquals("", messageClock("unavailable"))
        assertEquals(false, messagesCanShareVisualGroup(withinWindow, outsideWindow, ZoneId.of("Asia/Shanghai")))
        assertEquals(false, messagesCanShareVisualGroup(first, withinWindow.copy(senderUserId = "other")))
        assertEquals(false, messagesCanShareVisualGroup(first, withinWindow.copy(sequence = 4)))
    }

    @Test
    fun `special messages and day boundaries always break visual groups`() {
        val first = message("first", 1, "2026-12-05T15:59:00Z")
        val nextDay = message("next-day", 2, "2026-12-05T16:01:00Z")
        val base = message("base", 2, "2026-12-05T15:59:30Z")

        assertEquals(false, messagesCanShareVisualGroup(first, nextDay, ZoneId.of("Asia/Shanghai")))
        assertEquals(false, messagesCanShareVisualGroup(first, base.copy(important = true)))
        assertEquals(false, messagesCanShareVisualGroup(first, base.copy(messageType = "FILE")))
        assertEquals(false, messagesCanShareVisualGroup(first, base.copy(replyToMessageId = "quoted")))
        assertEquals(false, messagesCanShareVisualGroup(first, base.copy(recalledAt = "2026-12-05T16:00:00Z")))
    }

    @Test
    fun `timeline presentation keeps date markers while marking safe continuations`() {
        val timeline = buildMessageTimelinePresentation(
            listOf(
                message("first", 1, "2026-12-05T01:00:00Z"),
                message("second", 2, "2026-12-05T01:03:00Z"),
                message("important", 3, "2026-12-05T01:04:00Z").copy(important = true),
            ),
            zone = ZoneId.of("Asia/Shanghai"),
            today = LocalDate.of(2026, 12, 5),
        )

        assertEquals("今天", timeline.getValue("first").dateLabel)
        assertEquals(false, timeline.getValue("first").continuation)
        assertEquals(true, timeline.getValue("second").continuation)
        assertEquals(false, timeline.getValue("important").continuation)
    }

    private fun message(id: String, sequence: Long, createdAt: String) = ChatMessage(
        id, "conversation", "sender", sequence, "消息", "TEXT", createdAt, null,
    )
}
