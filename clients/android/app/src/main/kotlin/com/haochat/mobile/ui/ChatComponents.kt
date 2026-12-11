package com.haochat.mobile.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Forward
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.haochat.mobile.model.*

// Chat-specific reusable components are kept here so the application shell does not own message rendering details.

@Composable
internal fun GroupCollaborationQuickActions(
    group: Boolean,
    onFile: () -> Unit,
    fileReading: Boolean,
    important: Boolean,
    onImportant: () -> Unit,
    onMention: () -> Unit,
    onSearch: () -> Unit,
    onGroupInfo: () -> Unit,
) {
    val presentations = composerToolPresentations(group, fileReading, important)
    val actions = mapOf(
        "FILE" to onFile,
        "IMPORTANT" to onImportant,
        "MENTION" to onMention,
        "SEARCH" to onSearch,
        "GROUP_INFO" to onGroupInfo,
    )
    val icons = mapOf(
        "FILE" to Icons.Default.AttachFile,
        "IMPORTANT" to Icons.Default.PriorityHigh,
        "MENTION" to Icons.Default.AlternateEmail,
        "SEARCH" to Icons.Default.Search,
        "GROUP_INFO" to Icons.Default.Groups,
    )
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        presentations.forEach { item ->
            Surface(
                modifier = Modifier.width(74.dp).heightIn(min = 48.dp).clickable(
                    enabled = item.enabled,
                    role = Role.Button,
                    onClickLabel = item.label,
                    onClick = requireNotNull(actions[item.id]),
                ),
                shape = RoundedCornerShape(14.dp),
                color = if (item.selected) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .72f),
                border = if (item.selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
            ) {
                Column(Modifier.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(requireNotNull(icons[item.id]), null, Modifier.size(19.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(item.label, fontSize = 10.sp, modifier = Modifier.padding(top = 3.dp))
                }
            }
        }
    }
}

@Composable
internal fun ImportantMessageActionBar(
    actions: List<String>,
    onConfirm: () -> Unit,
    onReply: () -> Unit,
) {
    HorizontalDivider(Modifier.padding(top = 9.dp), color = MaterialTheme.colorScheme.outlineVariant)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if ("CONFIRM" in actions) {
            TextButton(onConfirm, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.DoneAll, null, Modifier.size(17.dp))
                Text("收到", Modifier.padding(start = 5.dp))
            }
            VerticalDivider(Modifier.height(24.dp), color = MaterialTheme.colorScheme.outlineVariant)
        }
        TextButton(onReply, modifier = Modifier.weight(1f)) {
            Icon(Icons.AutoMirrored.Filled.Reply, null, Modifier.size(17.dp))
            Text("回复", Modifier.padding(start = 5.dp))
        }
    }
}

