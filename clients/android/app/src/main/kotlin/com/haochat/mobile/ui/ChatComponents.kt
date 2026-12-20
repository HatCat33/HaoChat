package com.haochat.mobile.ui

import kotlinx.coroutines.launch
import com.haochat.mobile.model.MessageConfirmation

import com.haochat.mobile.files.canOpenExternalViewer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Forward
import androidx.compose.material.icons.automirrored.filled.Assignment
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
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
    onImage: () -> Unit,
    onCamera: () -> Unit,
    onFile: () -> Unit,
    fileReading: Boolean,
    important: Boolean,
    onImportant: () -> Unit,
    onMention: () -> Unit,
    onPoll: () -> Unit,
    onCheckIn: () -> Unit,
    onCollection: () -> Unit,
    onSearch: () -> Unit,
    onGroupInfo: () -> Unit,
    canSendControlledImportant: Boolean,
) {
    val presentations = composerToolPresentations(group, fileReading, important, canSendControlledImportant)
    val actions = mapOf(
        "IMAGE" to onImage,
        "CAMERA" to onCamera,
        "FILE" to onFile,
        "IMPORTANT" to onImportant,
        "MENTION" to onMention,
        "POLL" to onPoll,
        "CHECK_IN" to onCheckIn,
        "COLLECTION" to onCollection,
        "SEARCH" to onSearch,
        "GROUP_INFO" to onGroupInfo,
    )
    val icons = mapOf(
        "IMAGE" to Icons.Default.Image,
        "CAMERA" to Icons.Default.PhotoCamera,
        "FILE" to Icons.Default.AttachFile,
        "IMPORTANT" to Icons.Default.PriorityHigh,
        "MENTION" to Icons.Default.AlternateEmail,
        "POLL" to Icons.Default.HowToVote,
        "CHECK_IN" to Icons.Default.LocationOn,
        "COLLECTION" to Icons.AutoMirrored.Filled.Assignment,
        "SEARCH" to Icons.Default.Search,
        "GROUP_INFO" to Icons.Default.Groups,
    )
    val rowSize = composerToolColumns(currentContainerWidthDp(), androidx.compose.ui.platform.LocalDensity.current.fontScale)
    Column(Modifier.fillMaxWidth().heightIn(max = 228.dp).verticalScroll(rememberScrollState())
        .padding(horizontal = 8.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        presentations.chunked(rowSize).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { item ->
                    Column(Modifier.weight(1f).heightIn(min = 64.dp).clickable(
                        enabled = item.enabled, role = Role.Button, onClickLabel = item.label,
                        onClick = requireNotNull(actions[item.id])),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Surface(
                            shape = RoundedCornerShape(15.dp),
                            color = if (item.selected) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surface,
                            border = if (item.selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                        ) {
                            Icon(requireNotNull(icons[item.id]), null, Modifier.padding(12.dp).size(24.dp),
                                tint = if (!item.enabled) MaterialTheme.colorScheme.outline
                                    else MaterialTheme.colorScheme.primary)
                        }
                        Text(item.label, modifier = Modifier.padding(top = 3.dp), maxLines = 2,
                            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
                    }
                }
                repeat(rowSize - row.size) { Spacer(Modifier.weight(1f)) }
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
internal fun MessageFooter(message: ChatMessage, favorite: Boolean, modifier: Modifier = Modifier) {
    val labels = if (message.recalledAt == null) messageFooterStatusLabels(message, favorite) else emptyList()
    val time = messageClock(message.createdAt)
    Text((labels + time).filter(String::isNotBlank).joinToString(" · "), modifier,
        style = MaterialTheme.typography.labelSmall, color = LocalContentColor.current.copy(alpha = .94f))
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
    confirmation: MessageConfirmation?,
    refreshConfirmation: suspend () -> Boolean,
    onAction: (String) -> Unit,
) {
    val actions = messageActionPresentations(message, currentUserId, favorite, replyShownDirectly)
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp).padding(bottom = 18.dp),
        ) {
            Text("消息操作", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                messageActionPanelSummary(message, mine),
                modifier = Modifier.padding(top = 3.dp, bottom = 12.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (message.important && message.recalledAt == null) {
                val scope = rememberCoroutineScope()
                var loading by remember(message.id) { mutableStateOf(false) }
                var failed by remember(message.id) { mutableStateOf(false) }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(confirmationProgress(confirmation) ?: "尚未获取确认进度")
                        if (!mine && confirmation != null) {
                            Text(if (confirmation.confirmedByMe) "我已确认" else "我尚未确认",
                                style = MaterialTheme.typography.bodySmall)
                        }
                        if (failed) Text("更新失败，请重试", color = MaterialTheme.colorScheme.error)
                    }
                    TextButton({
                        if (!loading) {
                            loading = true
                            failed = false
                            scope.launch {
                                try { failed = !refreshConfirmation() } finally { loading = false }
                            }
                        }
                    }, enabled = !loading) { Text(if (loading) "读取中…" else "刷新进度") }
                }
            }
            actions.chunked(3).forEach { rowActions ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    rowActions.forEach { action ->
                        val icon = when (action.id) {
                            "REPLY" -> Icons.AutoMirrored.Filled.Reply
                            "COPY" -> Icons.Default.ContentCopy
                            "FORWARD" -> Icons.AutoMirrored.Filled.Forward
                            "MULTI_SELECT" -> Icons.Default.Checklist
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
internal fun PendingMediaDialog(
    media: PendingMedia,
    recipient: String,
    allowed: Boolean,
    sending: Boolean,
    onDismiss: () -> Unit,
    onSend: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!sending) onDismiss() },
        title = { Text(if (media.image) "发送图片" else "发送文件") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("发送给 $recipient", fontWeight = FontWeight.SemiBold)
                if (!allowed) Text("该联系人已拉黑，无法发送", color = MaterialTheme.colorScheme.error)
                if (media.image) {
                    Surface(
                        Modifier.fillMaxWidth().heightIn(min = 120.dp),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            ChatThumbnail(media.bytes, "待发送图片", fit = true)
                        }
                    }
                }
                Text(media.name, Modifier.padding(top = 12.dp), fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("${media.type} · ${formatBytes(media.bytes.size.toLong())}", fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("发送后将作为受控文件消息保存，预览和转发继续受企业权限约束。",
                    Modifier.padding(top = 10.dp), fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            Button(onSend, enabled = allowed && !sending) {
                if (sending) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Text(if (sending) "发送中" else "确认发送", Modifier.padding(start = if (sending) 7.dp else 0.dp))
            }
        },
        dismissButton = { TextButton(onDismiss, enabled = !sending) { Text("取消") } },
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
    val color = if (mine) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f)
        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.82f)
    val available = replySourceResolution(message) != ReplySourceResolution.RECALLED && onOpenSource != null
    Surface(
        color = color.copy(alpha = 0.12f),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth().padding(bottom = 7.dp)
            .semantics { contentDescription = if (message == null && available) "点击查找引用原文" else replyQuoteAccessibilityLabel(message) }
            .then(if (available) Modifier.clickable(role = Role.Button, onClick = requireNotNull(onOpenSource)) else Modifier),
    ) {
        Column(Modifier.padding(horizontal = 9.dp, vertical = 6.dp)) {
            Text(replyQuoteTitle(message), fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold, color = color)
            Text(if (message == null && available) "点击查看原消息" else replyPreview(message), maxLines = 2, overflow = TextOverflow.Ellipsis,
                fontSize = 11.sp, color = color)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FileMessageCard(
    file: SecureFile?,
    imagePreview: ByteArray?,
    onLoad: () -> Unit,
    onLoadPreview: () -> Unit,
    onOpen: (String) -> Unit,
) {
    LaunchedEffect(file) { if (file == null) onLoad() }
    // Evicting a preview while several rows are visible must not start a fetch/evict loop.
    LaunchedEffect(file) {
        if (file.allowsChatThumbnail() && imagePreview == null) onLoadPreview()
    }
    val presentation = file?.let(::fileMessagePresentation)
    Column(
        Modifier.widthIn(min = 210.dp, max = 290.dp).then(
            if (presentation == null) Modifier else Modifier.semantics {
                contentDescription = presentation.accessibilityLabel
            },
        ),
    ) {
        if (file?.mediaType?.startsWith("image/") == true) {
            Surface(
                Modifier.fillMaxWidth().heightIn(min = 110.dp).clickable(
                    enabled = file.canOpenExternalViewer(),
                    onClickLabel = "通过获准外部应用预览图片",
                ) { onOpen("PREVIEW") },
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (imagePreview != null && file.allowsChatThumbnail()) {
                        ChatThumbnail(imagePreview, "受控图片 ${file.displayName}")
                    } else {
                        Icon(Icons.Default.Image, "受控图片", Modifier.size(52.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                    Surface(
                        Modifier.align(Alignment.BottomStart).padding(8.dp),
                        color = MaterialTheme.colorScheme.scrim.copy(alpha = .68f),
                        shape = RoundedCornerShape(8.dp),
                    ) { Text("受控图片", Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        color = Color.White, fontSize = 10.sp) }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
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
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End,
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    model.actions.forEachIndexed { index, action ->
                        if (index == 0) {
                            Button({ onOpen(action) }, contentPadding = PaddingValues(horizontal = 12.dp)) {
                                Text(fileMessageActionLabel(it, action))
                            }
                        } else {
                            TextButton({ onOpen(action) }) { Text(fileMessageActionLabel(it, action)) }
                        }
                    }
                }
            }
        }
    }
}
