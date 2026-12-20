package com.haochat.mobile.ui

import com.haochat.mobile.ConversationFilter
import com.haochat.mobile.model.Conversation
import com.haochat.mobile.model.GroupConversation
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

data class ConversationListItem(
    val id: String,
    val title: String,
    val preview: String,
    val latestCreatedAt: String?,
    val lastSequence: Long,
    val unreadCount: Long,
    val pinned: Boolean,
    val muted: Boolean,
    val group: Boolean,
    val memberCount: Int? = null,
    val memberType: String = "INTERNAL",
    val externalOrganization: String? = null,
    val blocked: Boolean = false,
)

data class ConversationEmptyState(val title: String, val description: String)
data class ConversationInboxSummary(
    val unreadMessages: Long,
    val unreadConversations: Int,
    val pinnedConversations: Int,
    val mutedConversations: Int,
)
data class ConversationSearchScope(val title: String, val description: String)
data class ConversationTag(val text: String, val emphasized: Boolean = false)
data class ConversationActionPresentation(val id: String, val label: String)

/** Never hide a matching search result or silently collapse a filtered list. */
internal fun canFoldPinned(filter: ConversationFilter, query: String, pinned: Int) =
    filter == ConversationFilter.ALL && query.isBlank() && pinned > 1

internal fun pinnedSummary(items: List<ConversationListItem>): String {
    val count = items.count { it.pinned }
    val unread = items.count { it.pinned && it.unreadCount > 0 }
    return "置顶会话 · $count" + if (unread > 0) " · $unread 个未读" else ""
}

fun conversationActionPresentations(item: ConversationListItem): List<ConversationActionPresentation> = listOf(
    ConversationActionPresentation("PIN", if (item.pinned) "取消置顶" else "置顶会话"),
    ConversationActionPresentation("MUTE", if (item.muted) "开启通知" else "消息免打扰"),
)

fun conversationActionSummary(item: ConversationListItem): String = buildList {
    add(if (item.group) "内部群" else when (item.memberType) {
        "EXTERNAL" -> "外部单聊"
        "VISITOR" -> "访客单聊"
        else -> "企业单聊"
    })
    item.unreadCount.takeIf { it > 0 }?.let { add("$it 条未读") }
    if (item.pinned) add("已置顶")
    if (item.muted) add("已免打扰")
}.joinToString(" · ")

fun conversationInboxHeadline(summary: ConversationInboxSummary): String = when {
    summary.unreadMessages > 0 -> "${summary.unreadMessages} 条未读 · ${summary.unreadConversations} 个会话"
    summary.pinnedConversations > 0 -> "消息已读完 · ${summary.pinnedConversations} 个置顶"
    else -> "消息已全部查看"
}

fun conversationInboxSupportingText(summary: ConversationInboxSummary): String = buildList {
    add("企业消息")
    if (summary.mutedConversations > 0) add("${summary.mutedConversations} 个免打扰")
    add("服务端权限生效")
}.joinToString(" · ")

internal fun filterLabel(filter: ConversationFilter): String = when (filter) {
    ConversationFilter.ALL -> "全部"
    ConversationFilter.PINNED -> "置顶"
    ConversationFilter.UNREAD -> "未读"
    ConversationFilter.DIRECT -> "单聊"
    ConversationFilter.GROUP -> "群聊"
}

fun conversationTags(item: ConversationListItem): List<ConversationTag> = buildList {
    if (item.group) add(ConversationTag("内部群", emphasized = true))
    if (!item.group && item.memberType == "EXTERNAL") add(ConversationTag("外部", emphasized = true))
    if (!item.group && item.memberType == "VISITOR") add(ConversationTag("访客", emphasized = true))
    if (item.blocked) add(ConversationTag("已拉黑", emphasized = true))
    if (item.preview.startsWith("草稿：")) add(ConversationTag("草稿", emphasized = true))
    if (item.pinned) add(ConversationTag("置顶"))
    if (item.muted) add(ConversationTag("免打扰"))
}

fun conversationSearchScope(query: String): ConversationSearchScope = if (query.isBlank()) {
    ConversationSearchScope("筛选当前会话", "输入会话名称或最近消息；聊天记录与收藏请使用企业信息查找")
} else {
    ConversationSearchScope("当前会话筛选", "仅筛选本机会话名、草稿和最近一条消息")
}

fun conversationInboxSummary(
    conversations: List<Conversation>,
    groups: List<GroupConversation>,
): ConversationInboxSummary {
    val all = conversations.map { Triple(it.unreadCount, it.pinned, it.muted) } +
        groups.map { Triple(it.unreadCount, it.pinned, it.muted) }
    return ConversationInboxSummary(
        unreadMessages = all.sumOf { it.first.coerceAtLeast(0) },
        unreadConversations = all.count { it.first > 0 },
        pinnedConversations = all.count { it.second },
        mutedConversations = all.count { it.third },
    )
}

