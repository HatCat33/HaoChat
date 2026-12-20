package com.haochat.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.ManageSearch
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Forward
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.Rule
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.ActivityResult
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.haochat.mobile.*
import com.haochat.mobile.model.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.haochat.sync.StreamLimitExceededException
import com.haochat.sync.copyLimited
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter


@Composable
internal fun ConversationScreen(
    state: MainUiState,
    viewModel: MainViewModel,
    modifier: Modifier,
    navigation: InboxNavigation,
) {
    var query by navigation::query
    var folded by navigation::folded
    var actionItem by remember(state.session) { mutableStateOf<ConversationListItem?>(null) }
    val conversationListState = navigation.list
    val matches = remember(state.conversations, state.groups, query) {
        buildConversationList(state.conversations, state.groups, ConversationFilter.ALL, query)
    }
    val items = remember(matches, state.filter) { matches.filter { it.belongsTo(state.filter) } }
    val filterCounts = remember(matches) {
        ConversationFilter.entries.associateWith { filter -> matches.count { it.belongsTo(filter) } }
    }
    val searchScope = remember(query) { conversationSearchScope(query) }
    val pinnedItems = remember(items) { items.filter(ConversationListItem::pinned) }
    val regularItems = remember(items) { items.filterNot(ConversationListItem::pinned) }
    val canFold = canFoldPinned(state.filter, query, pinnedItems.size)
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    BackHandler(query.isNotEmpty() && actionItem == null && !state.messageDiscoveryOpen) {
        query = ""
        focus.clearFocus()
    }
    LaunchedEffect(state.filter, query, navigation.reselect, items, canFold) {
        val criteria = state.filter to query
        if (navigation.displayed != criteria) {
            navigation.previous = null
            if (items.isNotEmpty()) {
                conversationListState.scrollToItem(0)
                navigation.displayed = criteria
            } else navigation.displayed = null
        }
        if (navigation.consumed != navigation.reselect) {
            focus.clearFocus()
            val jump = nextInboxJump(items, navigation.previous, canFold && folded)
            if (jump.expand) {
                folded = false
                withFrameNanos { }
            }
            if (items.isNotEmpty()) conversationListState.scrollToItem(jump.index)
            navigation.previous = jump.key
            navigation.consumed = navigation.reselect
        }
    }
    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
        ) { TextField(
            value = query,
            onValueChange = { query = it.take(80) },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("搜索会话或最近消息", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = {
                Row {
                    if (query.isBlank()) IconButton(viewModel::openMessageDiscovery) {
                        Icon(Icons.AutoMirrored.Filled.ManageSearch, "查找聊天记录与收藏")
                    }
                    if (query.isNotEmpty()) {
                        IconButton({ query = "" }) { Icon(Icons.Default.Close, "清除当前会话筛选") }
                    }
                }
            },
            singleLine = true,
            colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent, focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent),
        ) }
        if (query.isNotBlank()) Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            val term = enterpriseSearchTerm(query)
            Text("${items.size} 个结果 · ${searchScope.description}", Modifier.weight(1f),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(enabled = term != null, onClick = {
                if (term != null) {
                    focus.clearFocus()
                    viewModel.openMessageDiscovery()
                    viewModel.searchMessages(term)
                }
            }) { Text(if (term == null) "至少 2 字查企业" else "企业查找") }
        }
        if (state.offlineIndex) TextButton(viewModel::loadHome) { Text("网络未连接，部分会话可能已过期 · 重试") }
        if (query.isBlank() && (actionableApprovalCount(state.approvalTasks) > 0 ||
            state.announcements.any { !it.confirmedByMe })) {
            MessageBusinessShortcuts(
                pendingApprovals = actionableApprovalCount(state.approvalTasks),
                pendingAnnouncements = state.announcements.count { !it.confirmedByMe },
                onApprovals = viewModel::openApprovals,
                onAttendance = viewModel::openAttendance,
                onFiles = viewModel::openFileLibrary,
                onAnnouncements = viewModel::openAnnouncements,
            )
            HorizontalDivider(thickness = .5.dp, color = MaterialTheme.colorScheme.outlineVariant)
        }
        ConversationFilterBar(state.filter, filterCounts, viewModel::selectFilter)
        if (items.isEmpty()) {
            val empty = conversationEmptyState(state.filter, query.isNotBlank())
            EmptyState(
                empty.title,
                empty.description,
                actionLabel = if (query.isNotBlank()) "清除搜索" else if (state.filter != ConversationFilter.ALL) "查看全部" else "刷新",
                onAction = {
                    if (query.isNotBlank()) query = ""
                    else if (state.filter != ConversationFilter.ALL) viewModel.selectFilter(ConversationFilter.ALL)
                    else viewModel.loadHome()
                },
            )
        } else LazyColumn(
            state = conversationListState,
            contentPadding = PaddingValues(bottom = 12.dp),
        ) {
            if (pinnedItems.isNotEmpty()) {
                item(key = "pinned-heading") {
                    if (canFold) Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .clickable(role = Role.Button, onClickLabel = if (folded) "展开置顶" else "收起置顶") { folded = !folded }
                        .padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(pinnedSummary(pinnedItems), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Icon(if (folded) Icons.Default.ExpandMore else Icons.Default.ExpandLess, null)
                    } else ConversationSectionLabel("置顶会话", pinnedItems.size)
                }
                if (!canFold || !folded) conversationRows(pinnedItems, state, viewModel) { actionItem = it }
            }
            if (regularItems.isNotEmpty()) {
                if (pinnedItems.isNotEmpty()) {
                    item(key = "regular-heading") { ConversationSectionLabel("其他会话", regularItems.size) }
                }
                conversationRows(regularItems, state, viewModel) { actionItem = it }
            }
        }
    }
    actionItem?.let { selected -> items.find { it.id == selected.id && it.group == selected.group } }?.let { item ->
        ConversationActionSheet(
            item = item,
            onDismiss = { actionItem = null },
            onAction = { action ->
                actionItem = null
                when (action) {
                    "PIN" -> viewModel.updateConversationPreference(item.id, item.group, pinned = !item.pinned)
                    "MUTE" -> viewModel.updateConversationPreference(item.id, item.group, muted = !item.muted)
                }
            },
        )
    }
}
@Composable
internal fun ConversationFilterBar(
    selected: ConversationFilter,
    counts: Map<ConversationFilter, Int>,
    onSelect: (ConversationFilter) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            ConversationFilter.entries.forEach { option ->
                val active = selected == option
                val count = counts.getValue(option)
                val label = filterLabel(option)
                Surface(
                    modifier = Modifier.widthIn(min = 58.dp).heightIn(min = 36.dp)
                        .semantics { this.selected = active; contentDescription = "$label，$count 个会话" }
                        .clip(RoundedCornerShape(17.dp))
                        .clickable(role = Role.Tab) { onSelect(option) },
                    shape = RoundedCornerShape(17.dp),
                    color = if (active) MaterialTheme.colorScheme.surface else Color.Transparent,
                    shadowElevation = if (active) 1.dp else 0.dp,
                ) {
                    Box(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
                        Text(
                            if (option == ConversationFilter.UNREAD && count > 0) "$label $count" else label,
                            color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 13.sp,
                        )
                    }
                }
            }
        }
    }
}
@Composable
private fun MessageBusinessShortcuts(
    pendingApprovals: Int,
    pendingAnnouncements: Int,
    onApprovals: () -> Unit,
    onAttendance: () -> Unit,
    onFiles: () -> Unit,
    onAnnouncements: () -> Unit,
) {
    val shortcuts = messageBusinessShortcuts(pendingApprovals, pendingAnnouncements)
    val actions = listOf(onApprovals, onAttendance, onFiles, onAnnouncements)
    val icons = listOf(Icons.Default.Approval, Icons.Default.CalendarMonth, Icons.Default.Folder, Icons.Default.Campaign)
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        shortcuts.forEachIndexed { index, shortcut ->
            Surface(modifier = Modifier.width(88.dp).clickable(onClick = actions[index]), color = Color.Transparent) {
                Column(Modifier.padding(vertical = 9.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    BadgedBox(badge = { shortcut.badge?.let { Badge { Text(it) } } }) {
                        Icon(icons[index], null, Modifier.size(23.dp), tint = MaterialTheme.colorScheme.onSurface)
                    }
                    Text(shortcut.title, fontWeight = FontWeight.Medium, fontSize = 11.sp,
                        modifier = Modifier.padding(top = 5.dp))
                }
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.conversationRows(
    items: List<ConversationListItem>,
    state: MainUiState,
    viewModel: MainViewModel,
    onOpenActions: (ConversationListItem) -> Unit,
) {
    items(items, key = { "${if (it.group) "g" else "d"}-${it.id}" }) { item ->
                ConversationRow(
                    item = item,
                    onClick = {
                        if (item.group) state.groups.firstOrNull { it.id == item.id }?.let(viewModel::openGroup)
                        else state.conversations.firstOrNull { it.id == item.id }?.let(viewModel::openConversation)
                    },
                    onOpenActions = { onOpenActions(item) },
                )
    }
}

@Composable
internal fun ConversationSectionLabel(title: String, count: Int) {
    Text(
        "$title · $count",
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
internal fun ConversationRow(
    item: ConversationListItem,
    onClick: () -> Unit,
    onOpenActions: () -> Unit,
) {
    val tags = remember(item) { conversationTags(item).filter { it.emphasized && it.text != "草稿" } }
    val visibleTagLimit = conversationVisibleTagLimit(currentContainerWidthDp())
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(0.dp),
        color = if (item.pinned) MaterialTheme.colorScheme.surfaceContainerLow
        else MaterialTheme.colorScheme.surface,
    ) {
    ListItem(
        modifier = Modifier
            .semantics { contentDescription = conversationAccessibilityState(item) }
            .combinedClickable(
                role = Role.Button,
                onClickLabel = "打开${item.title}",
                onClick = onClick,
                onLongClickLabel = "打开会话操作",
                onLongClick = onOpenActions,
            ),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        headlineContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    item.title,
                    modifier = Modifier.weight(1f, fill = false),
                    fontSize = 16.sp,
                    fontWeight = if (item.unreadCount > 0) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                tags.take(visibleTagLimit).forEach { tag ->
                    Surface(
                        color = if (tag.emphasized) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(5.dp),
                        modifier = Modifier.padding(start = 5.dp),
                    ) {
                        Text(
                            tag.text,
                            fontSize = 10.sp,
                            color = if (tag.emphasized) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        },
        supportingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(item.preview, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp,
                    color = if (item.preview.startsWith("草稿：")) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant)
                if (item.pinned) Icon(Icons.Default.PushPin, "已置顶", Modifier.padding(start = 5.dp).size(13.dp),
                    tint = MaterialTheme.colorScheme.primary)
                if (item.muted) Icon(Icons.Default.NotificationsOff, "已免打扰",
                    Modifier.padding(start = 5.dp).size(13.dp), tint = MaterialTheme.colorScheme.outline)
            }
        },
        leadingContent = {
            BadgedBox(badge = {
                conversationUnreadBadge(item.unreadCount, item.muted)?.let { label ->
                    if (item.muted) Badge(containerColor = MaterialTheme.colorScheme.outline)
                    else Badge { Text(label, fontSize = 10.sp) }
                }
            }) { Avatar(item.title, if (item.group) Icons.Default.Groups else null, size = 46) }
        },
        trailingContent = {
            Text(formatConversationTime(item.latestCreatedAt), Modifier.padding(bottom = 20.dp),
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        },
    )
    }
    HorizontalDivider(Modifier.padding(start = 78.dp), thickness = .5.dp, color = MaterialTheme.colorScheme.outlineVariant)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConversationActionSheet(
    item: ConversationListItem,
    onDismiss: () -> Unit,
    onAction: (String) -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp).padding(bottom = 18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(item.title, if (item.group) Icons.Default.Groups else null, size = 44)
                Column(Modifier.padding(start = 12.dp).weight(1f)) {
                    Text(item.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        conversationActionSummary(item),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                conversationActionPresentations(item).forEach { action ->
                    val icon = if (action.id == "PIN") Icons.Default.PushPin else if (item.muted) {
                        Icons.Default.NotificationsActive
                    } else Icons.Default.NotificationsOff
                    Surface(
                        modifier = Modifier.weight(1f).heightIn(min = 76.dp).clickable(
                            role = Role.Button,
                            onClickLabel = action.label,
                        ) { onAction(action.id) },
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Column(
                            Modifier.padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
                            Text(action.label, modifier = Modifier.padding(top = 6.dp), fontSize = 12.sp)
                        }
                    }
                }
            }
            TextButton(onDismiss, modifier = Modifier.align(Alignment.End)) { Text("取消") }
        }
    }
}
