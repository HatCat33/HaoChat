package com.haochat.mobile.notification

import com.haochat.mobile.model.AppNotification
import com.haochat.mobile.model.GroupConversation
import org.junit.Assert.*
import org.junit.Test

class NotificationRoutingTest {
    private val group = "11223344-0000-0000-0000-000000000001"
    private val message = "11223344-0000-0000-0000-000000000002"
    private val item = AppNotification("notice", "GROUP_MENTION", "成员", "MESSAGE", message, "预览", null, "now", group)

    @Test fun deepLinkUsesOnlyTheCanonicalServerGroupAndMessage() {
        val valid = requireNotNull(item.historyTarget(emptyList()))
        assertEquals(group, valid.chatId)
        assertEquals(message, valid.anchor)
        assertEquals("群消息", valid.title)
        assertTrue(valid.group && valid.items.isEmpty())
        val known = GroupConversation(group, "项目组", "MEMBER", 3, 8, 2, null, null, false, false, "")
        assertEquals(known.title, item.copy(type = "GROUP_MENTION_ALL").historyTarget(listOf(known))?.title)
        listOf(item.copy(groupId = null), item.copy(resourceId = "1-2-3-4-5"), item.copy(groupId = "../invalid"),
            item.copy(resourceType = "FILE"), item.copy(type = "UNKNOWN")).forEach {
            assertNull(it.historyTarget(listOf(known)))
        }
    }

    @Test fun revocationDropsThePreviewImmediatelyAndClearsUnverifiedTargets() {
        val other = item.copy(groupId = "another")
        val approval = item.copy(resourceType = "APPROVAL")
        val hidden = listOf(item, other, approval, item.copy(groupId = null)).invalidateMentions(group, false)
        assertNull(hidden.first().bodyPreview)
        assertEquals(group, hidden.first().groupId)
        assertSame(other, hidden[1])
        assertNull(hidden.last().bodyPreview)
        val afterReconnect = hidden.invalidateMentions(null, true)
        assertNull(afterReconnect.first().groupId)
        assertNull(afterReconnect[1].bodyPreview)
        assertSame(approval, afterReconnect[2])
    }
}
