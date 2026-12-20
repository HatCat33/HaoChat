package com.haochat.mobile.ui

import com.haochat.mobile.model.ChatMessage
import com.haochat.mobile.model.GroupMember
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AccessibilityPresentationTest {
    @Test
    fun `conversation state preserves real unread count when muted`() {
        val label = conversationAccessibilityState(
            ConversationListItem(
                id = "c1",
                title = "项目群",
                preview = "草稿：稍后回复",
                latestCreatedAt = null,
                lastSequence = 9,
                unreadCount = 126,
                pinned = true,
                muted = true,
                group = true,
            ),
        )

        assertTrue(label.contains("内部群"))
        assertTrue(label.contains("126条未读"))
        assertTrue(label.contains("有草稿"))
        assertTrue(label.contains("已置顶"))
        assertTrue(label.contains("消息免打扰"))
    }

    @Test
    fun `message action label excludes message body`() {
        val message = ChatMessage(
            id = "m1",
            conversationId = "c1",
            senderUserId = "u2",
            sequence = 18,
            content = "不应进入操作标签的正文",
            messageType = "TEXT",
            createdAt = "2026-12-09T00:00:00Z",
            recalledAt = null,
            senderDisplayName = "李雷",
            important = true,
            editedAt = "2026-12-09T00:01:00Z",
        )

        val label = messageActionAccessibilityLabel(message, mine = false)
        assertEquals("消息操作，李雷的消息，第18条，重要消息，已编辑", label)
        assertFalse(label.contains(message.content))
    }

    @Test
    fun `message bubble label keeps sender and type when visual identity is grouped`() {
        val message = ChatMessage(
            id = "m2", conversationId = "c1", senderUserId = "u2", sequence = 19,
            content = "正文不进入摘要", messageType = "TEXT", createdAt = "2026-12-09T00:02:00Z",
            recalledAt = null, senderDisplayName = "李雷", replyToMessageId = "m1", important = true,
        )

        val label = messageBubbleAccessibilityLabel(message, mine = false)
        assertEquals("李雷的消息，文本消息，重要消息，包含回复引用", label)
        assertFalse(label.contains(message.content))
    }

    @Test
    fun `message bubble label announces structured mentions`() {
        val message = ChatMessage(
            id = "m3", conversationId = "c1", senderUserId = "u2", sequence = 20,
            content = "正文", messageType = "TEXT", createdAt = "2026-12-09T00:02:00Z",
            recalledAt = null, senderDisplayName = "李雷", mentionedUserIds = listOf("me"),
        )
        assertEquals("李雷的消息，文本消息，@我", messageBubbleAccessibilityLabel(message, false, "me"))
    }

    @Test
    fun `group member label exposes role mute and action boundary`() {
        val member = GroupMember("u2", "lilei", "李雷", "ADMIN", "invalid")
        assertEquals(
            "李雷，账号lilei，管理员，禁言状态待核对，可管理",
            groupMemberAccessibilityLabel(member, isSelf = false, manageable = true),
        )
        assertEquals(
            "李雷，账号lilei，管理员，我，只读",
            groupMemberAccessibilityLabel(member.copy(mutedUntil = null), isSelf = true, manageable = false),
        )
    }

    @Test
    fun `calendar label combines date state and server result`() {
        val label = attendanceCalendarDayAccessibilityLabel(
            AttendanceCalendarDay("2026-12-09", 9, "NORMAL", corrected = true),
            today = "2026-12-09",
            selectedDate = "2026-12-09",
        )
        assertEquals("2026年12月9日，今天，已选中，正常，已纠正", label)

        val adjacent = attendanceCalendarDayAccessibilityLabel(
            AttendanceCalendarDay("2026-11-30", 30, null, inSelectedMonth = false),
            today = null,
            selectedDate = null,
        )
        assertEquals("2026年11月30日，非本月，不可选择", adjacent)
    }

    @Test
    fun `calendar expansion uses explicit state`() {
        assertEquals("月历已展开", attendanceCalendarExpansionState(true))
        assertEquals("月历已收起", attendanceCalendarExpansionState(false))
    }
}
