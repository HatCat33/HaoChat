package com.haochat.mobile.ui

import com.haochat.mobile.files.downloadFileName
import com.haochat.mobile.files.downloadMediaType

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.haochat.mobile.MainUiState
import com.haochat.mobile.MainViewModel
import com.haochat.mobile.model.ChatMessage
import com.haochat.mobile.files.FileTransferVisit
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
    val messageListState = rememberLazyListState()
    BackHandler(onBack = viewModel::closeConversation)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val visit = state.timelineVisit
    val transferVisit = remember(state.session, chat.id, chat.group, visit) {
        val account = state.session
        FileTransferVisit {
            val latest = viewModel.state.value
            account != null && latest.session === account && latest.timelineVisit == visit && latest.selectedChat?.let {
                it.id == chat.id && it.group == chat.group
            } == true
        }
    }
    DisposableEffect(transferVisit) { onDispose { transferVisit.close() } }
    fun transferGuard(message: ChatMessage): () -> Boolean = {
        transferVisit.isCurrent() && viewModel.state.value.messages.any {
            it.id == message.id && it.fileId == message.fileId && it.recalledAt == null
        }
    }
    val groupSummary by viewModel.groupSummary.state.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    val chatWorkspaceVisible = chat.group && !state.groupInfoOpen && !state.groupPollsOpen &&
        !state.groupCheckInsOpen && !state.collectionTasksOpen
    DisposableEffect(viewModel, lifecycleOwner, state.session, chat.id, chatWorkspaceVisible) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START && chatWorkspaceVisible) viewModel.groupSummary.refresh()
            if (event == Lifecycle.Event.ON_STOP) viewModel.groupSummary.close()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (chatWorkspaceVisible && lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            viewModel.groupSummary.refresh()
        } else viewModel.groupSummary.close()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.groupSummary.close()
        }
    }
    var pendingMedia by remember { mutableStateOf<PendingMedia?>(null) }
    val mediaPicker = rememberChatMediaPicker(viewModel, transferVisit) { pendingMedia = it }
    val fileReading = mediaPicker.busy
    val imagePreviews = remember { mutableStateMapOf<String, ByteArray>() }
    val imagePreviewLoading = remember { mutableStateMapOf<String, Boolean>() }
    var pendingDownload by remember { mutableStateOf<PendingDownload?>(null) }
    var pendingDownloadGuard by remember { mutableStateOf<(() -> Boolean)?>(null) }
    var editingMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var recallingMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var forwardingMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var mergedForwardOpen by remember { mutableStateOf(false) }
    var selectedMessageIds by remember(state.timelineVisit) { mutableStateOf(setOf<String>()) }
    var selectionMode by remember(state.timelineVisit) { mutableStateOf(false) }
    var actionMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var replyFocusedMessageId by remember { mutableStateOf<String?>(null) }
    var mentionPickerOpen by remember { mutableStateOf(false) }
    var importantSendConfirmationOpen by remember { mutableStateOf(false) }
    var importantDeliveryReason by remember { mutableStateOf("") }
    LaunchedEffect(state.messages, state.files) {
        val available = state.messages.filter { it.recalledAt == null }.associateBy { it.id }
        editingMessage = editingMessage?.takeIf { available[it.id] == it }
        recallingMessage = recallingMessage?.takeIf { available[it.id] == it }
        forwardingMessage = forwardingMessage?.takeIf { available[it.id] == it }
        actionMessage = actionMessage?.takeIf { available[it.id] == it }
        selectedMessageIds = selectedMessageIds.intersect(available.keys)
        if (!mergedForwardEnabled(state.messages, selectedMessageIds)) mergedForwardOpen = false
        val attachments = available.values.mapNotNullTo(mutableSetOf()) { it.fileId }
        imagePreviews.keys.toList().filterNot {
            it in attachments && state.files[it].allowsChatThumbnail()
        }.forEach(imagePreviews::remove)
    }
    BackHandler(enabled = selectionMode) {
        selectedMessageIds = emptySet()
        selectionMode = false
    }
    LaunchedEffect(replyFocusedMessageId) {
        if (replyFocusedMessageId != null) {
            delay(1600)
            replyFocusedMessageId = null
        }
    }
    val downloadLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result: ActivityResult ->
        val pending = pendingDownload
        val guard = pendingDownloadGuard
        val uri = result.data?.data
        if (result.resultCode == android.app.Activity.RESULT_OK && pending != null && uri != null && guard != null) {
            scope.launch {
                saveControlledFile(context, viewModel, pending.fileId, uri, guard)
            }
        }
        pendingDownload = null
        pendingDownloadGuard = null
    }
    Scaffold(
        topBar = { Column { CenterAlignedTopAppBar(
            title = { Column { Row(verticalAlignment = Alignment.CenterVertically) {
                Text(chat.title, Modifier.weight(1f, fill = false), fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
                if (chat.group) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        shape = RoundedCornerShape(7.dp),
                        modifier = Modifier.padding(start = 7.dp),
                    ) { Text("内部群", fontSize = 10.sp, modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)) }
                } else if (chat.peerMemberType != "INTERNAL") {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        shape = RoundedCornerShape(7.dp),
                        modifier = Modifier.padding(start = 7.dp),
                    ) { Text(memberTypeLabel(chat.peerMemberType), fontSize = 10.sp,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)) }
                }
            }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HaoChatStatusDot(state.realtimeConnected)
                    val visibleContext = chatHeaderContextWithIdentityTag(chat.group, header.context)
                    Text(" ${listOfNotNull(visibleContext, header.connection).joinToString(" · ")}", fontSize = 11.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (!chat.group && (chat.peerExternalOrganization != null || chat.peerBlocked)) {
                    Text(
                        listOfNotNull(chat.peerExternalOrganization, if (chat.peerBlocked) "已拉黑，不能发送新消息" else null)
                            .joinToString(" · "),
                        fontSize = 10.sp, color = MaterialTheme.colorScheme.error, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            } },
            navigationIcon = { IconButton(viewModel::closeConversation) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") } },
            actions = {
                ChatHeaderActions(chat, viewModel::openCurrentChatMessageDiscovery, viewModel::openGroupInfo,
                    viewModel::openRtcHistory, viewModel::prepareRtcCall, viewModel::openRtcMeetings)
            },
        )
            if (chat.group) GroupWorkspaceQuickBar(groupSummary, viewModel.groupSummary::refresh,
                viewModel::openGroupPolls, viewModel::openGroupCheckIns, viewModel::openCollectionTasks, viewModel::openGroupTask)
        } },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 0.dp,
            ) {
                Column(Modifier.navigationBarsPadding().imePadding().padding(top = 3.dp)) {
                    if (state.offlineMessages || state.catchUpPending || state.catchUpRunning) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(when {
                                state.catchUpRunning -> "正在同步后续消息…"
                                state.offlineMessages -> "离线中 · 仅显示最近同步的消息"
                                else -> "还有未同步的消息"
                            }, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            TextButton(viewModel::continueMessageSync,
                                enabled = !state.catchUpRunning && !state.historyLoading) {
                                Text(if (state.offlineMessages) "重试" else "继续同步")
                            }
                        }
                    }
                    if (com.haochat.mobile.messaging.ChatKey(chat.id, chat.group).slot in state.failedDrafts) {
                        TextButton(viewModel::retryDraft, Modifier.fillMaxWidth()) {
                            Text("草稿尚未同步，点按重试", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    val pending = state.pendingTexts.values.firstOrNull { it.group == chat.group && it.target == chat.id }
                    if (pending != null) {
                        var confirmDiscard by remember(pending.id) { mutableStateOf(false) }
                        if (confirmDiscard) AlertDialog(
                            onDismissRequest = { confirmDiscard = false },
                            title = { Text("取消这条消息的重试？") },
                            text = { Text("将移除本机待发记录。如果服务器已收到消息，此操作不会将它撤回。") },
                            confirmButton = {
                                TextButton({ confirmDiscard = false; viewModel.discardPendingText() },
                                    enabled = !state.messageSending) { Text("确认取消重试") }
                            },
                            dismissButton = { TextButton({ confirmDiscard = false }) { Text("保留待发") } },
                        )
                        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (state.messageSending) "正在发送…" else "待确认 · ${pending.text.take(32)}",
                                Modifier.weight(1f), maxLines = 2, style = MaterialTheme.typography.bodyMedium)
                            if (!state.messageSending) {
                                TextButton({ viewModel.sendMessage(pending.text, retry = true) },
                                    enabled = !chat.peerBlocked) { Text("重试") }
                                TextButton({ confirmDiscard = true }) { Text("取消重试") }
                            }
                        }
                    }
                    if (selectionMode) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(messageSelectionSummary(state.messages, selectedMessageIds), Modifier.weight(1f),
                                fontWeight = FontWeight.SemiBold)
                            TextButton({ selectedMessageIds = emptySet(); selectionMode = false }) { Text("取消") }
                            Button(
                                { mergedForwardOpen = true },
                                enabled = mergedForwardEnabled(state.messages, selectedMessageIds),
                            ) { Text("合并转发") }
                        }
                    } else {
                    // Reply and mention previews stay above the input when a panel expands.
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
                            Text("提及：$names", Modifier.weight(1f).heightIn(min = 48.dp)
                                .clickable(onClickLabel = "调整提及成员") { mentionPickerOpen = true }.padding(vertical = 12.dp),
                                maxLines = 1,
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
                    if (state.voiceRecording) {
                        Row(
                            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.errorContainer)
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Default.FiberManualRecord, null, tint = MaterialTheme.colorScheme.error)
                            Text(
                                "正在录音 ${state.voiceRecordingSeconds.coerceAtMost(60)} / 60 秒",
                                Modifier.weight(1f).padding(start = 8.dp),
                                fontWeight = FontWeight.SemiBold,
                            )
                            TextButton(viewModel::cancelVoiceRecording) { Text("取消") }
                            Button(viewModel::stopVoiceRecording) { Text("停止") }
                        }
                    }
                    if (!state.voiceRecording) ChatComposer(
                        draft = chat.draft,
                        replying = state.replyingToMessageId != null,
                        important = state.composeImportant,
                        canSend = pending == null && !chat.peerBlocked &&
                            composerSendEnabled(chat.draft, state.messageSending, fileReading),
                        canRecord = !chat.peerBlocked && !state.voiceSending && !fileReading,
                        canAttach = !chat.peerBlocked && !fileReading && !state.mediaSending,
                        onChange = viewModel::updateConversationDraft,
                        onRecord = mediaPicker.record,
                        onSend = {
                            if (state.composeImportant) importantSendConfirmationOpen = true
                            else viewModel.sendMessage(chat.draft)
                        },
                        onLimit = { viewModel.showError("消息最多 4000 个字符，请缩短后再试") },
                    ) { close ->
                        GroupCollaborationQuickActions(
                            group = chat.group,
                            onImage = { close(); mediaPicker.select(true) },
                            onCamera = { close(); mediaPicker.photograph() },
                            onFile = { close(); mediaPicker.select(false) },
                            fileReading = fileReading,
                            important = state.composeImportant,
                            onImportant = { close(); viewModel.toggleComposeImportant() },
                            onMention = { close(); mentionPickerOpen = true },
                            onPoll = { close(); viewModel.openGroupPolls() },
                            onCheckIn = { close(); viewModel.openGroupCheckIns() },
                            onCollection = { close(); viewModel.openCollectionTasks() },
                            onSearch = { close(); viewModel.openCurrentChatMessageDiscovery() },
                            onGroupInfo = { close(); viewModel.openGroupInfo() },
                            canSendControlledImportant = canSendControlledImportant(
                                state.groups.firstOrNull { it.id == chat.id }?.role,
                                state.session?.role,
                            ),
                        )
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
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            items(state.messages.asReversed(), key = { it.id }) { message ->
                val mine = message.senderUserId == state.session?.userId
                val focused = message.id == replyFocusedMessageId
                val presentation = timeline[message.id] ?: MessageTimelinePresentation(false, null)
                ChatMessageListItem(
                    message, presentation, mine, if (chat.group) null else chat.title, state.session?.userId,
                    state.messageConfirmations[message.id], message.id in state.favoriteMessageIds,
                    selectionMode, message.id in selectedMessageIds, focused,
                    onClick = {
                        if (!selectionMode) actionMessage = message
                        else {
                            val next = toggleMessageSelection(selectedMessageIds, message)
                            if (next == selectedMessageIds) viewModel.showError("一次最多选择 50 条消息")
                            else selectedMessageIds = next
                        }
                    },
                ) {
                    if (message.messageType == "VOICE" && message.fileId != null) {
                        val voice = voiceMessagePresentation(
                            message,
                            mine,
                            state.voicePlayingMessageId == message.id,
                            state.voiceLoadingMessageId == message.id,
                            state.voicePosition.takeIf { state.voicePlayingMessageId == message.id },
                        )
                        Surface(
                            modifier = Modifier.semantics { contentDescription = voice.contentDescription }
                                .clickable { viewModel.playVoiceMessage(message) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (mine) MaterialTheme.colorScheme.surface.copy(alpha = .65f)
                            else MaterialTheme.colorScheme.primaryContainer,
                        ) {
                            Row(
                                Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    when (message.id) {
                                        state.voiceLoadingMessageId -> Icons.Default.Close
                                        state.voicePlayingMessageId -> Icons.Default.Stop
                                        else -> Icons.Default.PlayArrow
                                    },
                                    voice.actionLabel,
                                )
                                Column(Modifier.padding(start = 8.dp)) {
                                    Text(voice.durationLabel, fontWeight = FontWeight.SemiBold)
                                    if (state.voicePlayingMessageId == message.id) state.voicePosition?.let { position ->
                                        LinearProgressIndicator(progress = { position.fraction },
                                            modifier = Modifier.width(80.dp).padding(top = 3.dp))
                                    }
                                }
                                voice.statusLabel?.let {
                                    Badge(Modifier.padding(start = 8.dp)) { Text(it) }
                                }
                            }
                        }
                    }
                    else if (message.messageType == "FILE" && message.fileId != null) {
                        val file = state.files[message.fileId]
                        FileMessageCard(
                            file = file,
                            imagePreview = imagePreviews[message.fileId],
                            onLoad = { viewModel.loadFile(message.fileId) },
                            onLoadPreview = {
                                if (imagePreviewLoading[message.fileId] != true) {
                                    val guard = transferGuard(message)
                                    imagePreviewLoading[message.fileId] = true
                                    scope.launch {
                                        try {
                                            if (guard()) runCatching { viewModel.readImagePreview(message.fileId).first }
                                                .onSuccess {
                                                    if (guard() && viewModel.state.value.files[message.fileId] == file &&
                                                        file.allowsChatThumbnail()) cacheChatPreview(imagePreviews, message.fileId, it)
                                                }
                                                .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                                        } finally { imagePreviewLoading.remove(message.fileId) }
                                    }
                                }
                            },
                            onOpen = { action ->
                                val guard = transferGuard(message)
                                if (guard()) {
                                    if (action == "DOCUMENT" && file != null) {
                                        viewModel.openFileLibrary()
                                        viewModel.openLibraryFile(message.fileId)
                                    } else if (action == "DOWNLOAD" && file != null) {
                                        pendingDownload = PendingDownload(message.fileId, file.downloadFileName(), file.downloadMediaType())
                                        pendingDownloadGuard = guard
                                        downloadLauncher.launch(Intent(Intent.ACTION_CREATE_DOCUMENT)
                                            .addCategory(Intent.CATEGORY_OPENABLE).setType(file.downloadMediaType())
                                            .putExtra(Intent.EXTRA_TITLE, file.downloadFileName()))
                                    } else {
                                        scope.launch { previewFile(context, viewModel, message.fileId, guard) }
                                    }
                                }
                            },
                        )
                    } else {
                        message.replyToMessageId?.let { replyId ->
                            val replied = state.messages.firstOrNull { it.id == replyId }
                            ReplyQuote(
                                message = replied,
                                mine = mine,
                                onOpenSource = if (replied?.recalledAt != null) null else ({
                                    val target = focusedMessageDisplayIndex(state.messages, replyId)
                                    if (target == null) viewModel.locateReply(replyId)
                                    else {
                                        replyFocusedMessageId = replyId
                                        scope.launch { messageListState.animateScrollToItem(target) }
                                    }
                                }),
                            )
                        }
                        Text(message.content, fontSize = 16.sp, lineHeight = 23.sp)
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
                    }
                }
            }
            if (state.historyBefore > 0 && !state.offlineMessages) item(key = "history-before") {
                TextButton(viewModel::loadEarlierMessages, Modifier.fillMaxWidth(), enabled = !state.historyLoading && !state.catchUpRunning) {
                    Text(if (state.historyLoading) "正在加载…" else "加载更早消息")
                }
            }
        }
            TimelineViewport(
                state = state,
                list = messageListState,
                covered = selectionMode || actionMessage != null || editingMessage != null || recallingMessage != null ||
                    forwardingMessage != null || mergedForwardOpen || mentionPickerOpen || importantSendConfirmationOpen ||
                    pendingMedia != null || pendingDownload != null || fileReading,
                acknowledge = viewModel::acknowledgeVisible,
                jump = { scope.launch { messageListState.animateScrollToItem(0) } },
            )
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
    if (forwardingMessage != null || mergedForwardOpen) {
        val sources = remember(forwardingMessage, mergedForwardOpen) {
            forwardingMessage?.let { listOf(it) } ?: selectedForwardMessages(state.messages, selectedMessageIds)
        }
        ForwardMessageDialog(
            state = state,
            sources = sources,
            onDismiss = { forwardingMessage = null; mergedForwardOpen = false },
            onConfirm = { request ->
                viewModel.forwarding.submit(request) {
                    forwardingMessage = null
                    mergedForwardOpen = false
                    selectedMessageIds = emptySet()
                    selectionMode = false
                }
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
            confirmation = state.messageConfirmations[message.id],
            refreshConfirmation = { viewModel.importantReceipts.refresh(message) },
            onDismiss = { actionMessage = null },
            onAction = { action ->
                actionMessage = null
                when (action) {
                    "REPLY" -> viewModel.replyToMessage(message.id)
                    "COPY" -> {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("HaoChat 消息", message.content))
                    }
                    "FORWARD" -> forwardingMessage = message
                    "MULTI_SELECT" -> {
                        selectionMode = true
                        selectedMessageIds = toggleMessageSelection(emptySet(), message)
                    }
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
            initial = com.haochat.mobile.group.MentionSelection(state.mentionedUserIds, state.mentionAll),
            canMentionAll = state.groups.firstOrNull { it.id == chat.id }?.role in setOf("OWNER", "ADMIN"),
            onApply = {
                if (viewModel.applyMentions(it, chat.id, state.timelineVisit)) mentionPickerOpen = false
            },
            onDismiss = { mentionPickerOpen = false },
        )
    }
    if (importantSendConfirmationOpen) {
        AlertDialog(
            onDismissRequest = { importantSendConfirmationOpen = false },
            title = { Text("发送受控重要通知？") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("仅发送到当前企业群，接收人需要确认收到，全程记录审计。")
                OutlinedTextField(
                    importantDeliveryReason,
                    { importantDeliveryReason = it.take(200) },
                    label = { Text("业务原因（必填）") },
                    supportingText = { Text("例如：生产事故处置、紧急制度确认") },
                )
            } },
            confirmButton = {
                Button({
                    importantSendConfirmationOpen = false
                    viewModel.sendMessage(chat.draft, importantDeliveryReason.trim())
                    importantDeliveryReason = ""
                }, enabled = composerSendEnabled(chat.draft, state.messageSending, fileReading) &&
                    importantDeliveryReason.trim().length >= 2) { Text("确认发送") }
            },
            dismissButton = { TextButton({ importantSendConfirmationOpen = false }) { Text("继续编辑") } },
        )
    }
    mediaPicker.cancelRead?.let { cancel ->
        AlertDialog(onDismissRequest = cancel, title = { Text("正在读取所选文件") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("读取完成后可预览并确认发送。")
                }
            },
            confirmButton = { TextButton(cancel) { Text("取消读取") } })
    }
    pendingMedia?.let { media ->
        val request = remember(media) {
            com.haochat.mobile.messaging.ChatMediaRequest(state, media.name, media.type, media.bytes)
        }
        PendingMediaDialog(
            media = media,
            recipient = chat.title,
            sending = state.mediaSending,
            allowed = !chat.peerBlocked,
            onDismiss = { pendingMedia = null },
            onSend = {
                if (transferVisit.isCurrent()) viewModel.chatMediaSender.submit(request) {
                    if (pendingMedia === media) pendingMedia = null
                }
            },
        )
    }
    state.voiceDraft?.let { draft ->
        VoiceDraftDialog(
            duration = when {
                state.voiceLoadingMessageId == "draft" -> "准备中…"
                state.voicePlayingMessageId == "draft" && state.voicePosition != null ->
                    "${state.voicePosition.seconds}秒 / ${voiceDurationLabel(draft.durationSeconds)}"
                else -> voiceDurationLabel(draft.durationSeconds)
            },
            sending = state.voiceSending,
            playing = state.voicePlayingMessageId == "draft" || state.voiceLoadingMessageId == "draft",
            uploaded = draft.uploadedFileId != null,
            onPlay = viewModel::previewVoiceDraft,
            onStop = viewModel::stopVoicePlayback,
            onDiscard = viewModel::discardVoiceDraft,
            onRecord = viewModel::startVoiceRecording,
            onSend = viewModel::sendVoiceDraft,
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
