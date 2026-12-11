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
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(state.session?.userId) {
        if (state.session != null) {
            delay(500)
            (context as? MainActivity)?.requestNotificationPermission()
        }
    }
    Box(Modifier.fillMaxSize()) {
        when {
            state.restoringSession -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            state.session == null -> AuthScreen(state, viewModel)
            state.selectedChat != null -> ChatScreen(state, viewModel)
            else -> HomeScreen(state, viewModel, themePreference, onThemePreferenceChange)
        }
        if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
        state.error?.let { error ->
            Snackbar(
                modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                action = { TextButton(onClick = viewModel::dismissError) { Text("知道了") } },
            ) { Text(error) }
        }
        if (state.error == null) state.notice?.let { notice ->
            Snackbar(
                modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                action = { TextButton(onClick = viewModel::dismissNotice) { Text("知道了") } },
            ) { Text(notice) }
        }
        if (state.notificationsOpen) NotificationDialog(state, viewModel)
        if (state.approvalsOpen) ApprovalCenter(state, viewModel)
        if (state.attendanceOpen) AttendanceCenter(state, viewModel)
        if (state.devicesOpen) DeviceCenter(state, viewModel)
        if (state.fileLibraryOpen) FileLibraryCenter(state, viewModel)
        if (state.announcementsOpen) AnnouncementCenter(state, viewModel)
        if (state.messageDiscoveryOpen) MessageDiscoveryScreen(state, viewModel)
        if (state.groupInfoOpen) GroupInfoScreen(state, viewModel)
        state.selectedDirectoryMember?.let { member ->
            DirectoryMemberDialog(
                member = member,
                departments = state.departments,
                directory = state.directory,
                currentUserId = state.session?.userId,
                onDismiss = viewModel::closeDirectoryMember,
                onChat = { viewModel.startDirectoryConversation(member) },
            )
        }
    }
}

