package com.haochat.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.platform.LocalView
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
fun HaoChatApp(
    viewModel: MainViewModel,
    themePreference: ThemePreference = ThemePreference.SYSTEM,
    onThemePreferenceChange: (ThemePreference) -> Unit = {},
    inCallWindow: Boolean = false,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val positions = remember(state.session) { HomePositions() }
    val context = LocalContext.current
    val view = LocalView.current
    val sensitiveSurface = isSensitiveSurface(state)
    val callWindowAllowed = state.rtcCall != null && viewModel.canEnterRtcPictureInPicture()
    DisposableEffect(view, callWindowAllowed) {
        val activity = view.context as? MainActivity
        if (callWindowAllowed) activity?.setCallWindowEnabled(true)
        onDispose { if (callWindowAllowed) activity?.setCallWindowEnabled(false) }
    }
    DisposableEffect(view, sensitiveSurface, state.notificationPreference?.sensitiveScreenCaptureBlocked) {
        val activity = view.context as? MainActivity
        activity?.setSensitiveContentProtected(
            sensitiveSurface && state.notificationPreference?.sensitiveScreenCaptureBlocked != false,
        )
        onDispose { activity?.setSensitiveContentProtected(false) }
    }
    // Never fall through to chat, account data or error overlays after a call ends inside PiP.
    if (inCallWindow) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (callWindowAllowed) RtcCallScreen(requireNotNull(state.rtcCall), viewModel)
            else Text("通话窗口已关闭")
        }
        return
    }
    LaunchedEffect(state.session?.userId) {
        if (state.session != null) {
            delay(500)
            (context as? MainActivity)?.requestNotificationPermission()
        }
    }
    Box(Modifier.fillMaxSize()) {
        when {
            state.meetingDirectory != null && state.rtcMeeting == null && state.rtcCall == null ->
                MeetingDirectoryScreen(state, viewModel.meetings)
            state.rtcMeeting != null -> RtcMeetingScreen(
                meeting = requireNotNull(state.rtcMeeting),
                onJoin = viewModel::joinRtcMeeting,
                onLeave = viewModel::leaveRtcMeeting,
                onToggleMute = {}, onToggleVideo = {}, onScreenShare = {},
                onBack = viewModel.meetings::close, onRefresh = viewModel::openRtcMeetings,
                writing = state.meetingWriting, self = state.session?.userId,
                onManage = viewModel::manageRtcMeetingParticipant,
            )
            state.rtcCall != null -> RtcCallScreen(requireNotNull(state.rtcCall), viewModel)
            state.restoringSession -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            state.session == null -> AuthScreen(state, viewModel)
            state.selectedChat != null -> androidx.compose.runtime.key(
                state.session?.tenantId, state.session?.userId, state.selectedChat?.id, state.selectedChat?.group, state.timelineVisit,
            ) { ChatScreen(state, viewModel) }
            else -> HomeScreen(state, viewModel, themePreference, onThemePreferenceChange, positions)
        }
        state.rtcPreflight?.let { preflight ->
            RtcPreflightDialog(preflight, viewModel::dismissRtcPreflight, viewModel::confirmRtcPreflight)
        }
        if (state.notificationsOpen) NotificationDialog(state, viewModel)
        if (state.approvalsOpen) ApprovalCenter(state, viewModel)
        if (state.attendanceOpen) AttendanceCenter(state, viewModel)
        if (state.devicesOpen) DeviceCenter(state, viewModel)
        if (state.fileLibraryOpen) FileLibraryCenter(state, viewModel)
        if (state.announcementsOpen) AnnouncementCenter(state, viewModel)
        if (state.messageDiscoveryOpen) MessageDiscoveryScreen(state, viewModel)
        state.history?.let { history ->
            MessageHistoryScreen(history, state.session?.userId.orEmpty(), viewModel.historyController::close,
                { viewModel.historyController.show(history) }, viewModel::historyToLatest, viewModel.historyController::step,
                viewModel.historyController::reference)
        }
        if (state.groupInfoOpen) GroupInfoScreen(state, viewModel)
        if (state.businessSpacesOpen) BusinessSpaceCenter(state, viewModel)
        if (state.groupPollsOpen) GroupPollScreen(state, viewModel)
        if (state.groupCheckInsOpen) GroupCheckInScreen(state, viewModel)
        if (state.collectionTasksOpen) GroupCollectionScreen(state, viewModel)
        if (state.rtcHistoryOpen) {
            Surface(Modifier.fillMaxSize()) {
                RtcCallHistoryScreen(state, viewModel::closeRtcHistory, viewModel::loadRtcHistory, viewModel::returnToHistoryChat)
            }
        }
        if (state.adminWorkspaceOpen) {
            Surface(Modifier.fillMaxSize()) { AdminWorkspaceScreen(state, viewModel) }
        }
        if (state.documentCenterOpen) {
            Surface(Modifier.fillMaxSize()) {
                if (state.documentEditor != null) NativeDocumentEditor(
                    state = requireNotNull(state.documentEditor),
                    versions = state.documentVersions,
                    notice = state.documentError ?: state.documentNotice,
                    onBack = viewModel::closeDocumentCenter,
                    onTitleChange = { title -> viewModel.editorController.change(false) { it.copy(title = title) } },
                    onBlocksChange = { blocks -> viewModel.editorController.change(true) { it.copy(blocks = blocks) } },
                    onBatch = viewModel.editorController::applyBatch,
                    onTableChange = { columns, rows ->
                        viewModel.editorController.change(true) { it.copy(columns = columns, rows = rows) }
                    },
                    onSave = { viewModel.editorController.write() },
                    onRecoverDraft = viewModel.editorController::recover,
                    onKeepAndLeave = viewModel.editorController::keepAndLeave,
                    onStartFresh = viewModel.editorController::startFresh,
                    onUndo = viewModel.editorController::undo,
                    review = state.documentReview,
                    onReview = viewModel.editorController::review,
                    onDismissReview = viewModel.editorController::dismissReview,
                    onResolve = viewModel.editorController::resolve,
                    onRestoreVersion = { viewModel.editorController.write(restore = it) },
                ) else DocumentCenterScreen(
                    view = state.documentCenterView,
                    items = state.documents,
                    catalog = state.documentCatalog,
                    canCreateTemplate = state.session?.role == "TENANT_ADMIN",
                    writing = state.documentWriting,
                    writeBlocked = state.documentWriteBlocked,
                    onRetryResources = viewModel.documentCenter::resources,
                    onRetryList = viewModel.documentCenter::reload,
                    selectedScopeId = state.documentScopeId,
                    selectedFolderId = state.documentFolderId,
                    query = state.documentQuery,
                    loading = state.documentLoading,
                    resourcesLoading = state.documentResourcesLoading,
                    error = state.documentError,
                    notice = state.documentNotice,
                    onViewChange = viewModel.documentCenter::view,
                    onScopeChange = viewModel.documentCenter::selectScope,
                    onFolderChange = viewModel.documentCenter::folder,
                    onQueryChange = viewModel.documentCenter::query,
                    onOpen = viewModel.documentCenter::open,
                    onAction = viewModel.documentCenter::update,
                    onBack = viewModel::closeDocumentCenter,
                    onCreate = viewModel.documentCenter::create,
                    onCreateFolder = viewModel.documentCenter::createFolder,
                    onCreateTemplate = viewModel.documentCenter::createTemplate,
                )
            }
        }
        state.selectedDirectoryMember?.let { member ->
            DirectoryMemberDialog(
                member = member,
                departments = state.departments,
                directory = state.directory,
                currentUserId = state.session?.userId,
                pending = state.directoryActionPending,
                onDismiss = viewModel.directoryController::close,
                onChat = { viewModel.directoryController.start(member) },
                onPreference = { favorite, blocked ->
                    viewModel.directoryController.preference(member, favorite, blocked)
                },
            )
        }
        if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
        (state.error ?: state.notice)?.let { message ->
            val dismiss = if (state.error != null) viewModel::dismissError else viewModel::dismissNotice
            Snackbar(
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding().padding(16.dp),
                action = { TextButton(onClick = dismiss) { Text("知道了") } },
            ) { Text(message) }
        }
    }
}

