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
internal fun ConversationScreen(state: MainUiState, viewModel: MainViewModel, modifier: Modifier) {
    var query by rememberSaveable { mutableStateOf("") }
    var actionItem by remember { mutableStateOf<ConversationListItem?>(null) }
    val conversationListState = rememberLazyListState()
    val items = remember(state.conversations, state.groups, state.filter, query) {
        buildConversationList(state.conversations, state.groups, state.filter, query)
    }
    val filterCounts = remember(state.conversations, state.groups) {
        conversationFilterCounts(state.conversations, state.groups)
    }
    val inbox = remember(state.conversations, state.groups) {
        conversationInboxSummary(state.conversations, state.groups)
    }
    val searchScope = remember(query) { conversationSearchScope(query) }
    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    conversationInboxHeadline(inbox),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    conversationInboxSupportingText(inbox),
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Icon(
                    Icons.Default.MarkChatUnread,
                    "企业消息状态",
                    modifier = Modifier.padding(9.dp).size(19.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it.take(80) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp),
            placeholder = { Text("搜索会话或最近消息") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = {
                Row {
                    IconButton(viewModel::openMessageDiscovery) {
                        Icon(Icons.AutoMirrored.Filled.ManageSearch, "查找聊天记录与收藏")
                    }
                    if (query.isNotEmpty()) {
                        IconButton({ query = "" }) { Icon(Icons.Default.Close, "清除当前会话筛选") }
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
        )
        if (query.isNotBlank()) {
            Text(searchScope.description, Modifier.padding(horizontal = 20.dp, vertical = 2.dp), fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        MessageBusinessShortcuts(
            pendingApprovals = actionableApprovalCount(state.approvalTasks),
            pendingAnnouncements = state.announcements.count { !it.confirmedByMe },
            onApprovals = viewModel::openApprovals,
            onAttendance = viewModel::openAttendance,
            onFiles = viewModel::openFileLibrary,
            onAnnouncements = viewModel::openAnnouncements,
        )
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            ConversationFilter.entries.forEach { filter ->
                val count = filterCounts.getValue(filter)
                FilterChip(
                    selected = state.filter == filter,
                    onClick = { viewModel.selectFilter(filter) },
                    label = { Text("${filterLabel(filter)} $count") },
                )
            }
        }
        if (items.isEmpty()) {
            val empty = conversationEmptyState(state.filter, query.isNotBlank())
            EmptyState(empty.title, empty.description)
        } else LazyColumn(
            state = conversationListState,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            val pinnedItems = items.filter(ConversationListItem::pinned)
            val regularItems = items.filterNot(ConversationListItem::pinned)
            if (pinnedItems.isNotEmpty()) {
                item(key = "pinned-heading") { ConversationSectionLabel("置顶会话", pinnedItems.size) }
                conversationRows(pinnedItems, state, viewModel) { actionItem = it }
            }
            if (regularItems.isNotEmpty()) {
                if (pinnedItems.isNotEmpty()) {
                    item(key = "regular-heading") { ConversationSectionLabel("其他会话", regularItems.size) }
                }
                conversationRows(regularItems, state, viewModel) { actionItem = it }
            }
        }
    }
    actionItem?.let { item ->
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
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        shortcuts.forEachIndexed { index, shortcut ->
            Surface(
                modifier = Modifier.width(92.dp).heightIn(min = 58.dp).clickable(onClick = actions[index]),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.62f),
            ) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(icons[index], null, Modifier.size(19.dp), tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.padding(start = 7.dp)) {
                        Text(shortcut.title, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                        Text(shortcut.badge ?: shortcut.hint, fontSize = 9.sp, maxLines = 1,
                            color = if (shortcut.badge != null) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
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
        color = MaterialTheme.colorScheme.primary,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
private fun ConversationRow(
    item: ConversationListItem,
    onClick: () -> Unit,
    onOpenActions: () -> Unit,
) {
    val tags = remember(item) { conversationTags(item) }
    val visibleTagLimit = conversationVisibleTagLimit(currentContainerWidthDp())
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = if (item.pinned) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
        else MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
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
                    fontWeight = if (item.unreadCount > 0) FontWeight.SemiBold else FontWeight.Normal,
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
                            fontSize = 9.sp,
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
                Text(item.preview, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp,
                    color = if (item.preview.startsWith("草稿：")) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant)
                if (item.pinned) Icon(Icons.Default.PushPin, "已置顶", Modifier.padding(start = 5.dp).size(13.dp),
                    tint = MaterialTheme.colorScheme.primary)
                if (item.muted) Icon(Icons.Default.NotificationsOff, "已免打扰",
                    Modifier.padding(start = 5.dp).size(13.dp), tint = MaterialTheme.colorScheme.outline)
            }
        },
        leadingContent = { Avatar(item.title, if (item.group) Icons.Default.Groups else null, size = 42) },
        trailingContent = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(formatConversationTime(item.latestCreatedAt), fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                conversationUnreadBadge(item.unreadCount, item.muted)?.let { label ->
                    Badge { Text(label) }
                }
                IconButton(onOpenActions) {
                    Icon(Icons.Default.MoreHoriz, "会话操作", Modifier.size(19.dp))
                }
            }
        },
    )
    }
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
