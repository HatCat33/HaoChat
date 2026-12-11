package com.haochat.mobile.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.haochat.mobile.MainUiState
import com.haochat.mobile.MainViewModel
import com.haochat.mobile.NotificationDestination
import com.haochat.mobile.model.AppNotification
import com.haochat.mobile.notificationDestination
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
internal fun NotificationDialog(state: MainUiState, viewModel: MainViewModel) {
    val notifications = state.notifications
    BackHandler(onBack = viewModel::closeNotifications)
    var unreadOnly by rememberSaveable { mutableStateOf(false) }
    var category by rememberSaveable { mutableStateOf("ALL") }
    var query by rememberSaveable { mutableStateOf("") }
    val visible = remember(notifications, unreadOnly, category, query) {
        filterNotifications(notifications, unreadOnly, category, query)
    }
    val sections = remember(visible) { notificationSections(visible) }
    val summary = remember(notifications) { notificationInboxSummary(notifications) }
    Surface(Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                HaoChatDetailTopBar("通知中心", viewModel::closeNotifications) {
                        TextButton(viewModel::markAllNotificationsRead,
                            enabled = notifications.any { it.readAt == null }) { Text("全部已读") }
                        IconButton(viewModel::loadNotifications) { Icon(Icons.Default.Refresh, "刷新通知") }
                }
            },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                HaoChatHeroCard(
                    eyebrow = "企业通知",
                    title = if (summary.unread == 0) "通知已全部处理" else "${summary.unread} 条通知待查看",
                    supportingText = notificationInboxSummaryLabel(summary),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    icon = Icons.Default.NotificationsActive,
                )
                SingleChoiceSegmentedButtonRow(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    listOf(false to "全部 ${notifications.size}",
                        true to "未读 ${notifications.count { it.readAt == null }}").forEachIndexed { index, option ->
                        SegmentedButton(
                            selected = unreadOnly == option.first,
                            onClick = { unreadOnly = option.first },
                            shape = SegmentedButtonDefaults.itemShape(index, 2),
                        ) { Text(option.second) }
                    }
                }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    notificationFilters().forEach { option ->
                        val count = notifications.count { option.first == "ALL" ||
                            notificationCategoryCode(it) == option.first }
                        FilterChip(
                            selected = category == option.first,
                            onClick = { category = option.first },
                            label = { Text("${option.second} $count") },
                        )
                    }
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it.take(80) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    placeholder = { Text("搜索通知标题、发送人或可见摘要") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Default.Close, "清除搜索") }
                    },
                    singleLine = true,
                )
                val empty = notificationEmptyState(unreadOnly, category)
                if (visible.isEmpty()) {
                    EmptyState(if (query.isBlank()) empty.first else "未找到通知",
                        if (query.isBlank()) empty.second else "请调整关键词或分类条件", Modifier.weight(1f))
                } else {
                    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        sections.forEach { section ->
                            item(key = "section-${section.title}") {
                                Text("${section.title} · ${section.items.size}", fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp))
                            }
                            items(section.items, key = { it.id }) { item ->
                                NotificationCard(item) { viewModel.openNotification(item) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationCard(item: AppNotification, onMarkRead: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onMarkRead)) {
        ListItem(
            headlineContent = {
                Text(notificationTitle(item.type),
                    fontWeight = if (item.readAt == null) FontWeight.Bold else FontWeight.Normal)
            },
            supportingContent = {
                Column {
                    item.actorDisplayName?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary) }
                    Text(item.bodyPreview ?: "详情已按企业通知策略隐藏", maxLines = 3,
                        overflow = TextOverflow.Ellipsis)
                    Text(formatNotificationTime(item.createdAt), fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(top = 5.dp))
                }
            },
            leadingContent = {
                BadgedBox(badge = { if (item.readAt == null) Badge() }) {
                    Icon(notificationIcon(item.type), null,
                        tint = if (item.readAt == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
                }
            },
            trailingContent = { Text(notificationActionLabel(item.resourceType), fontSize = 11.sp) },
        )
    }
}

internal fun notificationActionLabel(resourceType: String): String = when (notificationDestination(resourceType)) {
    NotificationDestination.APPROVAL -> "查看审批"
    NotificationDestination.GROUP -> "进入群聊"
    NotificationDestination.ANNOUNCEMENT -> "查看公告"
    NotificationDestination.FILE -> "查看文件"
    NotificationDestination.MESSAGE -> "查找消息"
    NotificationDestination.NONE -> "标记已读"
}

private fun notificationTitle(type: String): String = when {
    type.contains("MENTION", ignoreCase = true) -> "有人提到了你"
    type.contains("APPROVAL", ignoreCase = true) -> "审批状态有更新"
    type.contains("FILE", ignoreCase = true) -> "文件协作有更新"
    else -> "你有一条新工作通知"
}

internal fun notificationEmptyState(unreadOnly: Boolean, category: String = "ALL"): Pair<String, String> = when {
    unreadOnly && category == "ALL" -> "没有未读通知" to "新的工作提醒会显示在这里"
    category != "ALL" -> "此分类暂无通知" to "可切换其他分类查看工作提醒"
    else -> "暂无通知" to "审批、文件和协作提醒会显示在这里"
}

internal fun notificationFilters(): List<Pair<String, String>> = listOf(
    "ALL" to "全部", "MESSAGE" to "消息", "APPROVAL" to "审批", "GROUP" to "群协作",
    "FILE" to "文件", "SYSTEM" to "系统",
)

internal fun notificationCategoryCode(notification: AppNotification): String = when {
    notification.resourceType == "APPROVAL" || notification.type.contains("APPROVAL", true) -> "APPROVAL"
    notification.resourceType == "FILE" || notification.type.contains("FILE", true) -> "FILE"
    notification.resourceType in setOf("GROUP", "ANNOUNCEMENT") ||
        notification.type.contains("GROUP", true) || notification.type.contains("ANNOUNCEMENT", true) -> "GROUP"
    notification.resourceType == "MESSAGE" || notification.type.contains("MENTION", true) ||
        notification.type.contains("MESSAGE", true) -> "MESSAGE"
    else -> "SYSTEM"
}

internal fun filterNotifications(
    notifications: List<AppNotification>,
    unreadOnly: Boolean,
    category: String,
    query: String = "",
): List<AppNotification> = notifications.filter { notification ->
    val keyword = query.trim()
    (!unreadOnly || notification.readAt == null) &&
        (category == "ALL" || notificationCategoryCode(notification) == category) &&
        (keyword.isEmpty() || listOfNotNull(
            notificationTitle(notification.type), notification.actorDisplayName,
            notification.bodyPreview, notificationCategory(notification.type),
        ).any { it.contains(keyword, ignoreCase = true) })
}.sortedByDescending { it.createdAt }

internal fun notificationSections(notifications: List<AppNotification>): List<NotificationSection> = listOfNotNull(
    notifications.filter { it.readAt == null }.takeIf { it.isNotEmpty() }
        ?.let { NotificationSection("未读", it) },
    notifications.filter { it.readAt != null }.takeIf { it.isNotEmpty() }
        ?.let { NotificationSection("已读", it) },
)

internal fun notificationInboxSummary(notifications: List<AppNotification>): NotificationInboxSummary =
    NotificationInboxSummary(
        unread = notifications.count { it.readAt == null },
        approval = notifications.count { notificationCategoryCode(it) == "APPROVAL" },
        collaboration = notifications.count { notificationCategoryCode(it) in setOf("MESSAGE", "GROUP") },
        files = notifications.count { notificationCategoryCode(it) == "FILE" },
    )

internal fun notificationInboxSummaryLabel(summary: NotificationInboxSummary): String =
    "审批 ${summary.approval} · 协作 ${summary.collaboration} · 文件 ${summary.files}"

internal fun notificationCategory(type: String): String = when {
    type.contains("APPROVAL", ignoreCase = true) -> "审批"
    type.contains("FILE", ignoreCase = true) -> "文件"
    type.contains("MENTION", ignoreCase = true) || type.contains("MESSAGE", ignoreCase = true) -> "消息"
    else -> "其他"
}

private fun notificationIcon(type: String): ImageVector = when (notificationCategory(type)) {
    "审批" -> Icons.Default.Approval
    "文件" -> Icons.Default.Description
    "消息" -> Icons.Default.AlternateEmail
    else -> Icons.Default.Notifications
}

private fun formatNotificationTime(raw: String): String = runCatching {
    DateTimeFormatter.ofPattern("M月d日 HH:mm").format(Instant.parse(raw).atZone(ZoneId.systemDefault()))
}.getOrDefault(raw)