internal fun MainUiState.allowsCallWindow(mediaAvailable: Boolean): Boolean {
    val current = rtcCall ?: return false
    val user = session?.userId ?: return false
    return mediaAvailable && !restoringSession && rtcMeeting == null && error == null && !isSensitiveSurface(this) &&
        current.phase == com.haochat.mobile.RtcCallPhase.CONNECTED && current.call.mediaKind == "VIDEO" &&
        (user == current.call.initiatorUserId || user == current.call.calleeUserId)
}

internal fun isSensitiveSurface(state: MainUiState): Boolean =
    (state.approvalsOpen && state.selectedApproval != null) ||
        (state.fileLibraryOpen && state.selectedLibraryFile != null) ||
        state.adminWorkspaceOpen || state.documentEditor != null || state.history != null || state.messageDiscoveryOpen

@Composable
private fun AuthScreen(state: MainUiState, viewModel: MainViewModel) {
    var tenant by rememberSaveable { mutableStateOf("") }
    val challenge = state.pendingChallenge
    val verification = state.pendingVerificationLogin
    val invitation = state.invitationPreview
    val policy = state.loginPolicy.forTenant(tenant)
    val methods = policy.methodsFor(tenant)
    var authMode by remember(tenant, methods) { mutableStateOf(methods.firstOrNull()) }
    val mode = authMode
    // No password, invitation credential or contact target in saved instance state.
    var username by remember(tenant, invitation?.invitationId) { mutableStateOf("") }
    var password by remember(tenant, mode, challenge, invitation) { mutableStateOf("") }
    var code by remember(challenge?.challenge?.id, verification?.challenge?.id) { mutableStateOf("") }
    var destination by remember(tenant, mode, verification, invitation) { mutableStateOf("") }
    var invitationToken by remember(tenant, mode) { mutableStateOf("") }
    var invitationDisplayName by remember(invitation) { mutableStateOf("") }
    var invitationEmail by remember(invitation) { mutableStateOf("") }
    var invitationPhone by remember(invitation) { mutableStateOf("") }
    var invitationPassword by remember(invitation) { mutableStateOf("") }
    val reset = { invitationToken = ""; viewModel.resetAuthFlow() }
    BackHandler(challenge != null || verification != null || invitation != null) { if (!state.loading) reset() }
    LaunchedEffect(invitation) {
        if (invitation != null && invitationToken.isBlank()) viewModel.resetAuthFlow()
    }
    val actionHeight = minimumPrimaryActionHeight(LocalDensity.current.fontScale).dp

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 28.dp, vertical = 24.dp).statusBarsPadding().navigationBarsPadding().imePadding(),
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(62.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Forum, null, tint = Color.White, modifier = Modifier.size(35.dp))
        }
        Spacer(Modifier.height(22.dp))
        Text(when { challenge != null -> "验证这台设备"; verification != null -> "输入登录验证码"
            invitation != null -> "加入 ${invitation.tenantName}"; else -> "欢迎使用 HaoChat" },
            style = MaterialTheme.typography.headlineSmall)
        Text(
            when { challenge != null -> challenge.challenge.channelHint?.let { "验证码已发送至 $it" }
                ?: "请输入企业管理员提供的验证码"
                verification != null -> verification.challenge.channelHint?.let { "验证码已发送至 $it" }
                    ?: "请输入收到的验证码"
                invitation != null -> "企业邀请已验证，请补全账号资料"
                else -> "连接你的企业，继续安全协作" },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp, bottom = 28.dp),
        )
        if (challenge == null && verification == null && invitation == null) {
            ServerSettings(viewModel, enabled = !state.loading)
            OutlinedTextField(tenant, { tenant = it }, Modifier.fillMaxWidth(), enabled = !state.loading, label = { Text("企业代码") },
                leadingIcon = { Icon(Icons.Default.Domain, null) }, singleLine = true)
            TextButton({ viewModel.loadLoginPolicy(tenant) }, Modifier.align(Alignment.End),
                enabled = !state.loading && tenant.isNotBlank()) { Text("查询企业登录方式") }
            if (policy != null) {
                Text(policy.tenantName, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 8.dp))
                if (methods.size > 1) SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    methods.forEachIndexed { index, option ->
                        SegmentedButton(mode == option, { authMode = option }, enabled = !state.loading,
                            shape = SegmentedButtonDefaults.itemShape(index, methods.size)) { Text(option.label) }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            if (mode == null) {
                Text("企业暂未开放登录方式，请联系管理员。", color = MaterialTheme.colorScheme.error)
            } else if (mode == LoginMethod.PASSWORD) {
                OutlinedTextField(username, { username = it }, Modifier.fillMaxWidth(), label = { Text("账号") },
                    leadingIcon = { Icon(Icons.Default.Person, null) }, singleLine = true)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text("密码") },
                    leadingIcon = { Icon(Icons.Default.Lock, null) }, visualTransformation = PasswordVisualTransformation(),
                    singleLine = true)
                Button({ viewModel.login(tenant, username, password) }, Modifier.fillMaxWidth().padding(top = 22.dp)
                    .heightIn(min = actionHeight), enabled = !state.loading) { Text("安全登录") }
            } else {
                OutlinedTextField(destination, { destination = it }, Modifier.fillMaxWidth(),
                    label = { Text(if (mode == LoginMethod.EMAIL) "企业邮箱" else "手机号") },
                    leadingIcon = { Icon(if (mode == LoginMethod.EMAIL) Icons.Default.Email else Icons.Default.Phone, null) },
                    singleLine = true)
                Button({ viewModel.requestVerificationLogin(tenant, destination, mode.name) },
                    Modifier.fillMaxWidth().padding(top = 22.dp).heightIn(min = actionHeight),
                    enabled = !state.loading) { Text("发送验证码") }
            }
            HorizontalDivider(Modifier.padding(vertical = 18.dp))
            OutlinedTextField(invitationToken, { invitationToken = it }, Modifier.fillMaxWidth(),
                enabled = !state.loading, visualTransformation = PasswordVisualTransformation(),
                label = { Text("企业邀请口令") }, leadingIcon = { Icon(Icons.Default.Link, null) }, singleLine = true)
            TextButton({ viewModel.loadInvitation(invitationToken) }, Modifier.align(Alignment.End),
                enabled = !state.loading && invitationToken.isNotBlank()) { Text("使用邀请加入") }
        } else if (challenge != null || verification != null) {
            OutlinedTextField(code, { code = it.filter(Char::isDigit).take(6) }, Modifier.fillMaxWidth(),
                label = { Text("6 位验证码") }, leadingIcon = { Icon(Icons.Default.VerifiedUser, null) }, singleLine = true)
            (challenge?.challenge?.reviewCode ?: verification?.challenge?.reviewCode)?.let {
                AssistChip(onClick = { code = it }, label = { Text("本地验收码：$it") },
                    leadingIcon = { Icon(Icons.Default.Science, null) })
            }
            Button({ if (challenge != null) viewModel.verifyChallenge(code) else viewModel.verifyVerificationLogin(code) },
                Modifier.fillMaxWidth().padding(top = 22.dp)
                .heightIn(min = actionHeight),
                enabled = !state.loading && code.length == 6) { Text("验证并登录") }
            TextButton(reset, Modifier.align(Alignment.CenterHorizontally), enabled = !state.loading) { Text("返回登录") }
        } else if (invitation != null) {
            OutlinedTextField(invitation.username ?: username, { username = it }, Modifier.fillMaxWidth(),
                label = { Text("账号") }, leadingIcon = { Icon(Icons.Default.Person, null) }, singleLine = true,
                enabled = invitation.username == null)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(invitation.displayName ?: invitationDisplayName, { invitationDisplayName = it },
                Modifier.fillMaxWidth(), label = { Text("姓名") }, singleLine = true,
                enabled = invitation.displayName == null)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(invitation.email ?: invitationEmail, { invitationEmail = it }, Modifier.fillMaxWidth(),
                label = { Text("邮箱") }, singleLine = true, enabled = invitation.email == null)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(invitation.phone ?: invitationPhone, { invitationPhone = it }, Modifier.fillMaxWidth(),
                label = { Text("手机号") }, singleLine = true, enabled = invitation.phone == null)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(invitationPassword, { invitationPassword = it }, Modifier.fillMaxWidth(),
                label = { Text("设置至少 12 位密码") }, visualTransformation = PasswordVisualTransformation(),
                singleLine = true)
            Button({ viewModel.acceptInvitation(invitationToken,
                    invitation.username ?: username.ifBlank { null },
                    invitation.displayName ?: invitationDisplayName.ifBlank { null }, invitationPassword,
                    invitation.email ?: invitationEmail.ifBlank { null }, invitation.phone ?: invitationPhone.ifBlank { null }) },
                Modifier.fillMaxWidth().padding(top = 20.dp).heightIn(min = actionHeight),
                enabled = !state.loading && invitationPassword.length >= 12) { Text("加入企业并登录") }
            TextButton(reset, Modifier.align(Alignment.CenterHorizontally), enabled = !state.loading) { Text("取消") }
        }
        HaoChatPermissionNotice(
            "凭据由 Android 系统密钥加密，仅保存在本机；登录方式和邀请资格最终由服务端策略决定。",
            modifier = Modifier.padding(top = 22.dp),
            title = "安全与权限",
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeScreen(
    state: MainUiState,
    viewModel: MainViewModel,
    themePreference: ThemePreference,
    onThemePreferenceChange: (ThemePreference) -> Unit,
    positions: HomePositions,
) {
    var createGroupOpen by remember(positions) { mutableStateOf(false) }
    var moreMenuOpen by remember(state.section) { mutableStateOf(false) }
    var filterMenuOpen by remember(state.section) { mutableStateOf(false) }
    val inbox = state.section == HomeSection.MESSAGES
    val navigationScope = rememberCoroutineScope()
    val selectSection: (HomeSection) -> Unit = { section ->
        when (homeTap(state.section, section)) {
            HomeTap.CHANGE -> viewModel.selectSection(section)
            HomeTap.NEXT_UNREAD -> positions.inbox.reselect++
            HomeTap.TOP -> {
                val list = positions.position(section)
                navigationScope.launch {
                    if (list.firstVisibleItemIndex > 15) list.scrollToItem(0)
                    else list.animateScrollToItem(0)
                }
            }
        }
    }
    val compact = currentContainerWidthDp() < 380 || LocalDensity.current.fontScale > 1.2f
    val navigationMode = homeNavigationMode(currentContainerWidthDp())
    val header = homeHeaderPresentation(state.section, state.session, state.identity, state.realtimeConnected)
    val topBarActions = homeTopBarActions(state.section)
    val navigationBadges = remember(state.conversations, state.groups, state.approvalTasks, state.announcements) {
        homeNavigationBadges(state.conversations, state.groups, state.approvalTasks, state.announcements)
    }
    Scaffold(
        topBar = {
            Column {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                navigationIcon = {
                    if (inbox) {
                        IconButton({ viewModel.selectSection(HomeSection.PROFILE) },
                            Modifier.padding(start = 6.dp).semantics { contentDescription = "查看我的资料" }) {
                            Avatar(header.avatarLabel, size = 38)
                        }
                    }
                },
                title = {
                    Column(if (inbox) Modifier.heightIn(min = 48.dp).clickable(role = Role.Button,
                        onClickLabel = "切换会话分类") { filterMenuOpen = true } else Modifier,
                        verticalArrangement = Arrangement.Center) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val title = if (inbox && state.filter != ConversationFilter.ALL) filterLabel(state.filter) else header.title
                            Text(title, Modifier.weight(1f, fill = false), fontWeight = FontWeight.Bold, maxLines = 1,
                                overflow = TextOverflow.Ellipsis)
                            if (inbox) {
                                Icon(Icons.Default.ArrowDropDown, null, Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (inbox) DropdownMenu(filterMenuOpen, { filterMenuOpen = false }) {
                            ConversationFilter.entries.forEach { option ->
                                DropdownMenuItem(text = { Text(filterLabel(option)) }, onClick = {
                                    filterMenuOpen = false
                                    viewModel.selectFilter(option)
                                }, trailingIcon = { if (state.filter == option) Icon(Icons.Default.Check, "当前分类") })
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            HaoChatStatusDot(state.realtimeConnected)
                            Text(" ${header.subtitle}", fontSize = 10.sp, maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                },
                actions = {
                if ("NOTIFICATIONS" in topBarActions) IconButton(viewModel::openNotifications) {
                    BadgedBox(badge = { if (state.notifications.any { it.readAt == null }) Badge() }) {
                        Icon(Icons.Default.Notifications, "通知")
                    }
                }
                if ("CREATE_GROUP" in topBarActions && !compact) {
                    IconButton({ createGroupOpen = true }) {
                        Icon(Icons.Default.GroupAdd, "新建群聊")
                    }
                }
                Box {
                    IconButton({ moreMenuOpen = true }) { Icon(Icons.Default.MoreVert, "更多操作") }
                    DropdownMenu(moreMenuOpen, { moreMenuOpen = false }) {
                        if (inbox) {
                            DropdownMenuItem(text = { Text("企业信息查找") }, leadingIcon = { Icon(Icons.Default.Search, null) },
                                onClick = { moreMenuOpen = false; viewModel.openMessageDiscovery() })
                            if (compact) DropdownMenuItem(text = { Text("新建群聊") },
                                leadingIcon = { Icon(Icons.Default.GroupAdd, null) },
                                onClick = { moreMenuOpen = false; createGroupOpen = true })
                        }
                        DropdownMenuItem(
                            text = { Text("刷新当前数据") },
                            leadingIcon = { Icon(Icons.Default.Refresh, null) },
                            onClick = {
                                moreMenuOpen = false
                                when (state.section) {
                                    HomeSection.WORKBENCH -> viewModel.loadWorkbench()
                                    HomeSection.PROFILE -> viewModel.refreshProfile()
                                    HomeSection.DIRECTORY -> {
                                        viewModel.directoryController.refresh()
                                        viewModel.loadHome()
                                    }
                                    else -> viewModel.loadHome()
                                }
                            },
                        )
                    }
                }
            })
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
            }
        },
        bottomBar = {
            if (navigationMode == HomeNavigationMode.BOTTOM_BAR) {
                FloatingHomeNavigation(state.section, navigationBadges, selectSection)
            }
        },
    ) { padding ->
        Row(Modifier.fillMaxSize().padding(padding)) {
            if (navigationMode == HomeNavigationMode.NAVIGATION_RAIL) {
                HaoChatHomeNavigationRail(state.section, navigationBadges, selectSection)
                VerticalDivider()
            }
            when (state.section) {
                HomeSection.MESSAGES -> ConversationScreen(state, viewModel, Modifier.weight(1f), positions.inbox)
                HomeSection.WORKBENCH -> WorkbenchScreen(state, viewModel, Modifier.weight(1f), positions.workbench)
                HomeSection.DIRECTORY -> DirectoryScreen(state, viewModel, Modifier.weight(1f), positions)
                HomeSection.PROFILE -> ProfileScreen(
                    state, viewModel, themePreference, onThemePreferenceChange, Modifier.weight(1f), positions.profile,
                )
            }
        }
    }
    if (createGroupOpen) {
        DisposableEffect(state.session) {
            viewModel.openGroupCandidates()
            val guard = viewModel.groupCandidatesController.callbackGuard()
            onDispose { if (guard()) viewModel.closeGroupCandidates() }
        }
        CreateGroupDialog(
            directory = eligibleGroupCandidates(state.groupCandidates, setOfNotNull(state.session?.userId)),
            departments = state.departments,
            selectedDepartmentId = state.groupCandidateDepartmentId,
            templates = state.groupTemplates,
            loading = state.groupCandidatesLoading,
            onSelectDepartment = viewModel::loadGroupCandidates,
            onDismiss = { createGroupOpen = false },
            onReview = viewModel.groupCreator::review,
            creating = state.groupCreating,
            issue = state.groupCreateIssue,
            onCreate = viewModel.groupCreator::create,
            candidatesError = state.groupCandidatesError,
            onRetryCandidates = { viewModel.loadGroupCandidates(state.groupCandidateDepartmentId) },
        )
    }
}
