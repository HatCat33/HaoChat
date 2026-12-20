package com.haochat.mobile.ui

import com.haochat.mobile.ConversationFilter
import com.haochat.mobile.model.Conversation
import com.haochat.mobile.model.GroupConversation
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Test
import kotlin.test.assertEquals

class ConversationPresentationTest {
    @Test fun foldedPinsDoNotHideSearchOrFilterResults() {
        val first = ConversationListItem("a", "A", "", null, 4, 4, true, false, true)
        val second = first.copy(id = "b", unreadCount = 0)
        assertEquals("置顶会话 · 2 · 1 个未读", pinnedSummary(listOf(first, second, first.copy(id = "c", pinned = false))))
        assertEquals(true, canFoldPinned(ConversationFilter.ALL, "", 2))
        assertEquals(false, canFoldPinned(ConversationFilter.ALL, "", 1))
        assertEquals(false, canFoldPinned(ConversationFilter.ALL, "搜索", 3))
        ConversationFilter.entries.filterNot { it == ConversationFilter.ALL }.forEach {
            assertEquals(false, canFoldPinned(it, "", 3))
        }
    }

    @Test
    fun externalConversationCarriesPersistentIdentityAndBlockedTags() {
        val conversation = Conversation(
            "c", "u", "供应商人员", 1, 0, null, null, false, false, "",
            peerMemberType = "EXTERNAL", peerExternalOrganization = "供应商甲", peerBlocked = true,
        )
        val item = buildConversationList(listOf(conversation), emptyList(), ConversationFilter.ALL, "").single()
        assertEquals(listOf("外部", "已拉黑"), conversationTags(item).map { it.text })
        assertEquals("外部单聊 · 服务端权限生效".substringBefore(" · 服务端权限生效"),
            conversationActionSummary(item).substringBefore(" · "))
    }

    private val direct = Conversation(
        id = "direct", peerUserId = "peer", title = "项目小组", lastSequence = 8,
        unreadCount = 2, latestContent = "发布计划", latestCreatedAt = "2026-12-04T11:30:00Z",
        pinned = false, muted = false, draft = "",
    )
    private val pinnedGroup = GroupConversation(
        id = "group", title = "研发内部群", role = "MEMBER", memberCount = 12,
        lastSequence = 3, unreadCount = 0, latestContent = "安全评审",
        latestCreatedAt = "2026-12-03T12:00:00Z", pinned = true, muted = false, draft = "",
    )

    @Test
    fun `pinned conversations stay first and search covers title and preview`() {
        assertEquals(
            listOf("group", "direct"),
            buildConversationList(listOf(direct), listOf(pinnedGroup), ConversationFilter.ALL, "").map { it.id },
        )
        assertEquals(
            listOf("direct"),
            buildConversationList(listOf(direct), listOf(pinnedGroup), ConversationFilter.ALL, "发布").map { it.id },
        )
        assertEquals(
            listOf("group"),
            buildConversationList(listOf(direct), listOf(pinnedGroup), ConversationFilter.GROUP, "内部").map { it.id },
        )
    }

    @Test
    fun `filters unread and formats local conversation time`() {
        assertEquals(
            listOf("direct"),
            buildConversationList(listOf(direct), listOf(pinnedGroup), ConversationFilter.UNREAD, "").map { it.id },
        )
        assertEquals(
            listOf("group"),
            buildConversationList(listOf(direct), listOf(pinnedGroup), ConversationFilter.PINNED, "").map { it.id },
        )
        val now = ZonedDateTime.of(2026, 12, 4, 20, 0, 0, 0, ZoneId.of("Asia/Shanghai"))
        assertEquals("19:30", formatConversationTime("2026-12-04T11:30:00Z", now))
        assertEquals("昨天", formatConversationTime("2026-12-03T12:00:00Z", now))
        assertEquals("12月2日", formatConversationTime("2026-12-02T12:00:00Z", now))
        assertEquals("2025/12/4", formatConversationTime("2025-12-04T12:00:00Z", now))
        assertEquals("", formatConversationTime(null, now))
    }

