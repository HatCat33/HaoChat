package com.haochat.mobile.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.haochat.mobile.MainUiState
import com.haochat.mobile.MainViewModel
import com.haochat.mobile.model.ChatMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatScreen(state: MainUiState, viewModel: MainViewModel) {
    val chat = state.selectedChat ?: return
    val groupMemberCount = state.groups.firstOrNull { it.id == chat.id }?.memberCount
    val header = chatHeaderSummary(chat.group, groupMemberCount, state.realtimeConnected, state.messages.size)
    val screenWidthDp = currentContainerWidthDp()
    val messageListState = rememberLazyListState()
    val showJumpToLatest by remember(messageListState, state.messages.size) {
        derivedStateOf {
            shouldShowJumpToLatest(messageListState.firstVisibleItemIndex, state.messages.size)
        }
    }
    val focusedDisplayIndex = remember(state.messages, state.focusedMessageId) {
        focusedMessageDisplayIndex(state.messages, state.focusedMessageId)
    }
    val topBarActions = remember(chat.group) { chatTopBarActions(chat.group) }
    LaunchedEffect(focusedDisplayIndex, state.messageFocusResolved) {
        if (state.messageFocusResolved && focusedDisplayIndex != null) {
            messageListState.animateScrollToItem(focusedDisplayIndex)
        }
    }
    BackHandler(onBack = viewModel::closeConversation)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var fileReading by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            fileReading = true
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        val type = context.contentResolver.getType(uri) ?: "application/octet-stream"
                        val name = queryDisplayName(context, uri)
                        val bytes = context.contentResolver.openInputStream(uri)?.use(::readLimited)
                            ?: error("无法读取所选文件")
                        Triple(name, type, bytes)
                    }
                }.onSuccess { (name, type, bytes) -> viewModel.sendFile(name, type, bytes) }
                    .onFailure { viewModel.showError(it.message ?: "无法读取所选文件") }
                fileReading = false
            }
        }
    }
    var pendingDownload by remember { mutableStateOf<PendingDownload?>(null) }
    var editingMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var recallingMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var forwardingMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var actionMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var replyFocusedMessageId by remember { mutableStateOf<String?>(null) }
    var mentionPickerOpen by remember { mutableStateOf(false) }
    var composerToolsExpanded by rememberSaveable(chat.id) { mutableStateOf(false) }
    var importantSendConfirmationOpen by remember { mutableStateOf(false) }
    LaunchedEffect(replyFocusedMessageId) {
        if (replyFocusedMessageId != null) {
            delay(1600)
            replyFocusedMessageId = null
        }
    }
    val downloadLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result: ActivityResult ->
        val pending = pendingDownload
        val uri = result.data?.data
        if (result.resultCode == android.app.Activity.RESULT_OK && pending != null && uri != null) {
            scope.launch {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use {
                        viewModel.writeFileContent(pending.fileId, "DOWNLOAD", it, MAX_DOWNLOAD_BYTES)
                    } ?: error("无法写入所选位置")
                }.onFailure {
                    runCatching { context.contentResolver.delete(uri, null, null) }
                    viewModel.showError(it.message ?: "文件保存失败")
                }
            }
        }
        pendingDownload = null
    }
    Scaffold(
        topBar = { CenterAlignedTopAppBar(
            title = { Column { Row(verticalAlignment = Alignment.CenterVertically) {
                Text(chat.title, fontWeight = FontWeight.Bold, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
                if (chat.group) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        shape = RoundedCornerShape(7.dp),
                        modifier = Modifier.padding(start = 7.dp),
                    ) { Text("内部群", fontSize = 10.sp, modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)) }
                }
            }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HaoChatStatusDot(state.realtimeConnected)
                    val visibleContext = chatHeaderContextWithIdentityTag(chat.group, header.context)
                    Text(" ${listOfNotNull(visibleContext, header.connection).joinToString(" · ")}", fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } },
            navigationIcon = { IconButton(viewModel::closeConversation) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") } },
            actions = {
                if ("SEARCH" in topBarActions) {
                    IconButton(viewModel::openCurrentChatMessageDiscovery) {
                        Icon(Icons.Default.Search, "查找当前聊天")
                    }
                }
                if ("GROUP_INFO" in topBarActions) {
                    IconButton(viewModel::openGroupInfo) {
                        Icon(Icons.Default.MoreHoriz, "群详情")
                    }
                }
            },
        ) },
        bottomBar = {
            Surface(
                shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                tonalElevation = 3.dp,
                shadowElevation = 8.dp,
            ) {
                Column(Modifier.navigationBarsPadding().imePadding().padding(top = 3.dp)) {
                    if (composerToolsExpanded) {
                        GroupCollaborationQuickActions(
                            group = chat.group,
                            onFile = { if (!fileReading) picker.launch(arrayOf("image/*", "application/pdf", "text/plain")) },
                            fileReading = fileReading,
                            important = state.composeImportant,
                            onImportant = viewModel::toggleComposeImportant,
                            onMention = { mentionPickerOpen = true },
                            onSearch = viewModel::openCurrentChatMessageDiscovery,
                            onGroupInfo = viewModel::openGroupInfo,
                        )
                    }
                    state.replyingToMessageId?.let { replyId ->
                        val replied = state.messages.firstOrNull { it.id == replyId }
                        Row(
                            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("回复消息", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold)
                                Text(replyPreview(replied), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    fontSize = 12.sp)
                            }
                            IconButton(viewModel::cancelMessageReply) {
                                Icon(Icons.Default.Close, "取消回复", Modifier.size(18.dp))
                            }
                        }
                    }
                    if (state.mentionedUserIds.isNotEmpty() || state.mentionAll) {
                        val names = if (state.mentionAll) "所有人" else
                            mentionSummary(state.groupMembers, state.mentionedUserIds)
                        Row(
                            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.secondaryContainer)
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("提及：$names", Modifier.weight(1f), maxLines = 1,
                                overflow = TextOverflow.Ellipsis, fontSize = 12.sp)
                            IconButton(viewModel::clearMentions) {
                                Icon(Icons.Default.Close, "清除提及", Modifier.size(17.dp))
                            }
                        }
                    }
                    if (state.composeImportant) {
                        Row(
                            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.tertiaryContainer)
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Default.PriorityHigh, null, Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onTertiaryContainer)
                            Text("重要消息 · 接收人需要确认收到", Modifier.weight(1f).padding(start = 7.dp),
                                fontSize = 12.sp, color = MaterialTheme.colorScheme.onTertiaryContainer)
                            TextButton(viewModel::toggleComposeImportant) { Text("取消") }
                        }
                    }
                    Row(Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { composerToolsExpanded = !composerToolsExpanded },
                            modifier = Modifier.semantics {
                                contentDescription = composerToolsAccessibilityLabel(
                                    composerToolsExpanded,
                                    if (state.composeImportant) 1 else 0,
                                )
                            },
                        ) {
                            Icon(
                                if (composerToolsExpanded) Icons.Default.Close else Icons.Default.Add,
                                null,
                            )
                        }
                        OutlinedTextField(chat.draft, viewModel::updateConversationDraft, Modifier.weight(1f),
                            placeholder = { Text(if (state.replyingToMessageId == null) "输入消息" else "输入回复") },
                            minLines = 1, maxLines = 4, shape = RoundedCornerShape(24.dp),
                            supportingText = if (shouldShowMessageDraftCounter(chat.draft)) {
                                { Text(messageDraftCounter(chat.draft)) }
                            } else null)
                        Spacer(Modifier.width(6.dp))
                        FilledIconButton(onClick = {
                            if (state.composeImportant) importantSendConfirmationOpen = true
                            else viewModel.sendMessage(chat.draft)
                        }, enabled = composerSendEnabled(chat.draft, state.messageSending, fileReading)) {
                            Icon(Icons.AutoMirrored.Filled.Send, "发送")
                        }
                    }
                }
            }
        },
    ) { padding ->
        if (state.messages.isEmpty()) EmptyState("还没有消息", "发出第一条工作消息", Modifier.padding(padding))
        else {
            val timeline = remember(state.messages) { buildMessageTimelinePresentation(state.messages) }
            Box(Modifier.fillMaxSize().padding(padding).background(MaterialTheme.colorScheme.background)) {
            LazyColumn(Modifier.fillMaxSize(), state = messageListState, reverseLayout = true,
            contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.messages.reversed(), key = { it.id }) { message ->
                val mine = message.senderUserId == state.session?.userId
                val focused = (state.messageFocusResolved && message.id == state.focusedMessageId) ||
                    message.id == replyFocusedMessageId
                val presentation = timeline[message.id] ?: MessageTimelinePresentation(false, null)
                Column(Modifier.fillMaxWidth()) {
                    presentation.dateLabel?.let { label ->
                        Surface(
                            modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 8.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .86f),
                        ) {
                            Text(label, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
                        verticalAlignment = Alignment.Top) {
                        if (chat.group && !mine) {
                            if (presentation.continuation) Spacer(Modifier.width(38.dp))
                            else Avatar(message.senderDisplayName ?: "群成员", size = 38)
                            Spacer(Modifier.width(8.dp))
                        }
                        Column(horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
                        if (chat.group && !mine && !presentation.continuation && !message.senderDisplayName.isNullOrBlank()) {
                            Text(
                                message.senderDisplayName,
                                modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Surface(
                            color = when {
                                mine -> MaterialTheme.colorScheme.primary
                                message.recalledAt != null -> MaterialTheme.colorScheme.surfaceVariant
                                message.important -> MaterialTheme.colorScheme.tertiaryContainer
                                else -> MaterialTheme.colorScheme.surface
                            },
                            contentColor = when {
                                mine -> MaterialTheme.colorScheme.onPrimary
                                message.recalledAt != null -> MaterialTheme.colorScheme.onSurfaceVariant
                                message.important -> MaterialTheme.colorScheme.onTertiaryContainer
                                else -> MaterialTheme.colorScheme.onSurface
                            },
                            shape = if (mine) RoundedCornerShape(18.dp, 6.dp, 18.dp, 18.dp)
                            else RoundedCornerShape(6.dp, 18.dp, 18.dp, 18.dp),
                            modifier = Modifier.widthIn(max =
                                messageBubbleMaxWidth(screenWidthDp, chat.group && !mine).dp)
                                .pointerInput(message.id, message.recalledAt) {
                                    if (message.recalledAt == null) {
                                        detectTapGestures(onLongPress = { actionMessage = message })
                                    }
                                }
                                .semantics {
                                    contentDescription = messageBubbleAccessibilityLabel(message, mine, state.session?.userId)
                                },
                            tonalElevation = if (mine) 0.dp else 1.dp,
                            border = when {
                                focused -> BorderStroke(2.dp, MaterialTheme.colorScheme.tertiary)
                                message.important -> BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary)
                                else -> null
                            },
                        ) {
                            Column(Modifier.padding(horizontal = 13.dp, vertical = 11.dp)) {
                                if (message.important) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.PriorityHigh, null, Modifier.size(16.dp))
                                        Text(
                                            "重要消息",
                                            modifier = Modifier.padding(start = 4.dp),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        confirmationProgress(state.messageConfirmations[message.id])?.let { progress ->
                                            Text(
                                                " · $progress",
                                                fontSize = 10.sp,
                                                color = if (mine) MaterialTheme.colorScheme.onPrimary.copy(alpha = .78f)
                                                else MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = .78f),
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(6.dp))
                                }
                                messageMentionPresentation(message, state.session?.userId)?.let { mention ->
                                    Surface(
                                        color = if (mention.emphasized) MaterialTheme.colorScheme.secondaryContainer
                                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .65f),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.padding(bottom = 7.dp),
                                    ) {
                                        Text(
                                            mention.label,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            fontSize = 11.sp,
                                            fontWeight = if (mention.emphasized) FontWeight.Bold else FontWeight.Medium,
                                            color = if (mention.emphasized) MaterialTheme.colorScheme.onSecondaryContainer
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                if (message.recalledAt != null) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.History, null, Modifier.size(15.dp))
                                        Text("消息已撤回", Modifier.padding(start = 5.dp), fontSize = 12.sp)
                                    }
                                }
                                else if (message.messageType == "FILE" && message.fileId != null) {
                                    val file = state.files[message.fileId]
                                    FileMessageCard(file, onLoad = { viewModel.loadFile(message.fileId) }, onOpen = { action ->
                                        if (action == "DOWNLOAD" && file != null) {
                                            pendingDownload = PendingDownload(message.fileId, file.displayName, file.mediaType)
                                            downloadLauncher.launch(Intent(Intent.ACTION_CREATE_DOCUMENT)
                                                .addCategory(Intent.CATEGORY_OPENABLE).setType(file.mediaType)
                                                .putExtra(Intent.EXTRA_TITLE, file.displayName))
                                        } else {
                                            scope.launch { previewFile(context, viewModel, message.fileId) }
                                        }
                                    })
                                } else {
                                    message.replyToMessageId?.let { replyId ->
                                        val replied = state.messages.firstOrNull { it.id == replyId }
                                        ReplyQuote(
                                            message = replied,
                                            mine = mine,
                                            onOpenSource = replied?.takeIf { it.recalledAt == null }?.let {
                                                {
                                                    val target = focusedMessageDisplayIndex(state.messages, replyId)
                                                    if (target == null) viewModel.showError("原消息暂不在当前同步记录中")
                                                    else {
                                                        replyFocusedMessageId = replyId
                                                        scope.launch { messageListState.animateScrollToItem(target) }
                                                    }
                                                }
                                            },
                                        )
                                    }
                                    Text(message.content)
                                }
                                if (message.recalledAt == null) {
                                    val directActions = directMessageActions(
                                        message, state.session?.userId, state.messageConfirmations[message.id],
                                    )
                                    if (directActions.isNotEmpty()) ImportantMessageActionBar(
                                        actions = directActions,
                                        onConfirm = { viewModel.confirmImportantMessage(message.id) },
                                        onReply = { viewModel.replyToMessage(message.id) },
                                    )
                                    MessageCollaborationActions(
                                        message = message,
                                        mine = mine,
                                        favorite = message.id in state.favoriteMessageIds,
                                        confirmation = state.messageConfirmations[message.id],
                                        onOpenActions = { actionMessage = message },
                                    )
                                }
                                Text(formatConversationTime(message.createdAt), fontSize = 10.sp,
                                    modifier = Modifier.align(Alignment.End).padding(top = 4.dp),
                                    color = if (mine) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.75f)
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f))
                            }
                        }
                        }
                    }
                }
            }
        }
            if (showJumpToLatest) {
                FilledTonalButton(
                    onClick = { scope.launch { messageListState.animateScrollToItem(0) } },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Icon(Icons.Default.ArrowDownward, null, Modifier.size(17.dp))
                    Text("回到最新消息", Modifier.padding(start = 5.dp))
                }
            }
            }
        }
    }
    editingMessage?.let { message ->
        EditMessageDialog(
            message = message,
            onDismiss = { editingMessage = null },
            onConfirm = { content ->
                editingMessage = null
                viewModel.editMessage(message.id, content)
            },
        )
    }
    recallingMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { recallingMessage = null },
            title = { Text("撤回这条消息？") },
            text = { Text("撤回后所有成员都会看到“消息已撤回”，此操作仍受企业时间窗和权限策略约束。") },
            confirmButton = {
                TextButton({ recallingMessage = null; viewModel.recallMessage(message.id) }) { Text("确认撤回") }
            },
            dismissButton = { TextButton({ recallingMessage = null }) { Text("取消") } },
        )
    }
    forwardingMessage?.let { message ->
        ForwardMessageDialog(
            conversations = state.conversations,
            groups = state.groups,
            onDismiss = { forwardingMessage = null },
            onTarget = { id, group ->
                forwardingMessage = null
                viewModel.forwardMessage(message.id, id, group)
            },
        )
    }
    actionMessage?.let { message ->
        val mine = message.senderUserId == state.session?.userId
        val replyShownDirectly = "REPLY" in directMessageActions(
            message,
            state.session?.userId,
            state.messageConfirmations[message.id],
        )
        MessageActionSheet(
            message = message,
            mine = mine,
            favorite = message.id in state.favoriteMessageIds,
            currentUserId = state.session?.userId,
            replyShownDirectly = replyShownDirectly,
            onDismiss = { actionMessage = null },
            onAction = { action ->
                actionMessage = null
                when (action) {
                    "REPLY" -> viewModel.replyToMessage(message.id)
                    "FORWARD" -> forwardingMessage = message
                    "FAVORITE" -> viewModel.toggleMessageFavorite(message.id)
                    "EDIT" -> editingMessage = message
                    "RECALL" -> recallingMessage = message
                }
            },
        )
    }
    if (mentionPickerOpen) {
        MentionPickerDialog(
            members = state.groupMembers,
            currentUserId = state.session?.userId,
            selected = state.mentionedUserIds,
            mentionAll = state.mentionAll,
            canMentionAll = state.groups.firstOrNull { it.id == chat.id }?.role in setOf("OWNER", "ADMIN"),
            onToggle = viewModel::toggleMention,
            onToggleAll = viewModel::toggleMentionAll,
            onDismiss = { mentionPickerOpen = false },
        )
    }
    if (importantSendConfirmationOpen) {
        AlertDialog(
            onDismissRequest = { importantSendConfirmationOpen = false },
            title = { Text("发送重要消息？") },
            text = { Text("接收人将看到确认入口。请确认内容、回复对象和提及范围准确；发送仍由服务端校验权限并记录审计。") },
            confirmButton = {
                Button({
                    importantSendConfirmationOpen = false
                    viewModel.sendMessage(chat.draft)
                }, enabled = composerSendEnabled(chat.draft, state.messageSending, fileReading)) { Text("确认发送") }
            },
            dismissButton = { TextButton({ importantSendConfirmationOpen = false }) { Text("继续编辑") } },
        )
    }
}
internal fun chatHeaderSummary(
    group: Boolean,
    memberCount: Int?,
    realtimeConnected: Boolean,
    syncedMessages: Int,
): ChatHeaderSummary {
    val context = if (group) {
        memberCount?.takeIf { it >= 0 }?.let { "内部群 · $it 位成员" } ?: "内部群"
    } else "企业单聊"
    val count = syncedMessages.coerceAtLeast(0)
    val connection = if (realtimeConnected) "实时在线 · 已同步 $count 条"
    else "离线补偿中 · 已缓存 $count 条"
    return ChatHeaderSummary(context, connection)
}

internal fun chatHeaderContextWithIdentityTag(group: Boolean, context: String): String? = when {
    !group -> context
    context.startsWith("内部群 · ") -> context.removePrefix("内部群 · ")
    else -> null
}