@Composable
internal fun MentionPickerDialog(
    members: List<GroupMember>,
    currentUserId: String?,
    selected: Set<String>,
    mentionAll: Boolean,
    canMentionAll: Boolean,
    onToggle: (String) -> Unit,
    onToggleAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val visible = remember(members, currentUserId, query) {
        filterMentionMembers(members, currentUserId, query)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("提及群成员") },
        text = {
            Column {
                OutlinedTextField(
                    query,
                    { query = it.take(80) },
                    Modifier.fillMaxWidth(),
                    placeholder = { Text("搜索成员") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    singleLine = true,
                )
                if (canMentionAll) {
                    ListItem(
                        headlineContent = { Text("所有人") },
                        supportingContent = { Text("仅群主和管理员可用") },
                        leadingContent = { Checkbox(mentionAll, { onToggleAll() }) },
                        modifier = Modifier.clickable { onToggleAll() },
                    )
                }
                LazyColumn(Modifier.heightIn(max = 360.dp).padding(top = 8.dp)) {
                    items(visible, key = { it.userId }) { member ->
                        ListItem(
                            headlineContent = { Text(member.displayName) },
                            supportingContent = { Text("${member.username} · ${member.role}") },
                            leadingContent = { Checkbox(member.userId in selected, { onToggle(member.userId) }) },
                            modifier = Modifier.clickable { onToggle(member.userId) },
                        )
                    }
                    if (visible.isEmpty()) item { Text("没有匹配的成员", Modifier.padding(16.dp)) }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text(if (mentionAll) "完成 · 所有人" else "完成 ${selected.size}") } },
        dismissButton = {
            if (selected.isNotEmpty() || mentionAll) TextButton({
                if (mentionAll) onToggleAll() else selected.toList().forEach(onToggle)
            }) { Text("清空") }
        },
    )
}

@Composable
internal fun MessageCollaborationActions(
    message: ChatMessage,
    mine: Boolean,
    favorite: Boolean,
    confirmation: MessageConfirmation?,
    onOpenActions: () -> Unit,
) {
    val secondary = if (mine) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.78f)
        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        messageFooterStatusLabels(message, favorite).forEach { label ->
            Text(label, fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
                color = secondary, modifier = Modifier.padding(end = 8.dp))
        }
        if (!message.important) {
            confirmationProgress(confirmation)?.let { Text(it, fontSize = 10.sp, color = secondary) }
        }
        Spacer(Modifier.weight(1f))
        IconButton(
            onClick = onOpenActions,
            modifier = Modifier.semantics {
                messageFooterAccessibilityLabel(message, favorite, confirmation)?.let {
                    contentDescription = "$it，打开消息操作"
                }
            },
        ) {
            Icon(Icons.Default.MoreHoriz, messageActionAccessibilityLabel(message, mine),
                modifier = Modifier.size(19.dp), tint = secondary)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MessageActionSheet(
    message: ChatMessage,
    mine: Boolean,
    favorite: Boolean,
    currentUserId: String?,
    replyShownDirectly: Boolean,
    onDismiss: () -> Unit,
    onAction: (String) -> Unit,
) {
    val actions = messageActionPresentations(message, currentUserId, favorite, replyShownDirectly)
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp).padding(bottom = 18.dp),
        ) {
            Text("消息操作", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                messageActionPanelSummary(message, mine),
                modifier = Modifier.padding(top = 3.dp, bottom = 12.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            actions.chunked(3).forEach { rowActions ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    rowActions.forEach { action ->
                        val icon = when (action.id) {
                            "REPLY" -> Icons.AutoMirrored.Filled.Reply
                            "FORWARD" -> Icons.AutoMirrored.Filled.Forward
                            "FAVORITE" -> if (favorite) Icons.Default.BookmarkRemove else Icons.Default.BookmarkAdd
                            "EDIT" -> Icons.Default.Edit
                            else -> Icons.AutoMirrored.Filled.Undo
                        }
                        Surface(
                            modifier = Modifier.weight(1f).heightIn(min = 76.dp).clickable(
                                role = Role.Button,
                                onClickLabel = action.label,
                            ) { onAction(action.id) },
                            shape = RoundedCornerShape(18.dp),
                            color = if (action.destructive) MaterialTheme.colorScheme.errorContainer
                            else MaterialTheme.colorScheme.surfaceVariant,
                        ) {
                            Column(
                                Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    icon,
                                    null,
                                    tint = if (action.destructive) MaterialTheme.colorScheme.error
                                    else MaterialTheme.colorScheme.primary,
                                )
                                Text(action.label, modifier = Modifier.padding(top = 6.dp), fontSize = 12.sp)
                            }
                        }
                    }
                    repeat(3 - rowActions.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            TextButton(onDismiss, modifier = Modifier.align(Alignment.End)) { Text("取消") }
        }
    }
}

@Composable
internal fun ForwardMessageDialog(
    conversations: List<Conversation>,
    groups: List<GroupConversation>,
    onDismiss: () -> Unit,
    onTarget: (String, Boolean) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var targetType by remember { mutableStateOf("ALL") }
    val targets = remember(conversations, groups, query, targetType) {
        conversationTargets(conversations, groups, query, targetType)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("转发到 HaoChat") },
        text = {
            Column {
                Text("仅站内转发，由服务端重新校验源消息与目标会话权限。", fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    query, { query = it.take(80) }, Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    placeholder = { Text("搜索单聊或群聊") },
                    leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    conversationTargetFilters().forEach { option ->
                        FilterChip(targetType == option.first, { targetType = option.first }, label = { Text(option.second) })
                    }
                }
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    val directs = targets.filter { !it.group }
                    val groupsOnly = targets.filter { it.group }
                    if (directs.isNotEmpty()) item { ConversationSectionLabel("单聊", directs.size) }
                    items(directs, key = { "forward-d-${it.id}" }) { target ->
                        ListItem(headlineContent = { Text(target.title) }, leadingContent = { Avatar(target.title) },
                            modifier = Modifier.clickable { onTarget(target.id, false) })
                    }
                    if (groupsOnly.isNotEmpty()) item { ConversationSectionLabel("群聊", groupsOnly.size) }
                    items(groupsOnly, key = { "forward-g-${it.id}" }) { target ->
                        ListItem(
                            headlineContent = { Text(target.title) },
                            supportingContent = { Text("${target.memberCount ?: 0} 位成员") },
                            leadingContent = { Avatar(target.title, Icons.Default.Groups) },
                            modifier = Modifier.clickable { onTarget(target.id, true) },
                        )
                    }
                    if (directs.isEmpty() && groupsOnly.isEmpty()) item { Text("没有匹配的站内会话", Modifier.padding(16.dp)) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

@Composable
internal fun EditMessageDialog(message: ChatMessage, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var content by remember(message.id) { mutableStateOf(message.content) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑消息") },
        text = {
            OutlinedTextField(
                value = content,
                onValueChange = { content = it.take(4000) },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3,
                maxLines = 8,
                supportingText = { Text("${content.length}/4000") },
            )
        },
        confirmButton = {
            TextButton({ onConfirm(content) }, enabled = content.isNotBlank() && content.trim() != message.content) {
                Text("保存")
            }
        },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

@Composable
internal fun ReplyQuote(message: ChatMessage?, mine: Boolean, onOpenSource: (() -> Unit)? = null) {
    val color = if (mine) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.82f)
        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.82f)
    val available = replySourceResolution(message) == ReplySourceResolution.AVAILABLE && onOpenSource != null
    Surface(
        color = color.copy(alpha = 0.12f),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth().padding(bottom = 7.dp)
            .semantics { contentDescription = replyQuoteAccessibilityLabel(message) }
            .then(if (available) Modifier.clickable(role = Role.Button, onClick = requireNotNull(onOpenSource)) else Modifier),
    ) {
        Column(Modifier.padding(horizontal = 9.dp, vertical = 6.dp)) {
            Text(replyQuoteTitle(message), fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold, color = color)
            Text(replyPreview(message), maxLines = 2, overflow = TextOverflow.Ellipsis,
                fontSize = 11.sp, color = color)
        }
    }
}

@Composable
internal fun FileMessageCard(file: SecureFile?, onLoad: () -> Unit, onOpen: (String) -> Unit) {
    LaunchedEffect(file) { if (file == null) onLoad() }
    val presentation = file?.let(::fileMessagePresentation)
    Column(
        Modifier.widthIn(min = 210.dp, max = 290.dp).then(
            if (presentation == null) Modifier else Modifier.semantics {
                contentDescription = presentation.accessibilityLabel
            },
        ),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)) {
                Icon(if (file?.mediaType?.startsWith("image/") == true) Icons.Default.Image else Icons.Default.Description,
                    null, Modifier.padding(9.dp), tint = MaterialTheme.colorScheme.primary)
            }
            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                Text(file?.displayName ?: "正在读取受控文件…", fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                presentation?.let { Text(it.metadata,
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        file?.let {
            val model = requireNotNull(presentation)
            HorizontalDivider(Modifier.padding(top = 10.dp))
            Text(model.accessLabel, fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
            if (model.actions.isNotEmpty()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    if ("PREVIEW" in model.actions) {
                        Button({ onOpen("PREVIEW") }, contentPadding = PaddingValues(horizontal = 16.dp)) {
                            Text("安全预览")
                        }
                    } else if ("DOWNLOAD" in model.actions) {
                        Button({ onOpen("DOWNLOAD") }, contentPadding = PaddingValues(horizontal = 16.dp)) {
                            Text("另存为")
                        }
                    }
                    if (model.actions == listOf("PREVIEW", "DOWNLOAD")) {
                        TextButton({ onOpen("DOWNLOAD") }) { Text("另存为") }
                    }
                }
            }
        }
    }
}