    @Test
    fun `filter counts and empty states explain the active view`() {
        val counts = conversationFilterCounts(listOf(direct), listOf(pinnedGroup))
        assertEquals(2, counts.getValue(ConversationFilter.ALL))
        assertEquals(1, counts.getValue(ConversationFilter.PINNED))
        assertEquals(1, counts.getValue(ConversationFilter.UNREAD))
        assertEquals(1, counts.getValue(ConversationFilter.DIRECT))
        assertEquals(1, counts.getValue(ConversationFilter.GROUP))

        assertEquals("没有未读消息", conversationEmptyState(ConversationFilter.UNREAD, false).title)
        assertEquals("暂无置顶会话", conversationEmptyState(ConversationFilter.PINNED, false).title)
        assertEquals("可从通讯录选择同事发起会话",
            conversationEmptyState(ConversationFilter.DIRECT, false).description)
        assertEquals("没有匹配的会话", conversationEmptyState(ConversationFilter.GROUP, true).title)
    }

    @Test
    fun `draft preview takes priority without hiding the empty fallback`() {
        assertEquals("草稿：稍后回复", conversationPreview("上一条消息", "稍后回复"))
        assertEquals("上一条消息", conversationPreview("上一条消息", ""))
        assertEquals("12 位成员", conversationPreview(null, "", "12 位成员"))
    }

    @Test
    fun `inbox summary distinguishes unread messages from unread conversations`() {
        val negative = direct.copy(id = "negative", unreadCount = -3, pinned = true, muted = true)
        val summary = conversationInboxSummary(listOf(direct, negative), listOf(pinnedGroup))

        assertEquals(2L, summary.unreadMessages)
        assertEquals(1, summary.unreadConversations)
        assertEquals(2, summary.pinnedConversations)
        assertEquals(1, summary.mutedConversations)
    }

    @Test
    fun `home search scope never claims full message search`() {
        val idle = conversationSearchScope("")
        val active = conversationSearchScope("项目")

        assertEquals("筛选当前会话", idle.title)
        assertEquals(true, idle.description.contains("聊天记录与收藏"))
        assertEquals("当前会话筛选", active.title)
        assertEquals("仅筛选本机会话名、草稿和最近一条消息", active.description)
    }

    @Test
    fun `compact list tags expose existing conversation state without inventing permissions`() {
        val item = buildConversationList(
            emptyList(),
            listOf(pinnedGroup.copy(draft = "待确认", muted = true)),
            ConversationFilter.ALL,
            "",
        ).single()

        assertEquals(listOf("内部群", "草稿", "置顶", "免打扰"), conversationTags(item).map { it.text })
        assertEquals(listOf("内部群", "草稿"), conversationTags(item).filter { it.emphasized }.map { it.text })
    }

    @Test
    fun `unread badges cap counts and quiet muted conversations`() {
        assertEquals(null, conversationUnreadBadge(0, muted = false))
        assertEquals("7", conversationUnreadBadge(7, muted = false))
        assertEquals("99+", conversationUnreadBadge(120, muted = false))
        assertEquals("•", conversationUnreadBadge(120, muted = true))
    }

    @Test
    fun `compact inbox copy prioritizes unread work without inventing status`() {
        val unread = ConversationInboxSummary(12, 3, 2, 1)
        assertEquals("12 条未读 · 3 个会话", conversationInboxHeadline(unread))
        assertEquals("企业消息 · 1 个免打扰 · 服务端权限生效", conversationInboxSupportingText(unread))

        val pinnedOnly = ConversationInboxSummary(0, 0, 2, 0)
        assertEquals("消息已读完 · 2 个置顶", conversationInboxHeadline(pinnedOnly))
        assertEquals("企业消息 · 服务端权限生效", conversationInboxSupportingText(pinnedOnly))
    }

    @Test
    fun `conversation action panel only exposes supported preferences`() {
        val item = buildConversationList(listOf(direct), emptyList(), ConversationFilter.ALL, "").single()
        assertEquals(listOf("PIN", "MUTE"), conversationActionPresentations(item).map { it.id })
        assertEquals(listOf("置顶会话", "消息免打扰"), conversationActionPresentations(item).map { it.label })

        val selected = item.copy(pinned = true, muted = true, unreadCount = 120)
        assertEquals(listOf("取消置顶", "开启通知"), conversationActionPresentations(selected).map { it.label })
        assertEquals("企业单聊 · 120 条未读 · 已置顶 · 已免打扰", conversationActionSummary(selected))
    }
}