@Composable
private fun AuthScreen(state: MainUiState, viewModel: MainViewModel) {
    var tenant by rememberSaveable { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    // Secrets must never enter Android saved-instance state or survive process recreation.
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    val challenge = state.pendingChallenge
    val actionHeight = minimumPrimaryActionHeight(LocalDensity.current.fontScale).dp

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 28.dp, vertical = 24.dp).statusBarsPadding().navigationBarsPadding().imePadding(),
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Forum, null, tint = Color.White, modifier = Modifier.size(32.dp))
        }
        Spacer(Modifier.height(22.dp))
        Text(if (challenge == null) "欢迎使用 HaoChat" else "验证这台设备",
            fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text(
            if (challenge == null) "连接你的企业，继续安全协作"
            else challenge.challenge.channelHint?.let { "验证码已发送至 $it" } ?: "请输入企业管理员提供的验证码",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp, bottom = 28.dp),
        )
        if (challenge == null) {
            OutlinedTextField(tenant, { tenant = it }, Modifier.fillMaxWidth(), label = { Text("企业代码") },
                leadingIcon = { Icon(Icons.Default.Domain, null) }, singleLine = true)
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(username, { username = it }, Modifier.fillMaxWidth(), label = { Text("账号") },
                leadingIcon = { Icon(Icons.Default.Person, null) }, singleLine = true)
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text("密码") },
                leadingIcon = { Icon(Icons.Default.Lock, null) }, visualTransformation = PasswordVisualTransformation(),
                singleLine = true)
            Button({ viewModel.login(tenant, username, password) }, Modifier.fillMaxWidth().padding(top = 22.dp)
                .heightIn(min = actionHeight), enabled = !state.loading) { Text("安全登录") }
        } else {
            OutlinedTextField(code, { code = it.filter(Char::isDigit).take(6) }, Modifier.fillMaxWidth(),
                label = { Text("6 位验证码") }, leadingIcon = { Icon(Icons.Default.VerifiedUser, null) }, singleLine = true)
            challenge.challenge.reviewCode?.let {
                AssistChip(onClick = { code = it }, label = { Text("本地验收码：$it") },
                    leadingIcon = { Icon(Icons.Default.Science, null) })
            }
            Button({ viewModel.verifyChallenge(code) }, Modifier.fillMaxWidth().padding(top = 22.dp)
                .heightIn(min = actionHeight),
                enabled = !state.loading && code.length == 6) { Text("验证并登录") }
            TextButton(viewModel::cancelChallenge, Modifier.align(Alignment.CenterHorizontally)) { Text("返回登录") }
        }
        Text("凭据由 Android 系统密钥加密，仅保存在本机", fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 22.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeScreen(
    state: MainUiState,
    viewModel: MainViewModel,
    themePreference: ThemePreference,
    onThemePreferenceChange: (ThemePreference) -> Unit,
) {
    var createGroupOpen by rememberSaveable { mutableStateOf(false) }
    var moreMenuOpen by remember { mutableStateOf(false) }
    val navigationMode = homeNavigationMode(currentContainerWidthDp())
    val header = homeHeaderPresentation(state.section, state.session, state.identity, state.realtimeConnected)
    val topBarActions = homeTopBarActions(state.section)
    val navigationBadges = remember(state.conversations, state.groups, state.approvalTasks, state.announcements) {
        homeNavigationBadges(state.conversations, state.groups, state.approvalTasks, state.announcements)
    }
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    if (state.section == HomeSection.MESSAGES) {
                        Box(Modifier.padding(start = 12.dp)) { Avatar(header.avatarLabel, size = 40) }
                    }
                },
                title = {
                    Column {
                        Text(header.title, fontWeight = FontWeight.Bold, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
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
                if ("CREATE_GROUP" in topBarActions) {
                    IconButton({ createGroupOpen = true }) {
                        Icon(Icons.Default.GroupAdd, "新建群聊")
                    }
                }
                Box {
                    IconButton({ moreMenuOpen = true }) { Icon(Icons.Default.MoreVert, "更多操作") }
                    DropdownMenu(moreMenuOpen, { moreMenuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("刷新当前数据") },
                            leadingIcon = { Icon(Icons.Default.Refresh, null) },
                            onClick = { moreMenuOpen = false; viewModel.loadHome() },
                        )
                    }
                }
            })
        },
        bottomBar = {
            if (navigationMode == HomeNavigationMode.BOTTOM_BAR) {
                FloatingHomeNavigation(state.section, navigationBadges, viewModel::selectSection)
            }
        },
    ) { padding ->
        Row(Modifier.fillMaxSize().padding(padding)) {
            if (navigationMode == HomeNavigationMode.NAVIGATION_RAIL) {
                HaoChatHomeNavigationRail(state.section, navigationBadges, viewModel::selectSection)
                VerticalDivider()
            }
            when (state.section) {
                HomeSection.MESSAGES -> ConversationScreen(state, viewModel, Modifier.weight(1f))
                HomeSection.WORKBENCH -> WorkbenchScreen(state, viewModel, Modifier.weight(1f))
                HomeSection.DIRECTORY -> DirectoryScreen(state, viewModel, Modifier.weight(1f))
                HomeSection.PROFILE -> ProfileScreen(
                    state, viewModel, themePreference, onThemePreferenceChange, Modifier.weight(1f),
                )
            }
        }
    }
    if (createGroupOpen) {
        LaunchedEffect(Unit) { viewModel.loadGroupCandidates() }
        CreateGroupDialog(
            directory = eligibleGroupCandidates(state.groupCandidates, setOfNotNull(state.session?.userId)),
            departments = state.departments,
            selectedDepartmentId = state.groupCandidateDepartmentId,
            loading = state.groupCandidatesLoading,
            onSelectDepartment = viewModel::loadGroupCandidates,
            onDismiss = { createGroupOpen = false },
            onCreate = { name, ids -> createGroupOpen = false; viewModel.createGroup(name, ids) },
        )
    }
}
