package com.haochat.mobile.ui

import com.haochat.mobile.model.MessageDiscoveryItem
import com.haochat.mobile.model.Conversation
import com.haochat.mobile.model.GroupConversation
import com.haochat.mobile.DiscoveryTarget
import com.haochat.mobile.resolveDiscoveryTarget
import org.junit.Test
import kotlin.test.assertEquals

class MessageDiscoveryPresentationTest {
    private fun item(content: String = "进度", type: String = "TEXT", recalled: Boolean = false,
        id: String = "m1", group: Boolean = false) =
        MessageDiscoveryItem(id, "c1", group, "u1", content, type, null, recalled, "2026-12-05T08:00:00Z")

    @Test
    fun `search empty state distinguishes guidance and no result`() {
        assertEquals("搜索聊天记录" to "输入至少 2 个字符，同时检索单聊和群聊",
            messageSearchEmptyState("项", emptyList()))
        assertEquals("未找到消息" to "请尝试其他关键词", messageSearchEmptyState("项目", emptyList()))
    }

    @Test
    fun `message text preserves recall and file semantics`() {
        assertEquals("进度", messageDiscoveryText(item()))
        assertEquals("消息已撤回", messageDiscoveryText(item(recalled = true)))
        assertEquals("语音消息", messageDiscoveryText(item(content = "", type = "VOICE")))
        assertEquals("文件消息", messageDiscoveryText(item(content = "", type = "FILE")))
        assertEquals("无文本内容", messageDiscoveryText(item(content = "")))
    }

    @Test
    fun `discovery filters separate direct group and files while preserving order`() {
        val items = listOf(
            item(id = "direct"),
            item(id = "group", group = true),
            item(id = "direct-file", type = "FILE"),
            item(id = "group-file", type = "FILE", group = true),
        )

        assertEquals(listOf("direct"), filterDiscoveryItems(items, "DIRECT").map { it.messageId })
        assertEquals(listOf("group"), filterDiscoveryItems(items, "GROUP").map { it.messageId })
        assertEquals(listOf("direct-file", "group-file"), filterDiscoveryItems(items, "FILE").map { it.messageId })
        assertEquals(items, filterDiscoveryItems(items, "ALL"))
    }

    @Test
    fun `conversation scope matches both structured id and conversation type`() {
        val direct = item(id = "direct").copy(conversationId = "same", group = false)
        val group = item(id = "group", group = true).copy(conversationId = "same", group = true)
        val other = item(id = "other").copy(conversationId = "other")
        val items = listOf(direct, group, other)

        assertEquals(listOf("direct"), scopeDiscoveryItems(items, "same", false).map { it.messageId })
        assertEquals(listOf("group"), scopeDiscoveryItems(items, "same", true).map { it.messageId })
        assertEquals(items, scopeDiscoveryItems(items, null, null))
        assertEquals(items, scopeDiscoveryItems(items, "same", null))
    }

    @Test
    fun `conversation target selection composes type and title without accepting free form ids`() {
        val direct = Conversation("d1", "u1", "张三", 0, 0, null, null, false, false, "")
        val group = GroupConversation("g1", "项目群", "MEMBER", 5, 0, 0, null, null,
            false, false, "")

        assertEquals(listOf("d1"), conversationTargets(listOf(direct), listOf(group), "张", "DIRECT").map { it.id })
        assertEquals(listOf("g1"), conversationTargets(listOf(direct), listOf(group), "项目", "GROUP").map { it.id })
        assertEquals(emptyList(), conversationTargets(listOf(direct), listOf(group), "不存在", "ALL"))
    }

    @Test
    fun `discovery navigation resolves only an existing typed visible conversation`() {
        val direct = Conversation("d1", "u1", "张三", 0, 0, null, null, false, false, "")
        val group = GroupConversation("g1", "项目群", "MEMBER", 5, 0, 0, null, null,
            false, false, "")
        val directItem = item(id = "m1").copy(conversationId = "d1")
        val groupItem = item(id = "m2", group = true).copy(conversationId = "g1")

        assertEquals(direct, (resolveDiscoveryTarget(directItem, listOf(direct), listOf(group)) as DiscoveryTarget.Direct).conversation)
        assertEquals(group, (resolveDiscoveryTarget(groupItem, listOf(direct), listOf(group)) as DiscoveryTarget.Group).group)
        assertEquals(null, resolveDiscoveryTarget(directItem.copy(conversationId = "hidden"), listOf(direct), listOf(group)))
    }

    @Test
    fun `discovery summary and sections distinguish conversation context from files`() {
        val items = listOf(
            item(id = "direct").copy(timestamp = "2026-12-05T08:00:00Z"),
            item(id = "group", group = true).copy(timestamp = "2026-12-05T09:00:00Z"),
            item(id = "old-file", type = "FILE").copy(timestamp = "2026-12-05T07:00:00Z"),
            item(id = "new-file", type = "FILE", group = true).copy(timestamp = "2026-12-05T10:00:00Z"),
        )
        val summary = discoverySummary(items)
        val sections = discoverySections(items)

        assertEquals(1, summary.direct)
        assertEquals(1, summary.groups)
        assertEquals(2, summary.files)
        assertEquals(listOf("DIRECT", "GROUP", "FILE"), sections.map { it.code })
        assertEquals(listOf("new-file", "old-file"), sections.last().items.map { it.messageId })
    }

    @Test
    fun `discovery scope copy distinguishes enterprise search from current chat`() {
        assertEquals(
            DiscoveryScopePresentation("企业消息查找", "检索当前账号有权查看的单聊、群聊、语音与文件消息", false),
            discoveryScopePresentation(null, null, null),
        )
        assertEquals(
            DiscoveryScopePresentation("项目群", "仅查当前群聊的可见记录", true),
            discoveryScopePresentation("g1", true, "项目群"),
        )
        assertEquals("当前会话", discoveryScopePresentation("d1", false, "").title)
    }

    @Test
    fun `discovery result accessibility avoids internal ids`() {
        val label = discoveryItemAccessibilityLabel(item(content = "项目进度", id = "internal-message"))
        assertEquals("单聊消息，项目进度，点击回到原会话", label)
        assertEquals(false, label.contains("internal-message"))
        assertEquals("文件消息，文件消息，点击回到原会话", discoveryItemAccessibilityLabel(item(content = "", type = "FILE")))
        assertEquals("语音消息，语音消息，点击回到原会话", discoveryItemAccessibilityLabel(item(content = "", type = "VOICE")))
    }
}
