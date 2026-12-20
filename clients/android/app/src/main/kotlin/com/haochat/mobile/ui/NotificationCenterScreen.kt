package com.haochat.mobile.ui

import com.haochat.mobile.notification.historyTarget

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.rememberLazyListState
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

@Composable
internal fun NotificationDialog(state: MainUiState, viewModel: MainViewModel) {
    val notifications = state.notifications
    BackHandler(onBack = viewModel::closeNotifications)
    var unreadOnly by remember(state.session) { mutableStateOf(false) }
    var category by remember(state.session) { mutableStateOf("ALL") }
    var query by remember(state.session) { mutableStateOf("") }
    val visible = remember(notifications, unreadOnly, category, query) {
        filterNotifications(notifications, unreadOnly, category, query)
    }
    val sections = remember(visible) { notificationSections(visible) }
    val summary = remember(notifications) { notificationInboxSummary(notifications) }
    val list = rememberLazyListState()
    LaunchedEffect(category, unreadOnly, query) { list.scrollToItem(0) }
    val ready = !state.inboxLoading && !state.inboxWriting && !state.inboxFailed
    var confirm by remember(state.inboxRevision, state.session) { mutableStateOf(false) }
    if (confirm && ready) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("将所有通知标为已读？") },
            text = { Text("当前筛选中有 ${visible.count { it.readAt == null }} 条未读。此操作也会标记筛选外、100 条之前以及服务端处理前新到达的通知。不会代办审批或确认公告。") },
            confirmButton = {
                TextButton({
                    confirm = false
                    viewModel.markAllNotificationsRead(state.inboxRevision)
                }) { Text("全部标为已读") }
            },
            dismissButton = { TextButton({ confirm = false }) { Text("取消") } },
        )
    }
    Surface(Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                HaoChatDetailTopBar("通知中心", viewModel::closeNotifications) {
                    TextButton({ confirm = true }, enabled = ready && summary.unread > 0) { Text("全部已读") }
                    IconButton(viewModel::loadNotifications, enabled = !state.inboxLoading && !state.inboxWriting) {
                        Icon(Icons.Default.Refresh, "刷新通知")
                    }
                }
            },
        ) { padding ->
            Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(padding)) {
                if (state.inboxLoading || state.inboxWriting) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (state.inboxFailed || state.inboxLoading && notifications.isEmpty()) {
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center,
                        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                        Text(if (state.inboxFailed) "通知暂时无法加载" else "正在获取通知…")
                        if (state.inboxFailed) TextButton(viewModel::loadNotifications) { Text("重新加载") }
                    }
                    return@Column
                }
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Column {
                        HaoChatSegmentedControl(
                            options = listOf(
                                HaoChatSegmentOption("ALL", "全部", notifications.size),
                                HaoChatSegmentOption("UNREAD", "未读", notifications.count { it.readAt == null }),
                            ),
                            selectedKey = if (unreadOnly) "UNREAD" else "ALL",
                            onSelect = { unreadOnly = it == "UNREAD" },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                        HaoChatSearchBar(
                            value = query,
                            onValueChange = { query = it.take(80) },
                            placeholder = "搜索通知标题、发送人或可见摘要",
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
                LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item(key = "summary") {
                        Text("最近最多 100 条 · " + notificationInboxSummaryLabel(summary),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp))
                    }
                    if (visible.isEmpty()) {
                        item(key = "empty") {
                            val empty = notificationEmptyState(unreadOnly, category)
                            EmptyState(if (query.isBlank()) empty.first else "未找到通知",
                                if (query.isBlank()) empty.second else "请调整关键词或分类条件",
                                Modifier.fillMaxWidth().padding(vertical = 24.dp))
                        }
                    }
                    sections.forEach { section ->
                        item(key = "section-${section.title}") {
                            Text("${section.title} · ${section.items.size}", fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp))
                        }
                        items(section.items, key = { it.id }) { item ->
                            NotificationCard(item, ready) { viewModel.openNotification(item) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationCard(item: AppNotification, enabled: Boolean, onMarkRead: () -> Unit) {
    HaoChatCard(onClick = if (enabled) onMarkRead else null) {
        ListItem(
            colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
            headlineContent = {
                Text(notificationTitle(item.type),
                    fontWeight = if (item.readAt == null) FontWeight.Bold else FontWeight.Medium)
            },
            supportingContent = {
                Column {
                    item.actorDisplayName?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary) }
                    Text(item.bodyPreview ?: "详情已按企业通知策略隐藏", maxLines = 3,
                        overflow = TextOverflow.Ellipsis)
                    Text(EventTime.SHORT.display(item.createdAt), fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(top = 5.dp))
                }
            },
            leadingContent = {
                BadgedBox(badge = { if (item.readAt == null) Badge() }) {
                    Icon(notificationIcon(item.type), null,
                        tint = if (item.readAt == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
                }
            },
            trailingContent = {
                HaoChatStatusBadge(
                    if (item.historyTarget(emptyList()) != null) "定位群消息" else notificationActionLabel(item.resourceType),
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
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