fun conversationFilterCounts(
    conversations: List<Conversation>,
    groups: List<GroupConversation>,
): Map<ConversationFilter, Int> = mapOf(
    ConversationFilter.ALL to conversations.size + groups.size,
    ConversationFilter.PINNED to conversations.count { it.pinned } + groups.count { it.pinned },
    ConversationFilter.UNREAD to conversations.count { it.unreadCount > 0 } + groups.count { it.unreadCount > 0 },
    ConversationFilter.DIRECT to conversations.size,
    ConversationFilter.GROUP to groups.size,
)

fun conversationEmptyState(filter: ConversationFilter, hasQuery: Boolean): ConversationEmptyState {
    if (hasQuery) return ConversationEmptyState("没有匹配的会话", "请尝试其他关键词")
    return when (filter) {
        ConversationFilter.ALL -> ConversationEmptyState("暂无会话", "新的工作消息会显示在这里")
        ConversationFilter.PINNED -> ConversationEmptyState("暂无置顶会话", "可在会话操作中置顶重要协作")
        ConversationFilter.UNREAD -> ConversationEmptyState("没有未读消息", "当前消息都已处理")
        ConversationFilter.DIRECT -> ConversationEmptyState("暂无单聊", "可从通讯录选择同事发起会话")
        ConversationFilter.GROUP -> ConversationEmptyState("暂无群聊", "加入的内部群会显示在这里")
    }
}

fun buildConversationList(
    conversations: List<Conversation>,
    groups: List<GroupConversation>,
    filter: ConversationFilter,
    query: String,
): List<ConversationListItem> {
    val keyword = query.trim()
    fun matches(title: String, draft: String, latest: String?) =
        keyword.isEmpty() || title.contains(keyword, true) || draft.contains(keyword, true) ||
            latest?.contains(keyword, true) == true

    val directs = conversations.filter { matches(it.title, it.draft, it.latestContent) }.map {
        ConversationListItem(
            id = it.id,
            title = it.title,
            preview = conversationPreview(it.latestContent, it.draft),
            latestCreatedAt = it.latestCreatedAt,
            lastSequence = it.lastSequence,
            unreadCount = it.unreadCount,
            pinned = it.pinned,
            muted = it.muted,
            group = false,
            memberType = it.peerMemberType,
            externalOrganization = it.peerExternalOrganization,
            blocked = it.peerBlocked,
        )
    }
    val groupItems = groups.filter { matches(it.title, it.draft, it.latestContent) }.map {
        ConversationListItem(
            id = it.id,
            title = it.title,
            preview = conversationPreview(it.latestContent, it.draft, "${it.memberCount} 位成员"),
            latestCreatedAt = it.latestCreatedAt,
            lastSequence = it.lastSequence,
            unreadCount = it.unreadCount,
            pinned = it.pinned,
            muted = it.muted,
            group = true,
            memberCount = it.memberCount,
        )
    }
    return (directs + groupItems)
        .asSequence()
        .filter { it.belongsTo(filter) }
        .sortedWith(
            compareByDescending<ConversationListItem> { it.pinned }
                .thenByDescending { parseEventInstant(it.latestCreatedAt) ?: Instant.EPOCH }
                .thenByDescending { it.lastSequence }
                .thenBy { it.title },
        )
        .toList()
}

internal fun conversationPreview(latestContent: String?, draft: String, emptyText: String = "开始一段对话"): String =
    draft.takeIf(String::isNotBlank)?.let { "草稿：$it" } ?: latestContent ?: emptyText

fun formatConversationTime(
    raw: String?,
    now: ZonedDateTime = ZonedDateTime.now(),
): String {
    val instant = parseEventInstant(raw) ?: return ""
    val value = instant.atZone(now.zone)
    return when {
        value.toLocalDate() == now.toLocalDate() -> value.format(DateTimeFormatter.ofPattern("HH:mm"))
        value.toLocalDate() == now.toLocalDate().minusDays(1) -> "昨天"
        value.year == now.year -> value.format(DateTimeFormatter.ofPattern("M月d日"))
        else -> value.format(DateTimeFormatter.ofPattern("yyyy/M/d"))
    }
}

internal fun conversationUnreadBadge(unreadCount: Long, muted: Boolean): String? = when {
    unreadCount <= 0 -> null
    muted -> "•"
    unreadCount > 99 -> "99+"
    else -> unreadCount.toString()
}
