package com.haochat.mobile.ui

import com.haochat.mobile.model.ChatMessage
import com.haochat.mobile.model.GroupMember
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val accessibilityDateFormatter = DateTimeFormatter.ofPattern("yyyy年M月d日")

internal fun conversationAccessibilityState(item: ConversationListItem): String = buildList {
    add(if (item.group) "内部群" else "单聊")
    if (item.unreadCount > 0) add("${item.unreadCount}条未读") else add("无未读")
    if (item.preview.startsWith("草稿：")) add("有草稿")
    if (item.pinned) add("已置顶")
    if (item.muted) add("消息免打扰")
    formatConversationTime(item.latestCreatedAt).takeIf(String::isNotBlank)?.let { add("最后消息$it") }
}.joinToString("，")

internal fun messageActionAccessibilityLabel(message: ChatMessage, mine: Boolean): String = buildList {
    add("消息操作")
    add(if (mine) "自己的消息" else "${message.senderDisplayName ?: "群成员"}的消息")
    add("第${message.sequence}条")
    if (message.important) add("重要消息")
    if (message.recalledAt != null) add("已撤回")
    if (message.editedAt != null) add("已编辑")
}.joinToString("，")

internal fun messageBubbleAccessibilityLabel(
    message: ChatMessage,
    mine: Boolean,
    currentUserId: String? = null,
): String = buildList {
    add(if (mine) "自己的消息" else "${message.senderDisplayName ?: "群成员"}的消息")
    if (message.recalledAt != null) add("已撤回")
    else add(when (message.messageType) {
        "FILE" -> "文件消息"
        "VOICE" -> "语音消息"
        else -> "文本消息"
    })
    if (message.important) add("重要消息")
    if (message.replyToMessageId != null) add("包含回复引用")
    messageMentionPresentation(message, currentUserId)?.let { add(it.label) }
    if (message.editedAt != null) add("已编辑")
}.joinToString("，")

internal fun groupMemberAccessibilityLabel(
    member: GroupMember,
    isSelf: Boolean,
    manageable: Boolean,
    muteStatus: String? = groupMuteStatusLabel(member.mutedUntil),
): String = buildList {
    add(member.displayName)
    add("账号${member.username}")
    add(groupRoleLabel(member.role))
    if (isSelf) add("我")
    muteStatus?.let(::add)
    add(if (manageable) "可管理" else "只读")
}.joinToString("，")

internal fun attendanceCalendarDayAccessibilityLabel(
    day: AttendanceCalendarDay,
    today: String?,
    selectedDate: String?,
): String {
    val dateLabel = day.date?.let { raw ->
        runCatching { LocalDate.parse(raw).format(accessibilityDateFormatter) }.getOrElse { raw }
    } ?: "空白日期"
    return buildList {
        add(dateLabel)
        if (!day.inSelectedMonth) add("非本月，不可选择")
        if (day.date == today) add("今天")
        if (day.date == selectedDate) add("已选中")
        day.statusCode?.let { add(attendanceStatusLabel(it)) }
        if (day.corrected) add("已纠正")
    }.joinToString("，")
}

internal fun attendanceCalendarExpansionState(expanded: Boolean): String =
    if (expanded) "月历已展开" else "月历已收起"
