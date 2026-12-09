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

private const val MAX_UPLOAD_BYTES = 10_000_000L
private const val MAX_PREVIEW_BYTES = 10_000_000L
private const val MAX_DOWNLOAD_BYTES = 100_000_000L

@Composable
private fun currentContainerWidthDp(): Int {
    val containerWidthPx = LocalWindowInfo.current.containerSize.width
    return with(LocalDensity.current) { containerWidthPx.toDp().value.toInt() }
}

private data class PendingDownload(val fileId: String, val displayName: String, val mediaType: String)
internal data class BusinessShortcut(val title: String, val hint: String, val badge: String? = null)
internal data class WorkbenchOverview(
    val pendingApprovals: Int,
    val pendingAnnouncements: Int,
    val headline: String,
    val supportingText: String,
    val primaryAction: String,
    val primaryActionLabel: String,
)
internal data class AttendanceCalendarDay(
    val date: String?,
    val dayOfMonth: Int?,
    val statusCode: String?,
    val corrected: Boolean = false,
    val inSelectedMonth: Boolean = true,
)
internal data class NotificationInboxSummary(
    val unread: Int,
    val approval: Int,
    val collaboration: Int,
    val files: Int,
)
internal data class NotificationSection(val title: String, val items: List<AppNotification>)
internal data class ApprovalQueueSummary(val pending: Int, val processed: Int)
internal data class ApprovalTaskSection(val title: String, val tasks: List<ApprovalTask>)
internal data class AnnouncementSummary(val pending: Int, val confirmed: Int)
internal data class AnnouncementSection(val title: String, val items: List<GroupAnnouncement>)
internal data class FileWorkspaceSummary(
    val visibleCount: Int,
    val totalBytes: Long,
    val locationLabel: String,
    val sortLabel: String,
)
internal data class AccountSecuritySummary(
    val riskDevices: Int,
    val activeSessions: Int,
    val currentDeviceName: String?,
    val headline: String,
)
internal data class DeviceSection(val code: String, val title: String, val devices: List<AccountDevice>)
internal data class ChatHeaderSummary(val context: String, val connection: String)
internal data class ApprovalDetailSummary(
    val stepLabel: String,
    val completedTasks: Int,
    val totalTasks: Int,
    val formFields: Int,
    val attachments: Int,
    val traces: Int,
)
internal data class FileVersionSummary(
    val currentVersion: Int?,
    val visibleVersions: Int,
    val originalVersions: Int,
    val restoredVersions: Int,
)
internal data class AttendanceQuickActionSpec(val code: String, val label: String, val primary: Boolean)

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
    val navigationMode = homeNavigationMode(currentContainerWidthDp())
    Scaffold(
        topBar = {
            TopAppBar(title = {
                Column { Text(sectionTitle(state.section), fontWeight = FontWeight.Bold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(
                            if (state.realtimeConnected) Color(0xFF28A76F) else Color(0xFFE6A23C)))
                        Text(if (state.realtimeConnected) " 实时在线" else " 正在恢复连接", fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }, actions = {
                IconButton(viewModel::openNotifications) {
                    BadgedBox(badge = { if (state.notifications.any { it.readAt == null }) Badge() }) {
                        Icon(Icons.Default.Notifications, "通知")
                    }
                }
                if (state.section == HomeSection.MESSAGES) {
                    IconButton({ createGroupOpen = true }) {
                        Icon(Icons.Default.GroupAdd, "新建群聊")
                    }
                    IconButton(viewModel::openMessageDiscovery) {
                        Icon(Icons.AutoMirrored.Filled.ManageSearch, "搜索与收藏")
                    }
                }
                IconButton(viewModel::loadHome) { Icon(Icons.Default.Refresh, "刷新") }
            })
        },
        bottomBar = {
            if (navigationMode == HomeNavigationMode.BOTTOM_BAR) {
                NavigationBar {
                    NavItem(HomeSection.MESSAGES, state.section, Icons.Default.ChatBubble, "消息", viewModel)
                    NavItem(HomeSection.WORKBENCH, state.section, Icons.Default.GridView, "工作台", viewModel)
                    NavItem(HomeSection.DIRECTORY, state.section, Icons.Default.Contacts, "通讯录", viewModel)
                    NavItem(HomeSection.PROFILE, state.section, Icons.Default.AccountCircle, "我的", viewModel)
                }
            }
        },
    ) { padding ->
        Row(Modifier.fillMaxSize().padding(padding)) {
            if (navigationMode == HomeNavigationMode.NAVIGATION_RAIL) {
                NavigationRail {
                    Spacer(Modifier.weight(1f))
                    RailNavItem(HomeSection.MESSAGES, state.section, Icons.Default.ChatBubble, "消息", viewModel)
                    RailNavItem(HomeSection.WORKBENCH, state.section, Icons.Default.GridView, "工作台", viewModel)
                    RailNavItem(HomeSection.DIRECTORY, state.section, Icons.Default.Contacts, "通讯录", viewModel)
                    RailNavItem(HomeSection.PROFILE, state.section, Icons.Default.AccountCircle, "我的", viewModel)
                    Spacer(Modifier.weight(1f))
                }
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NotificationDialog(state: MainUiState, viewModel: MainViewModel) {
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
                TopAppBar(
                    title = { Text("通知中心") },
                    navigationIcon = {
                        IconButton(viewModel::closeNotifications) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回")
                        }
                    },
                    actions = {
                        TextButton(viewModel::markAllNotificationsRead,
                            enabled = notifications.any { it.readAt == null }) { Text("全部已读") }
                        IconButton(viewModel::loadNotifications) { Icon(Icons.Default.Refresh, "刷新通知") }
                    },
                )
            },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Column(Modifier.padding(16.dp)) {
                        Text(if (summary.unread == 0) "通知已全部处理" else "${summary.unread} 条通知待查看",
                            fontSize = 19.sp, fontWeight = FontWeight.Bold)
                        Text(notificationInboxSummaryLabel(summary), fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(top = 5.dp))
                    }
                }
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

@Composable
private fun ConversationScreen(state: MainUiState, viewModel: MainViewModel, modifier: Modifier) {
    var query by rememberSaveable { mutableStateOf("") }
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
    Column(modifier.fillMaxSize()) {
        Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
            Row(Modifier.fillMaxWidth().padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (inbox.unreadMessages == 0L) "消息已全部查看" else "${inbox.unreadMessages} 条未读消息",
                        fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Text("${inbox.unreadConversations} 个未读会话 · ${inbox.pinnedConversations} 个置顶 · " +
                        "${inbox.mutedConversations} 个免打扰",
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
                Icon(Icons.Default.MarkChatUnread, null, tint = MaterialTheme.colorScheme.primary)
            }
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it.take(80) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            label = { Text(searchScope.title) },
            placeholder = { Text("会话名称或最近消息") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = {
                if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Default.Close, "清除搜索") }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(searchScope.description, Modifier.weight(1f), fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(viewModel::openMessageDiscovery, contentPadding = PaddingValues(horizontal = 8.dp)) {
                Icon(Icons.AutoMirrored.Filled.ManageSearch, null, Modifier.size(17.dp))
                Spacer(Modifier.width(4.dp))
                Text("查记录/收藏", fontSize = 11.sp)
            }
        }
        MessageBusinessShortcuts(
            pendingApprovals = actionableApprovalCount(state.approvalTasks),
            pendingAnnouncements = state.announcements.count { !it.confirmedByMe },
            onApprovals = viewModel::openApprovals,
            onAttendance = viewModel::openAttendance,
            onFiles = viewModel::openFileLibrary,
            onAnnouncements = viewModel::openAnnouncements,
        )
        ScrollableTabRow(selectedTabIndex = state.filter.ordinal, edgePadding = 16.dp, divider = {}) {
            ConversationFilter.entries.forEach { filter ->
                val count = filterCounts.getValue(filter)
                Tab(
                    state.filter == filter,
                    { viewModel.selectFilter(filter) },
                    text = { Text("${filterLabel(filter)} $count") },
                )
            }
        }
        if (items.isEmpty()) {
            val empty = conversationEmptyState(state.filter, query.isNotBlank())
            EmptyState(empty.title, empty.description)
        } else LazyColumn(state = conversationListState, contentPadding = PaddingValues(vertical = 8.dp)) {
            val pinnedItems = items.filter(ConversationListItem::pinned)
            val regularItems = items.filterNot(ConversationListItem::pinned)
            if (pinnedItems.isNotEmpty()) {
                item(key = "pinned-heading") { ConversationSectionLabel("置顶会话", pinnedItems.size) }
                conversationRows(pinnedItems, state, viewModel)
            }
            if (regularItems.isNotEmpty()) {
                if (pinnedItems.isNotEmpty()) {
                    item(key = "regular-heading") { ConversationSectionLabel("其他会话", regularItems.size) }
                }
                conversationRows(regularItems, state, viewModel)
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
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        shortcuts.forEachIndexed { index, shortcut ->
            Surface(
                modifier = Modifier.width(104.dp).clickable(onClick = actions[index]),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
            ) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    Icon(icons[index], null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(shortcut.title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                        modifier = Modifier.padding(top = 6.dp))
                    Text(shortcut.badge ?: shortcut.hint, fontSize = 10.sp, maxLines = 1,
                        color = if (shortcut.badge != null) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.conversationRows(
    items: List<ConversationListItem>,
    state: MainUiState,
    viewModel: MainViewModel,
) {
    items(items, key = { "${if (it.group) "g" else "d"}-${it.id}" }) { item ->
                ConversationRow(
                    item = item,
                    onClick = {
                        if (item.group) state.groups.firstOrNull { it.id == item.id }?.let(viewModel::openGroup)
                        else state.conversations.firstOrNull { it.id == item.id }?.let(viewModel::openConversation)
                    },
                    onTogglePinned = {
                        viewModel.updateConversationPreference(item.id, item.group, pinned = !item.pinned)
                    },
                    onToggleMuted = {
                        viewModel.updateConversationPreference(item.id, item.group, muted = !item.muted)
                    },
                )
    }
}

@Composable
private fun ConversationSectionLabel(title: String, count: Int) {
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
    onTogglePinned: () -> Unit,
    onToggleMuted: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val tags = remember(item) { conversationTags(item) }
    val visibleTagLimit = conversationVisibleTagLimit(currentContainerWidthDp())
    ListItem(
        modifier = Modifier
            .semantics { contentDescription = conversationAccessibilityState(item) }
            .clickable(
                role = Role.Button,
                onClickLabel = "打开${item.title}",
                onClick = onClick,
            )
            .padding(horizontal = 2.dp),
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
                Box {
                    IconButton({ menuOpen = true }) {
                        Icon(Icons.Default.MoreVert, "会话操作", Modifier.size(18.dp))
                    }
                    DropdownMenu(menuOpen, { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(if (item.pinned) "取消置顶" else "置顶会话") },
                            onClick = { menuOpen = false; onTogglePinned() },
                            leadingIcon = { Icon(Icons.Default.PushPin, null) },
                        )
                        DropdownMenuItem(
                            text = { Text(if (item.muted) "开启通知" else "消息免打扰") },
                            onClick = { menuOpen = false; onToggleMuted() },
                            leadingIcon = { Icon(
                                if (item.muted) Icons.Default.NotificationsActive else Icons.Default.NotificationsOff,
                                null,
                            ) },
                        )
                    }
                }
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatScreen(state: MainUiState, viewModel: MainViewModel) {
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
    var mentionPickerOpen by remember { mutableStateOf(false) }
    var importantSendConfirmationOpen by remember { mutableStateOf(false) }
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
        topBar = { TopAppBar(
            title = { Column { Row(verticalAlignment = Alignment.CenterVertically) {
                Text(chat.title, fontWeight = FontWeight.SemiBold, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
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
                    Box(Modifier.size(6.dp).clip(CircleShape).background(
                        if (state.realtimeConnected) Color(0xFF28A76F) else Color(0xFFE6A23C)))
                    val visibleContext = chatHeaderContextWithIdentityTag(chat.group, header.context)
                    Text(" ${listOfNotNull(visibleContext, header.connection).joinToString(" · ")}", fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } },
            navigationIcon = { IconButton(viewModel::closeConversation) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") } },
            actions = {},
        ) },
        bottomBar = {
            Surface(shadowElevation = 8.dp) {
                Column(Modifier.navigationBarsPadding().imePadding()) {
                    if (chat.group) {
                        GroupCollaborationQuickActions(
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
                    if (!chat.group) {
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AssistChip(
                                onClick = { if (!fileReading) picker.launch(arrayOf("image/*", "application/pdf", "text/plain")) },
                                enabled = !fileReading,
                                label = { Text(if (fileReading) "读取中" else "文件") },
                                leadingIcon = { Icon(Icons.Default.AttachFile, null, Modifier.size(18.dp)) },
                            )
                            FilterChip(
                                selected = state.composeImportant,
                                onClick = viewModel::toggleComposeImportant,
                                label = { Text(if (state.composeImportant) "重要消息" else "设为重要") },
                                leadingIcon = { Icon(Icons.Default.PriorityHigh, null, Modifier.size(18.dp)) },
                            )
                        }
                    }
                    Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(chat.draft, viewModel::updateConversationDraft, Modifier.weight(1f),
                            placeholder = { Text(if (state.replyingToMessageId == null) "输入消息" else "输入回复") },
                            maxLines = 4, shape = RoundedCornerShape(18.dp),
                            supportingText = { Text(messageDraftCounter(chat.draft)) })
                        IconButton(onClick = {
                            if (state.composeImportant) importantSendConfirmationOpen = true
                            else viewModel.sendMessage(chat.draft)
                        }, enabled = composerSendEnabled(chat.draft, state.messageSending, fileReading)) {
                            Icon(Icons.AutoMirrored.Filled.Send, "发送", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        },
    ) { padding ->
        if (state.messages.isEmpty()) EmptyState("还没有消息", "发出第一条工作消息", Modifier.padding(padding))
        else {
            val dateMarkers = remember(state.messages) { buildMessageDateMarkers(state.messages) }
            Box(Modifier.fillMaxSize().padding(padding)) {
            LazyColumn(Modifier.fillMaxSize(), state = messageListState, reverseLayout = true,
            contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.messages.reversed(), key = { it.id }) { message ->
                val mine = message.senderUserId == state.session?.userId
                val focused = state.messageFocusResolved && message.id == state.focusedMessageId
                Column(Modifier.fillMaxWidth()) {
                    dateMarkers[message.id]?.let { label ->
                        Text(
                            label,
                            modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 6.dp),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
                        verticalAlignment = Alignment.Top) {
                        if (chat.group && !mine) {
                            Avatar(message.senderDisplayName ?: "群成员", size = 38)
                            Spacer(Modifier.width(8.dp))
                        }
                        Surface(color = if (mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = if (mine) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            shape = RoundedCornerShape(16.dp), modifier = Modifier.widthIn(max =
                                messageBubbleMaxWidth(screenWidthDp, chat.group && !mine).dp),
                            border = if (focused) BorderStroke(2.dp, MaterialTheme.colorScheme.tertiary) else null) {
                            Column(Modifier.padding(12.dp)) {
                                if (chat.group && !mine && !message.senderDisplayName.isNullOrBlank()) {
                                    Text(message.senderDisplayName, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary)
                                    Spacer(Modifier.height(4.dp))
                                }
                                if (message.recalledAt != null) Text("消息已撤回")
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
                                        ReplyQuote(state.messages.firstOrNull { it.id == replyId }, mine)
                                    }
                                    Text(message.content)
                                }
                                if (message.recalledAt == null) {
                                    val directActions = directMessageActions(
                                        message, state.session?.userId, state.messageConfirmations[message.id],
                                    )
                                    if (directActions.isNotEmpty()) {
                                        Row(Modifier.fillMaxWidth().padding(top = 6.dp),
                                            horizontalArrangement = Arrangement.End) {
                                            if ("CONFIRM" in directActions) {
                                                TextButton({ viewModel.confirmImportantMessage(message.id) },
                                                    contentPadding = PaddingValues(horizontal = 8.dp)) {
                                                    Icon(Icons.Default.DoneAll, null, Modifier.size(16.dp))
                                                    Text("确认收到", Modifier.padding(start = 4.dp))
                                                }
                                            }
                                            TextButton({ viewModel.replyToMessage(message.id) },
                                                contentPadding = PaddingValues(horizontal = 8.dp)) {
                                                Icon(Icons.AutoMirrored.Filled.Reply, null, Modifier.size(16.dp))
                                                Text("回复", Modifier.padding(start = 4.dp))
                                            }
                                        }
                                    }
                                    MessageCollaborationActions(
                                        message = message,
                                        mine = mine,
                                        favorite = message.id in state.favoriteMessageIds,
                                        confirmation = state.messageConfirmations[message.id],
                                        currentUserId = state.session?.userId,
                                        replyShownDirectly = "REPLY" in directActions,
                                        onToggleFavorite = { viewModel.toggleMessageFavorite(message.id) },
                                        onReply = { viewModel.replyToMessage(message.id) },
                                        onEdit = { editingMessage = message },
                                        onRecall = { recallingMessage = message },
                                        onForward = { forwardingMessage = message },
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
            if (showJumpToLatest) {
                FilledTonalButton(
                    onClick = { scope.launch { messageListState.animateScrollToItem(0) } },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Icon(Icons.Default.ArrowDownward, null, Modifier.size(17.dp))
                    Text("回到最新", Modifier.padding(start = 5.dp))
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

@Composable
private fun GroupCollaborationQuickActions(
    onFile: () -> Unit,
    fileReading: Boolean,
    important: Boolean,
    onImportant: () -> Unit,
    onMention: () -> Unit,
    onSearch: () -> Unit,
    onGroupInfo: () -> Unit,
) {
    val actions = listOf(
        Triple(if (fileReading) "读取中" else "文件", Icons.Default.AttachFile, onFile),
        Triple(if (important) "已重要" else "重要", Icons.Default.PriorityHigh, onImportant),
        Triple("提及", Icons.Default.AlternateEmail, onMention),
        Triple("查找", Icons.Default.Search, onSearch),
        Triple("群详情", Icons.Default.Groups, onGroupInfo),
    )
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        actions.forEach { (label, icon, action) ->
            Surface(
                modifier = Modifier.width(74.dp).heightIn(min = 48.dp).clickable(
                    enabled = label != "读取中",
                    role = Role.Button,
                    onClickLabel = label,
                    onClick = action,
                ),
                shape = RoundedCornerShape(12.dp),
                color = if (label == "已重要") MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Column(
                    Modifier.padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(icon, null, Modifier.size(19.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(label, fontSize = 10.sp, modifier = Modifier.padding(top = 3.dp))
                }
            }
        }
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

@Composable
private fun MentionPickerDialog(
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
                OutlinedTextField(query, { query = it.take(80) }, Modifier.fillMaxWidth(),
                    placeholder = { Text("搜索成员") }, leadingIcon = { Icon(Icons.Default.Search, null) },
                    singleLine = true)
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
private fun MessageCollaborationActions(
    message: ChatMessage,
    mine: Boolean,
    favorite: Boolean,
    confirmation: MessageConfirmation?,
    currentUserId: String?,
    replyShownDirectly: Boolean,
    onToggleFavorite: () -> Unit,
    onReply: () -> Unit,
    onEdit: () -> Unit,
    onRecall: () -> Unit,
    onForward: () -> Unit,
) {
    var menuOpen by remember(message.id) { mutableStateOf(false) }
    val secondary = if (mine) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.78f)
        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
    Row(
        Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        messageStatusLabels(message).forEach { label ->
            Text(label, fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
                color = secondary, modifier = Modifier.padding(end = 8.dp))
        }
        confirmationProgress(confirmation)?.let { progress ->
            Text(progress, fontSize = 10.sp, color = secondary)
        }
        Spacer(Modifier.weight(1f))
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(
                    Icons.Default.MoreVert,
                    messageActionAccessibilityLabel(message, mine),
                    modifier = Modifier.size(17.dp),
                    tint = secondary,
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                if (!replyShownDirectly) {
                    DropdownMenuItem(
                        text = { Text("回复消息") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.Reply, null) },
                        onClick = { menuOpen = false; onReply() },
                    )
                }
                DropdownMenuItem(
                    text = { Text("站内转发") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.Forward, null) },
                    onClick = { menuOpen = false; onForward() },
                )
                DropdownMenuItem(
                    text = { Text(if (favorite) "取消收藏" else "收藏消息") },
                    leadingIcon = {
                        Icon(if (favorite) Icons.Default.BookmarkRemove else Icons.Default.BookmarkAdd, null)
                    },
                    onClick = { menuOpen = false; onToggleFavorite() },
                )
                if (canEditMessage(message, currentUserId)) {
                    DropdownMenuItem(
                        text = { Text("编辑消息") },
                        leadingIcon = { Icon(Icons.Default.Edit, null) },
                        onClick = { menuOpen = false; onEdit() },
                    )
                }
                if (canRecallMessage(message, currentUserId)) {
                    DropdownMenuItem(
                        text = { Text("撤回消息") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.Undo, null) },
                        onClick = { menuOpen = false; onRecall() },
                    )
                }
            }
        }
    }
}

@Composable
private fun ForwardMessageDialog(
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
                    value = query,
                    onValueChange = { query = it.take(80) },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    placeholder = { Text("搜索单聊或群聊") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    singleLine = true,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    conversationTargetFilters().forEach { option ->
                        FilterChip(targetType == option.first, { targetType = option.first },
                            label = { Text(option.second) })
                    }
                }
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    val directTargets = targets.filter { !it.group }
                    val groupTargets = targets.filter { it.group }
                    if (directTargets.isNotEmpty()) item { ConversationSectionLabel("单聊", directTargets.size) }
                    items(directTargets, key = { "forward-d-${it.id}" }) { target ->
                        ListItem(
                            headlineContent = { Text(target.title) },
                            leadingContent = { Avatar(target.title, null) },
                            modifier = Modifier.clickable { onTarget(target.id, false) },
                        )
                    }
                    if (groupTargets.isNotEmpty()) item { ConversationSectionLabel("群聊", groupTargets.size) }
                    items(groupTargets, key = { "forward-g-${it.id}" }) { target ->
                        ListItem(
                            headlineContent = { Text(target.title) },
                            supportingContent = { Text("${target.memberCount ?: 0} 位成员") },
                            leadingContent = { Avatar(target.title, Icons.Default.Groups) },
                            modifier = Modifier.clickable { onTarget(target.id, true) },
                        )
                    }
                    if (directTargets.isEmpty() && groupTargets.isEmpty()) {
                        item { Text("没有匹配的站内会话", Modifier.padding(16.dp)) }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

@Composable
private fun EditMessageDialog(message: ChatMessage, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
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
private fun ReplyQuote(message: ChatMessage?, mine: Boolean) {
    val color = if (mine) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.82f)
        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.82f)
    Surface(
        color = color.copy(alpha = 0.12f),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth().padding(bottom = 7.dp),
    ) {
        Column(Modifier.padding(horizontal = 9.dp, vertical = 6.dp)) {
            Text(message?.senderDisplayName ?: "引用消息", fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold, color = color)
            Text(replyPreview(message), maxLines = 2, overflow = TextOverflow.Ellipsis,
                fontSize = 11.sp, color = color)
        }
    }
}

@Composable
private fun FileMessageCard(file: SecureFile?, onLoad: () -> Unit, onOpen: (String) -> Unit) {
    LaunchedEffect(file) { if (file == null) onLoad() }
    Column(Modifier.widthIn(min = 210.dp, max = 280.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)) {
                Icon(if (file?.mediaType?.startsWith("image/") == true) Icons.Default.Image else Icons.Default.Description,
                    null, Modifier.padding(9.dp), tint = MaterialTheme.colorScheme.primary)
            }
            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                Text(file?.displayName ?: "正在读取受控文件…", fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                file?.let { Text("${secureFileTypeLabel(it.mediaType)} · ${formatBytes(it.sizeBytes)} · 受控访问", fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        file?.let {
            HorizontalDivider(Modifier.padding(top = 10.dp))
            Text(fileMessageAccessLabel(it.previewSupported, it.permissions), fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (it.previewSupported && "PREVIEW" in it.permissions) {
                    Button({ onOpen("PREVIEW") }, contentPadding = PaddingValues(horizontal = 16.dp)) {
                        Text("安全预览")
                    }
                } else if ("DOWNLOAD" in it.permissions) {
                    Button({ onOpen("DOWNLOAD") }, contentPadding = PaddingValues(horizontal = 16.dp)) {
                        Text("另存为")
                    }
                }
                if (it.previewSupported && "PREVIEW" in it.permissions && "DOWNLOAD" in it.permissions) {
                    TextButton({ onOpen("DOWNLOAD") }) { Text("另存为") }
                }
            }
        }
    }
}

private fun queryDisplayName(context: android.content.Context, uri: Uri): String {
    context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) return it.getString(0).take(255)
    }
    return "mobile-upload"
}

private suspend fun previewFile(context: android.content.Context, viewModel: MainViewModel, fileId: String) {
    val directory = java.io.File(context.cacheDir, "controlled-files").apply { mkdirs() }
    directory.listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() > 3_600_000) it.delete() }
    val file = java.io.File(directory, "preview-${UUID.randomUUID()}.bin")
    runCatching {
        val transfer = file.outputStream().use {
            viewModel.writeFileContent(fileId, "PREVIEW", it, MAX_PREVIEW_BYTES)
        }
        val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, transfer.mediaType)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }.onFailure {
        file.delete()
        viewModel.showError(it.message ?: "文件预览失败")
    }
}

private fun readLimited(stream: java.io.InputStream): ByteArray {
    val output = java.io.ByteArrayOutputStream()
    try {
        copyLimited(stream, output, MAX_UPLOAD_BYTES)
    } catch (_: StreamLimitExceededException) {
        throw IllegalArgumentException("文件必须小于 10 MB")
    }
    require(output.size() > 0) { "文件不能为空" }
    return output.toByteArray()
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_048_576 -> "%.1f MB".format(bytes / 1_048_576.0)
    bytes >= 1_024 -> "%.1f KB".format(bytes / 1_024.0)
    else -> "$bytes B"
}

@Composable
private fun DirectoryScreen(state: MainUiState, viewModel: MainViewModel, modifier: Modifier) {
    var query by rememberSaveable { mutableStateOf("") }
    var view by rememberSaveable { mutableStateOf("MEMBERS") }
    val members = remember(state.directory, query) { filterDirectoryMembers(state.directory, query) }
    val scope = remember(state.directory, state.departments, state.directoryDepartmentId) {
        directoryScopeSummary(state.directory, state.departments, state.directoryDepartmentId)
    }
    LaunchedEffect(query, state.directoryDepartmentId) {
        if (view == "MEMBERS") viewModel.searchDirectory(query)
    }
    Column(modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = if (view == "MEMBERS") 0 else 1) {
            Tab(view == "MEMBERS", { view = "MEMBERS" }, text = { Text("成员") })
            Tab(view == "ORGANIZATION", { view = "ORGANIZATION" }, text = { Text("组织") })
        }
        if (view == "ORGANIZATION") {
            Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Column(Modifier.padding(16.dp)) {
                    Text("企业组织", fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Text("${scope.departmentCount} 个可见部门 · 点按部门查看成员",
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
            OrganizationDirectory(
                departments = state.departments,
                selectedId = state.directoryDepartmentId,
                onSelect = { id -> viewModel.selectDirectoryDepartment(id); view = "MEMBERS" },
                modifier = Modifier.weight(1f),
            )
            return@Column
        }
        Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.AccountTree, null, tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.padding(start = 12.dp).weight(1f)) {
                    Text(scope.title, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("${scope.activeMembers} 位在职 · ${scope.disabledMembers} 位停用",
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
                if (state.directoryDepartmentId != null) {
                    TextButton({ viewModel.selectDirectoryDepartment(null) }) { Text("查看全部") }
                }
            }
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it.take(80) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            placeholder = { Text("搜索姓名、账号或工号") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = {
                if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Default.Close, "清除搜索") }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
        )
        if (state.directorySearching) {
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
        }
        if (members.isEmpty()) {
            EmptyState(
                if (state.directory.isEmpty()) "暂无联系人" else "没有匹配的联系人",
                if (state.directory.isEmpty()) "企业通讯录加载后显示在这里" else "请尝试姓名、账号或工号",
            )
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
                item {
                    Text(
                        "组织成员 · ${members.size}",
                        Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                items(members, key = { it.id }) { member ->
                    ListItem(
                        modifier = Modifier.clickable(enabled = member.status == "ACTIVE" &&
                            member.id != state.session?.userId && !state.loading) {
                            viewModel.openDirectoryMember(member)
                        }.padding(horizontal = 4.dp),
                        headlineContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(member.displayName, fontWeight = FontWeight.Medium)
                                if (member.id == state.session?.userId) {
                                    SuggestionChip(
                                        onClick = {},
                                        enabled = false,
                                        label = { Text("我", fontSize = 10.sp) },
                                        modifier = Modifier.padding(start = 8.dp).height(26.dp),
                                    )
                                }
                            }
                        },
                        supportingContent = {
                            val department = directoryMemberDepartmentLabel(member, state.departments)
                            Text(listOfNotNull(member.employeeNo, "@${member.username}", department)
                                .joinToString(" · "), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                        leadingContent = { Avatar(member.displayName) },
                        trailingContent = {
                            if (member.status == "ACTIVE" && member.id != state.session?.userId) {
                                Icon(Icons.Default.ChatBubbleOutline, "发起单聊", tint = MaterialTheme.colorScheme.primary)
                            } else if (member.status != "ACTIVE") {
                                Text("已停用", fontSize = 12.sp, color = MaterialTheme.colorScheme.outline)
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun OrganizationDirectory(
    departments: List<OrganizationDepartment>,
    selectedId: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier,
) {
    val rows = remember(departments) { flattenDepartments(departments) }
    if (rows.isEmpty()) {
        EmptyState("暂无组织架构", "企业部门配置后会显示在这里", modifier)
        return
    }
    LazyColumn(modifier, contentPadding = PaddingValues(vertical = 10.dp)) {
        item {
            Text("按部门浏览", Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
        }
        items(rows, key = { it.department.id }) { row ->
            val childCount = departments.count { it.status == "ACTIVE" && it.parentId == row.department.id }
            ListItem(
                headlineContent = { Text(row.department.name) },
                supportingContent = { Text((if (row.depth == 0) "一级部门" else "${row.depth + 1} 级部门") +
                    if (childCount > 0) " · $childCount 个下级部门" else "") },
                leadingContent = { Icon(Icons.Default.CorporateFare, null) },
                trailingContent = {
                    if (row.department.id == selectedId) AssistChip(onClick = {}, enabled = false,
                        label = { Text("当前") })
                    else Icon(Icons.Default.ChevronRight, "查看部门成员")
                },
                modifier = Modifier.padding(start = (row.depth * 20).dp).clickable { onSelect(row.department.id) },
            )
        }
    }
}

@Composable
private fun DirectoryMemberDialog(
    member: DirectoryMember,
    departments: List<OrganizationDepartment>,
    directory: List<DirectoryMember>,
    currentUserId: String?,
    onDismiss: () -> Unit,
    onChat: () -> Unit,
) {
    val department = directoryMemberDepartmentLabel(member, departments)
    val manager = directoryMemberManagerLabel(member, directory)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("成员资料") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(member.displayName, size = 56)
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(member.displayName, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text("@${member.username}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                HorizontalDivider()
                ProfileValue("工号", member.employeeNo ?: "未设置")
                ProfileValue("主部门", department)
                ProfileValue("直属上级", manager)
                ProfileValue("账号状态", identityStatusLabel(member.status))
                Text("仅展示服务端允许的企业通讯录字段，不显示手机号、邮箱或内部标识。",
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.outline)
            }
        },
        confirmButton = {
            if (member.id != currentUserId && member.status == "ACTIVE") {
                Button(onChat) { Text("发起单聊") }
            }
        },
        dismissButton = { TextButton(onDismiss) { Text("关闭") } },
    )
}

internal data class DepartmentRow(val department: OrganizationDepartment, val depth: Int)

internal fun flattenDepartments(departments: List<OrganizationDepartment>): List<DepartmentRow> {
    val active = departments.filter { it.status == "ACTIVE" }
    val children = active.groupBy { it.parentId }
    val rows = mutableListOf<DepartmentRow>()
    val visited = mutableSetOf<String>()
    fun append(parentId: String?, depth: Int) {
        children[parentId].orEmpty().sortedWith(compareBy<OrganizationDepartment> { it.sortOrder }.thenBy { it.name })
            .forEach { department ->
                if (visited.add(department.id)) {
                    rows += DepartmentRow(department, depth)
                    append(department.id, depth + 1)
                }
            }
    }
    append(null, 0)
    active.filter { it.id !in visited }.sortedWith(compareBy<OrganizationDepartment> { it.sortOrder }.thenBy { it.name })
        .forEach { if (visited.add(it.id)) rows += DepartmentRow(it, 0) }
    return rows
}

internal fun directoryMemberDepartmentLabel(
    member: DirectoryMember,
    departments: List<OrganizationDepartment>,
): String = departments.firstOrNull { it.id == member.primaryDepartmentId }?.name
    ?: if (member.primaryDepartmentId == null) "未设置" else "已设置（当前范围不可见）"

internal fun directoryMemberManagerLabel(
    member: DirectoryMember,
    directory: List<DirectoryMember>,
): String = directory.firstOrNull { it.id == member.managerUserId }?.displayName
    ?: if (member.managerUserId == null) "未设置" else "已设置（当前范围不可见）"

@Composable
private fun WorkbenchScreen(state: MainUiState, viewModel: MainViewModel, modifier: Modifier) {
    val overview = workbenchOverview(
        pendingApprovals = actionableApprovalCount(state.approvalTasks),
        pendingAnnouncements = state.announcements.count { !it.confirmedByMe },
        availableFiles = state.fileLibrary.count { it.status == "AVAILABLE" },
        attendanceLabel = attendanceWorkbenchSubtitle(state.attendanceToday),
        attendanceAvailable = state.attendanceToday != null,
    )
    val primaryAction: () -> Unit = when (overview.primaryAction) {
        "APPROVAL" -> viewModel::openApprovals
        "ANNOUNCEMENT" -> viewModel::openAnnouncements
        "FILE" -> viewModel::openFileLibrary
        else -> viewModel::openAttendance
    }
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(Modifier.clickable(onClick = primaryAction),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Column(Modifier.fillMaxWidth().padding(18.dp)) {
                    Text("今日工作", fontSize = 12.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Text(overview.headline, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 4.dp))
                    Text(overview.supportingText, color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(top = 6.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Text(overview.primaryActionLabel, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary)
                        Icon(Icons.Default.ChevronRight, null, Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
        item { WorkbenchSectionTitle("待处理", "优先处理与你相关的事项") }
        item { Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            WorkCard(
                Icons.Default.Approval,
                "审批",
                approvalWorkbenchSubtitle(actionableApprovalCount(state.approvalTasks), state.approvalInstances.size),
                Modifier.weight(1f),
                emphasis = overview.pendingApprovals > 0,
                onClick = viewModel::openApprovals,
            )
            WorkCard(
                Icons.Default.Campaign,
                "公告",
                announcementWorkbenchSubtitle(state.announcements),
                Modifier.weight(1f),
                emphasis = overview.pendingAnnouncements > 0,
                onClick = viewModel::openAnnouncements,
            )
        } }
        item { WorkbenchSectionTitle("日常协作", "考勤与企业文件") }
        item { Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            WorkCard(
                Icons.Default.CalendarMonth,
                "考勤",
                attendanceWorkbenchSubtitle(state.attendanceToday),
                Modifier.weight(1f),
                onClick = viewModel::openAttendance,
            )
            WorkCard(
                Icons.Default.Folder,
                "安全文件",
                fileLibrarySubtitle(state.fileLibrary),
                Modifier.weight(1f),
                onClick = viewModel::openFileLibrary,
            )
        } }
        item { Text("这里只汇总当前账号有权查看的数据；进入应用后仍由服务端校验具体操作权限。",
            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun WorkbenchSectionTitle(title: String, subtitle: String) {
    Column(Modifier.padding(top = 4.dp)) {
        Text(title, fontWeight = FontWeight.SemiBold)
        Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun WorkCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier,
    emphasis: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    Card(
        modifier.height(110.dp).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        colors = if (emphasis) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
        else CardDefaults.cardColors(),
    ) {
        Column(Modifier.padding(16.dp)) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Text(title, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp))
        Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ApprovalCenter(state: MainUiState, viewModel: MainViewModel) {
    var definitionPickerOpen by remember { mutableStateOf(false) }
    BackHandler(onBack = viewModel::closeApprovals)
    Surface(Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(if (state.selectedApproval == null) "审批中心" else "审批详情") },
                    navigationIcon = {
                        IconButton(viewModel::closeApprovals) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回")
                        }
                    },
                    actions = {
                        if (state.selectedApproval == null) {
                            TextButton({ definitionPickerOpen = true }) { Text("新建申请") }
                            IconButton(viewModel::loadApprovals) { Icon(Icons.Default.Refresh, "刷新审批") }
                        }
                    },
                )
            },
        ) { padding ->
            state.selectedApproval?.let {
                ApprovalDetail(it, state.selectedApprovalTaskId, state.directory, state.session?.userId,
                    viewModel, Modifier.padding(padding))
            } ?: ApprovalLists(state, viewModel, Modifier.padding(padding))
        }
    }
    if (definitionPickerOpen) {
        ApprovalDefinitionPicker(
            definitions = state.approvalDefinitions,
            onDismiss = { definitionPickerOpen = false },
            onSelect = { definitionPickerOpen = false; viewModel.loadApprovalDefinition(it) },
        )
    }
    state.selectedApprovalDefinition?.let { definition ->
        ApprovalSubmissionDialog(
            definition = definition,
            attachments = state.approvalDraftAttachments,
            onDismiss = viewModel::closeApprovalDefinition,
            onUploadAttachment = viewModel::uploadApprovalAttachment,
            onRemoveAttachment = viewModel::removeApprovalDraftAttachment,
            onError = viewModel::showError,
            onSubmit = viewModel::submitApproval,
        )
    }
}

@Composable
private fun ApprovalDefinitionPicker(
    definitions: List<ApprovalDefinitionSummary>,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val visible = remember(definitions, query) { filterApprovalDefinitions(definitions, query) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择审批类型") },
        text = {
            Column {
                OutlinedTextField(query, { query = it.take(100) }, Modifier.fillMaxWidth(),
                    placeholder = { Text("搜索审批类型") }, leadingIcon = { Icon(Icons.Default.Search, null) },
                    singleLine = true)
                LazyColumn(Modifier.heightIn(max = 420.dp).padding(top = 8.dp)) {
                items(visible, key = { it.id }) { definition ->
                    ListItem(
                        headlineContent = { Text(definition.name) },
                        supportingContent = { Text(definition.description.ifBlank { "按企业审批流程提交" }) },
                        trailingContent = { Text("v${definition.currentVersion}", fontSize = 11.sp) },
                        modifier = Modifier.clickable { onSelect(definition.id) },
                    )
                }
                if (visible.isEmpty()) item { Text(if (definitions.isEmpty()) "暂无已发布且可用的审批类型"
                    else "没有匹配的审批类型", Modifier.padding(16.dp)) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

internal fun filterApprovalDefinitions(
    definitions: List<ApprovalDefinitionSummary>,
    query: String,
): List<ApprovalDefinitionSummary> {
    val keyword = query.trim()
    if (keyword.isEmpty()) return definitions
    return definitions.filter { definition ->
        listOfNotNull(definition.name, definition.description, definition.templateCode)
            .any { it.contains(keyword, ignoreCase = true) }
    }
}

@Composable
private fun ApprovalSubmissionDialog(
    definition: ApprovalDefinition,
    attachments: List<SecureFile>,
    onDismiss: () -> Unit,
    onUploadAttachment: (String, String, ByteArray) -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onError: (String) -> Unit,
    onSubmit: (String, Map<String, String>) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by remember(definition.id) { mutableStateOf("") }
    var values by remember(definition.id) { mutableStateOf(emptyMap<String, String>()) }
    val unsupported = definition.fields.any { it.type !in setOf("TEXT", "NUMBER", "DATE", "SELECT") }
    val attachmentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        val type = context.contentResolver.getType(uri) ?: "application/octet-stream"
                        val name = queryDisplayName(context, uri)
                        val bytes = context.contentResolver.openInputStream(uri)?.use(::readLimited)
                            ?: error("无法读取所选文件")
                        Triple(name, type, bytes)
                    }
                }.onSuccess { (name, type, bytes) -> onUploadAttachment(name, type, bytes) }
                    .onFailure { onError(it.message ?: "无法读取所选文件") }
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(definition.name) },
        text = {
            LazyColumn(Modifier.heightIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (definition.description.isNotBlank()) item {
                    Text(definition.description, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                item {
                    OutlinedTextField(title, { title = it.take(200) }, Modifier.fillMaxWidth(),
                        label = { Text("申请标题 *") }, singleLine = true,
                        supportingText = { Text("${title.length}/200") })
                }
                items(definition.fields, key = { it.key }) { field ->
                    ApprovalFieldInput(field, values[field.key].orEmpty()) { value ->
                        values = values + (field.key to value)
                    }
                }
                if (unsupported) item {
                    Text("该审批包含当前客户端暂不支持的字段，请使用 Web 入口提交。",
                        color = MaterialTheme.colorScheme.error)
                }
                item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("审批附件 ${attachments.size}/10", fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f))
                        TextButton(
                            onClick = { attachmentLauncher.launch(arrayOf("*/*")) },
                            enabled = canAddApprovalAttachment(attachments.size),
                        ) { Text("添加文件") }
                    }
                    Text("文件先进入安全文件库；提交后仅向当前审批参与者授予预览权限。",
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                items(attachments, key = { it.id }) { file ->
                    ListItem(
                        headlineContent = { Text(file.displayName, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(formatBytes(file.sizeBytes)) },
                        leadingContent = { Icon(fileMediaIcon(file.mediaType), null) },
                        trailingContent = {
                            IconButton({ onRemoveAttachment(file.id) }) { Icon(Icons.Default.Close, "移除附件") }
                        },
                    )
                }
            }
        },
        confirmButton = {
            Button({ onSubmit(title, values) }, enabled = title.isNotBlank() && !unsupported) { Text("提交申请") }
        },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

internal fun canAddApprovalAttachment(count: Int): Boolean = count in 0..9

@Composable
private fun ApprovalFieldInput(field: ApprovalFormField, value: String, onValue: (String) -> Unit) {
    if (field.type == "SELECT") {
        var expanded by remember(field.key) { mutableStateOf(false) }
        Column {
            Text("${field.label}${if (field.required) " *" else ""}", fontSize = 12.sp)
            Box {
                OutlinedButton({ expanded = true }, Modifier.fillMaxWidth()) {
                    Text(value.ifBlank { "请选择" }, Modifier.weight(1f))
                    Icon(Icons.Default.ArrowDropDown, null)
                }
                DropdownMenu(expanded, { expanded = false }) {
                    field.options.forEach { option ->
                        DropdownMenuItem(text = { Text(option) }, onClick = { expanded = false; onValue(option) })
                    }
                }
            }
        }
    } else {
        OutlinedTextField(
            value = value,
            onValueChange = { onValue(it.take(2000)) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("${field.label}${if (field.required) " *" else ""}") },
            placeholder = { Text(approvalFieldHint(field.type)) },
            minLines = if (field.type == "TEXT") 2 else 1,
            maxLines = if (field.type == "TEXT") 5 else 1,
            singleLine = field.type != "TEXT",
        )
    }
}

internal fun approvalFieldHint(type: String): String = when (type) {
    "NUMBER" -> "请输入数字"
    "DATE" -> "请输入日期，例如 2026-12-06"
    "TEXT" -> "请输入内容"
    else -> type
}

@Composable
private fun ApprovalLists(state: MainUiState, viewModel: MainViewModel, modifier: Modifier) {
    var query by rememberSaveable(state.approvalView) { mutableStateOf("") }
    var status by rememberSaveable(state.approvalView) { mutableStateOf("ALL") }
    Column(modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = state.approvalView.ordinal) {
            Tab(
                selected = state.approvalView == ApprovalView.TASKS,
                onClick = { viewModel.selectApprovalView(ApprovalView.TASKS) },
                text = { Text("待我审批 ${state.approvalTasks.count { it.status == "PENDING" }}") },
            )
            Tab(
                selected = state.approvalView == ApprovalView.MINE,
                onClick = { viewModel.selectApprovalView(ApprovalView.MINE) },
                text = { Text("我的申请 ${state.approvalInstances.size}") },
            )
            Tab(
                selected = state.approvalView == ApprovalView.WATCHING,
                onClick = { viewModel.selectApprovalView(ApprovalView.WATCHING) },
                text = { Text("我关注 ${state.watchingApprovalInstances.size}") },
            )
        }
        if (state.approvalView == ApprovalView.TASKS) {
            val summary = approvalQueueSummary(state.approvalTasks)
            Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (summary.pending == 0) "待办已处理完" else "${summary.pending} 项等待处理",
                            fontSize = 19.sp, fontWeight = FontWeight.Bold)
                        Text("请先进入详情核对内容、附件和流程",
                            fontSize = 11.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    AssistChip(onClick = {}, enabled = false, label = { Text("已处理 ${summary.processed}") })
                }
            }
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it.take(100) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            label = { Text("搜索审批") },
            placeholder = { Text("标题、申请人、类型或节点") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            singleLine = true,
        )
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            approvalStatusFilters().forEach { option ->
                FilterChip(
                    selected = status == option.first,
                    onClick = { status = option.first },
                    label = { Text(option.second) },
                )
            }
        }
        when (state.approvalView) {
            ApprovalView.TASKS -> ApprovalTaskList(
                filterApprovalTasks(state.approvalTasks, query, status), viewModel, Modifier.weight(1f),
                filtered = query.isNotBlank() || status != "ALL",
            )
            ApprovalView.MINE -> ApprovalInstanceList(
                filterApprovalInstances(state.approvalInstances, query, status), viewModel, Modifier.weight(1f),
                filtered = query.isNotBlank() || status != "ALL",
            )
            ApprovalView.WATCHING -> ApprovalInstanceList(
                filterApprovalInstances(state.watchingApprovalInstances, query, status), viewModel,
                Modifier.weight(1f), emptyTitle = "暂无关注审批",
                emptyDescription = "流程中抄送给你的审批会显示在这里",
                filtered = query.isNotBlank() || status != "ALL",
            )
        }
        Text(
            "审批操作涉及业务状态变更，请在详情核对申请内容、附件和流程节点后处理。",
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Composable
private fun ApprovalTaskList(
    tasks: List<ApprovalTask>,
    viewModel: MainViewModel,
    modifier: Modifier,
    filtered: Boolean = false,
) {
    if (tasks.isEmpty()) {
        EmptyState(if (filtered) "未找到审批" else "暂无待办",
            if (filtered) "请调整关键词或状态" else "需要你处理的审批会显示在这里", modifier)
        return
    }
    LazyColumn(modifier, contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        approvalTaskSections(tasks).forEach { section ->
            item(key = "task-section-${section.title}") {
                Text("${section.title} · ${section.tasks.size}", fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp))
            }
            items(section.tasks, key = { it.id }) { task ->
                ApprovalCard(
                    title = task.title,
                    subtitle = "${task.applicantName} · ${task.stepName}",
                    status = task.status,
                    timestamp = task.createdAt,
                    onClick = { viewModel.openApproval(task.instanceId, task.id) },
                )
            }
        }
    }
}

@Composable
private fun ApprovalInstanceList(
    instances: List<ApprovalSummary>,
    viewModel: MainViewModel,
    modifier: Modifier,
    filtered: Boolean = false,
) {
    ApprovalInstanceList(instances, viewModel, modifier, "暂无申请", "你提交的审批会显示在这里", filtered)
}

@Composable
private fun ApprovalInstanceList(
    instances: List<ApprovalSummary>,
    viewModel: MainViewModel,
    modifier: Modifier,
    emptyTitle: String,
    emptyDescription: String,
    filtered: Boolean = false,
) {
    if (instances.isEmpty()) {
        EmptyState(if (filtered) "未找到审批" else emptyTitle,
            if (filtered) "请调整关键词或状态" else emptyDescription, modifier)
        return
    }
    LazyColumn(modifier, contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(instances, key = { it.id }) { instance ->
            ApprovalCard(
                title = instance.title,
                subtitle = instance.definitionName,
                status = instance.status,
                timestamp = instance.submittedAt,
                onClick = { viewModel.openApproval(instance.id) },
            )
        }
    }
}

internal fun approvalStatusFilters(): List<Pair<String, String>> = listOf(
    "ALL" to "全部", "PENDING" to "审批中", "APPROVED" to "已通过",
    "REJECTED" to "已拒绝", "CANCELLED" to "已取消",
)

internal fun filterApprovalTasks(
    tasks: List<ApprovalTask>,
    query: String,
    status: String,
): List<ApprovalTask> {
    val keyword = query.trim()
    return tasks.filter { task ->
        (status == "ALL" || task.status == status) &&
            (keyword.isEmpty() || listOf(task.title, task.applicantName, task.stepName)
                .any { it.contains(keyword, ignoreCase = true) })
    }
}

internal fun approvalQueueSummary(tasks: List<ApprovalTask>): ApprovalQueueSummary = ApprovalQueueSummary(
    pending = tasks.count { it.status == "PENDING" },
    processed = tasks.count { it.status != "PENDING" },
)

internal fun approvalTaskSections(tasks: List<ApprovalTask>): List<ApprovalTaskSection> = listOfNotNull(
    tasks.filter { it.status == "PENDING" }.takeIf { it.isNotEmpty() }
        ?.let { ApprovalTaskSection("待处理", it.sortedByDescending(ApprovalTask::createdAt)) },
    tasks.filter { it.status != "PENDING" }.takeIf { it.isNotEmpty() }
        ?.let { ApprovalTaskSection("已处理", it.sortedByDescending(ApprovalTask::createdAt)) },
)

internal fun filterApprovalInstances(
    instances: List<ApprovalSummary>,
    query: String,
    status: String,
): List<ApprovalSummary> {
    val keyword = query.trim()
    return instances.filter { instance ->
        (status == "ALL" || instance.status == status) &&
            (keyword.isEmpty() || listOf(instance.title, instance.applicantName, instance.definitionName)
                .any { it.contains(keyword, ignoreCase = true) })
    }
}

@Composable
private fun ApprovalCard(
    title: String,
    subtitle: String,
    status: String,
    timestamp: String,
    onClick: () -> Unit,
) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 2,
                    overflow = TextOverflow.Ellipsis)
                AssistChip(onClick = {}, enabled = false, label = { Text(approvalStatusLabel(status)) })
            }
            Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(formatApprovalTime(timestamp), fontSize = 11.sp, color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun ApprovalDetail(
    instance: ApprovalInstance,
    taskId: String?,
    directory: List<DirectoryMember>,
    currentUserId: String?,
    viewModel: MainViewModel,
    modifier: Modifier,
) {
    var action by remember(instance.id, taskId) { mutableStateOf<String?>(null) }
    val summary = remember(instance) { approvalDetailSummary(instance) }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(instance.title, fontSize = 21.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f))
                        AssistChip(onClick = {}, enabled = false,
                            label = { Text(approvalStatusLabel(instance.status)) })
                    }
                    Text(instance.definitionName, color = MaterialTheme.colorScheme.primary)
                    Text("申请人：${instance.applicantName}", modifier = Modifier.padding(top = 12.dp))
                    Text("提交时间：${formatApprovalTime(instance.submittedAt)}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    HorizontalDivider(Modifier.padding(vertical = 12.dp))
                    Text(summary.stepLabel, fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary)
                    Text("已完成 ${summary.completedTasks}/${summary.totalTasks} 个节点 · " +
                        "表单 ${summary.formFields} 项 · 附件 ${summary.attachments} 个 · 轨迹 ${summary.traces} 条",
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (instance.formFields.isNotEmpty()) {
            item { DetailSectionHeader("申请内容", "只展示当前账号有权查看的表单字段") }
            items(instance.formFields) { (key, value) ->
                ListItem(headlineContent = { Text(value) }, supportingContent = { Text(key) })
            }
        }
        if (instance.attachments.isNotEmpty()) {
            item { DetailSectionHeader("审批附件", "附件访问受独立文件权限控制") }
            items(instance.attachments, key = { it.fileId }) { file ->
                Card(Modifier.fillMaxWidth().clickable { viewModel.openApprovalAttachment(file) }) {
                    ListItem(
                        headlineContent = { Text(file.displayName, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text("${formatBytes(file.sizeBytes)} · 受控访问") },
                        leadingContent = { Icon(fileMediaIcon(file.mediaType), null) },
                        trailingContent = { Icon(Icons.Default.ChevronRight, "查看审批附件") },
                    )
                }
            }
        }
        if (instance.tasks.isNotEmpty()) {
            item { DetailSectionHeader("流程节点", "按服务端流程顺序展示") }
            items(instance.tasks, key = { it.id }) { task ->
                ListItem(
                    headlineContent = {
                        Text("${task.stepIndex + 1}. ${task.stepName} · ${task.assigneeName}")
                    },
                    supportingContent = {
                        Text(approvalTaskDescription(task))
                    },
                    leadingContent = { Icon(Icons.Default.AccountTree, null) },
                    trailingContent = {
                        AssistChip(onClick = {}, enabled = false,
                            label = { Text(approvalTaskStatusLabel(task.status, task.decision)) })
                    },
                )
            }
        }
        item { DetailSectionHeader("审批轨迹", "操作记录不可由移动端修改") }
        if (instance.traces.isEmpty()) {
            item { Text("暂无审批操作记录", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            items(instance.traces) { trace ->
                ListItem(
                    headlineContent = { Text(approvalActionLabel(trace.action)) },
                    supportingContent = {
                        Text(listOfNotNull(trace.actorName, trace.opinion?.takeIf(String::isNotBlank),
                            formatApprovalTime(trace.createdAt)).joinToString(" · "))
                    },
                    leadingContent = { Icon(Icons.Default.History, null) },
                )
            }
        }
        if (taskId != null && instance.status == "PENDING") {
            item { DetailSectionHeader("处理此审批", "请先核对申请内容、受控附件、流程节点和完整轨迹") }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton({ action = "REJECT" }, Modifier.weight(1f)) { Text("拒绝") }
                    Button({ action = "APPROVE" }, Modifier.weight(1f)) { Text("同意") }
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton({ action = "TRANSFER" }, Modifier.weight(1f)) { Text("转交") }
                    TextButton({ action = "RETURN" }, Modifier.weight(1f)) { Text("退回") }
                    TextButton({ action = "COUNTERSIGN" }, Modifier.weight(1f)) { Text("加签") }
                }
            }
        } else if (taskId == null && instance.status == "PENDING" && instance.applicantUserId == currentUserId) {
            item { DetailSectionHeader("申请操作", "撤回和催办都会改变流程或通知处理人并留下审计记录") }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton({ action = "WITHDRAW" }, Modifier.weight(1f)) { Text("撤回申请") }
                    Button({ action = "REMIND" }, Modifier.weight(1f)) { Text("催办") }
                }
            }
        }
    }
    action?.let { selected ->
        when (selected) {
            "APPROVE", "REJECT" -> ApprovalDecisionDialog(
                decision = selected,
                onDismiss = { action = null },
                onConfirm = { opinion -> action = null; viewModel.decideApproval(selected, opinion) },
            )
            "WITHDRAW" -> ApprovalWithdrawDialog(
                onDismiss = { action = null },
                onConfirm = { reason -> action = null; viewModel.withdrawApproval(reason) },
            )
            "REMIND" -> AlertDialog(
                onDismissRequest = { action = null },
                title = { Text("发送催办提醒？") },
                text = { Text("将通知当前审批处理人。请避免频繁催办，操作会被记录。") },
                confirmButton = { Button({ action = null; viewModel.remindApproval() }) { Text("确认催办") } },
                dismissButton = { TextButton({ action = null }) { Text("取消") } },
            )
            "TRANSFER", "COUNTERSIGN" -> ApprovalAssigneeDialog(
                mode = selected,
                candidates = directory.filter { it.id != currentUserId && it.status == "ACTIVE" },
                onDismiss = { action = null },
                onConfirm = { userId, reason ->
                    action = null
                    if (selected == "TRANSFER") viewModel.transferApproval(userId, reason)
                    else viewModel.countersignApproval(userId, reason)
                },
            )
            "RETURN" -> ApprovalReturnDialog(
                onDismiss = { action = null },
                onConfirm = { reason -> action = null; viewModel.returnApproval(reason) },
            )
        }
    }
}

@Composable
private fun DetailSectionHeader(title: String, subtitle: String) {
    Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp))
    }
}

internal fun approvalTaskDescription(task: ApprovalTaskDetail): String {
    val mode = when (task.mode) {
        "SINGLE" -> "单人审批"
        "ANY" -> "或签"
        "ALL" -> "会签"
        else -> task.mode
    }
    return listOfNotNull(
        mode,
        "第 ${task.roundNo} 轮",
        task.opinion?.takeIf(String::isNotBlank),
        formatApprovalTime(task.decidedAt ?: task.createdAt),
    ).joinToString(" · ")
}

internal fun approvalDetailSummary(instance: ApprovalInstance): ApprovalDetailSummary {
    val total = instance.tasks.size
    val currentIndex = instance.currentStep.coerceAtLeast(0)
    val currentName = instance.tasks.firstOrNull { it.stepIndex == currentIndex }?.stepName
        ?: instance.tasks.firstOrNull { it.status == "PENDING" }?.stepName
    val stepLabel = when {
        total == 0 -> "暂无可见流程节点"
        instance.status == "PENDING" -> "当前节点：${currentName ?: "第 ${currentIndex + 1} 步"}"
        else -> "流程${approvalStatusLabel(instance.status)}"
    }
    return ApprovalDetailSummary(
        stepLabel = stepLabel,
        completedTasks = instance.tasks.count { it.status != "PENDING" },
        totalTasks = total,
        formFields = instance.formFields.size,
        attachments = instance.attachments.size,
        traces = instance.traces.size,
    )
}

internal fun approvalTaskStatusLabel(status: String, decision: String?): String = when (decision ?: status) {
    "APPROVE", "APPROVED" -> "已同意"
    "REJECT", "REJECTED" -> "已拒绝"
    "PENDING" -> "待处理"
    "CANCELLED" -> "已取消"
    else -> decision ?: status
}

@Composable
private fun ApprovalAssigneeDialog(
    mode: String,
    candidates: List<DirectoryMember>,
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var reason by remember { mutableStateOf("") }
    val visible = remember(candidates, query) {
        filterApprovalCandidates(candidates, query)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (mode == "TRANSFER") "转交审批待办" else "添加加签处理人") },
        text = {
            Column {
                OutlinedTextField(query, { query = it.take(80) }, Modifier.fillMaxWidth(),
                    placeholder = { Text("搜索同事") }, leadingIcon = { Icon(Icons.Default.Search, null) },
                    singleLine = true)
                LazyColumn(Modifier.heightIn(max = 220.dp)) {
                    items(visible, key = { it.id }) { member ->
                        ListItem(
                            headlineContent = { Text(member.displayName) },
                            supportingContent = { Text(member.username) },
                            leadingContent = {
                                RadioButton(selected = selectedId == member.id, onClick = { selectedId = member.id })
                            },
                            modifier = Modifier.clickable { selectedId = member.id },
                        )
                    }
                    if (visible.isEmpty()) item { Text("没有匹配的在职同事", Modifier.padding(16.dp)) }
                }
                OutlinedTextField(reason, { reason = it.take(1000) }, Modifier.fillMaxWidth(),
                    label = { Text(if (mode == "TRANSFER") "转交原因" else "加签原因") },
                    minLines = 2, maxLines = 5, supportingText = { Text("${reason.length}/1000") })
            }
        },
        confirmButton = {
            Button({ onConfirm(selectedId!!, reason) }, enabled = selectedId != null && reason.isNotBlank()) {
                Text(if (mode == "TRANSFER") "确认转交" else "确认加签")
            }
        },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

@Composable
private fun ApprovalReturnDialog(onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("退回到上一步？") },
        text = {
            Column {
                Text("只在流程存在已完成的上一步时允许退回。退回会重新生成处理任务并记录审计。")
                OutlinedTextField(reason, { reason = it.take(1000) }, Modifier.fillMaxWidth().padding(top = 12.dp),
                    label = { Text("退回原因") }, minLines = 3, maxLines = 6,
                    supportingText = { Text("${reason.length}/1000") })
            }
        },
        confirmButton = {
            Button({ onConfirm(reason) }, enabled = reason.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) {
                Text("确认退回")
            }
        },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

@Composable
private fun ApprovalDecisionDialog(
    decision: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var opinion by remember { mutableStateOf("") }
    val approve = decision == "APPROVE"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (approve) "确认同意审批？" else "确认拒绝审批？") },
        text = {
            Column {
                Text(if (approve) "同意后审批将进入下一节点或完成。" else "拒绝后本次审批将结束，请确认业务影响。")
                OutlinedTextField(opinion, { opinion = it.take(1000) }, Modifier.fillMaxWidth().padding(top = 12.dp),
                    label = { Text("审批意见") }, minLines = 3, maxLines = 7,
                    supportingText = { Text("${opinion.length}/1000") })
            }
        },
        confirmButton = {
            Button({ onConfirm(opinion) }, enabled = opinion.isNotBlank(),
                colors = if (approve) ButtonDefaults.buttonColors()
                    else ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) {
                Text(if (approve) "确认同意" else "确认拒绝")
            }
        },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

@Composable
private fun ApprovalWithdrawDialog(onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("确认撤回申请？") },
        text = {
            Column {
                Text("撤回后当前审批将终止，操作不可在客户端撤销。")
                OutlinedTextField(reason, { reason = it.take(1000) }, Modifier.fillMaxWidth().padding(top = 12.dp),
                    label = { Text("撤回原因") }, minLines = 3, maxLines = 7,
                    supportingText = { Text("${reason.length}/1000") })
            }
        },
        confirmButton = {
            Button({ onConfirm(reason) }, enabled = reason.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) {
                Text("确认撤回")
            }
        },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

internal fun approvalWorkbenchSubtitle(pendingTasks: Int, mine: Int): String = when {
    pendingTasks > 0 -> "$pendingTasks 项待处理"
    mine > 0 -> "$mine 项我的申请"
    else -> "待办与申请"
}

internal fun messageBusinessShortcuts(
    pendingApprovals: Int,
    pendingAnnouncements: Int,
): List<BusinessShortcut> = listOf(
    BusinessShortcut("审批", "查看待办", pendingApprovals.takeIf { it > 0 }?.let { "$it 项待办" }),
    BusinessShortcut("考勤", "今日安排"),
    BusinessShortcut("文件", "安全访问"),
    BusinessShortcut("公告", "群内通知", pendingAnnouncements.takeIf { it > 0 }?.let { "$it 条待确认" }),
)

internal fun workbenchOverview(
    pendingApprovals: Int,
    pendingAnnouncements: Int,
    availableFiles: Int,
    attendanceLabel: String,
    attendanceAvailable: Boolean = true,
): WorkbenchOverview {
    val approvals = pendingApprovals.coerceAtLeast(0)
    val announcements = pendingAnnouncements.coerceAtLeast(0)
    val pending = approvals + announcements
    val headline = if (pending == 0) "当前没有待处理事项" else "$pending 项事项待处理"
    val supporting = listOf(
        "考勤：$attendanceLabel",
        if (availableFiles > 0) "$availableFiles 个可用文件" else "暂无可用文件",
    ).joinToString(" · ")
    val action = when {
        approvals > 0 -> "APPROVAL" to "处理审批"
        announcements > 0 -> "ANNOUNCEMENT" to "确认公告"
        attendanceAvailable -> "ATTENDANCE" to "查看今日考勤"
        availableFiles > 0 -> "FILE" to "查看安全文件"
        else -> "ATTENDANCE" to "打开考勤"
    }
    return WorkbenchOverview(approvals, announcements, headline, supporting, action.first, action.second)
}

internal fun actionableApprovalCount(tasks: List<ApprovalTask>): Int = tasks.count { it.status == "PENDING" }

internal fun approvalStatusLabel(status: String): String = when (status) {
    "PENDING" -> "审批中"
    "APPROVED" -> "已通过"
    "REJECTED" -> "已拒绝"
    "WITHDRAWN" -> "已撤回"
    "CANCELLED" -> "已取消"
    else -> status
}

internal fun approvalActionLabel(action: String): String = when (action) {
    "SUBMITTED" -> "提交申请"
    "APPROVED" -> "审批通过"
    "REJECTED" -> "审批拒绝"
    "WITHDRAWN" -> "撤回申请"
    "TRANSFERRED" -> "转交审批"
    "RETURNED" -> "退回上一节点"
    "COUNTERSIGNED" -> "邀请会签"
    "REMINDER_SENT" -> "催办提醒"
    else -> action
}

private fun formatApprovalTime(raw: String): String = runCatching {
    DateTimeFormatter.ofPattern("M月d日 HH:mm").format(Instant.parse(raw).atZone(ZoneId.systemDefault()))
}.getOrDefault(raw)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AttendanceCenter(state: MainUiState, viewModel: MainViewModel) {
    var application by remember { mutableStateOf<String?>(null) }
    var correctionDate by remember { mutableStateOf("") }
    var cancelLeave by remember { mutableStateOf<LeaveRequestSummary?>(null) }
    BackHandler(onBack = viewModel::closeAttendance)
    Surface(Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("考勤") },
                    navigationIcon = {
                        IconButton(viewModel::closeAttendance) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回")
                        }
                    },
                    actions = {
                        IconButton(viewModel::loadAttendance) { Icon(Icons.Default.Refresh, "刷新考勤") }
                    },
                )
            },
            bottomBar = {
                AttendanceQuickActions(
                    onLeave = { application = "LEAVE" },
                    onCorrection = { correctionDate = ""; application = "CORRECTION" },
                    onClock = { application = "CLOCK" },
                )
            },
        ) { padding ->
            AttendanceOverview(
                state = state,
                onCancelLeave = { cancelLeave = it },
                onPreviousMonth = { viewModel.changeAttendanceMonth(-1) },
                onNextMonth = { viewModel.changeAttendanceMonth(1) },
                onCurrentMonth = viewModel::returnToCurrentAttendanceMonth,
                onCorrectResult = { date -> correctionDate = date; application = "CORRECTION" },
                onOpenApproval = viewModel::openAttendanceApproval,
                modifier = Modifier.padding(padding),
            )
        }
    }
    when (application) {
        "LEAVE" -> LeaveApplicationDialog(
            leaveTypes = state.leaveTypes,
            balances = state.leaveBalances,
            definitions = state.approvalDefinitions.filter { it.templateCode == "LEAVE" },
            onDismiss = { application = null },
            onSubmit = { typeId, start, end, unit, minutes, reason, definitionId ->
                application = null
                viewModel.applyLeave(typeId, start, end, unit, minutes, reason, definitionId)
            },
        )
        "CORRECTION" -> AttendanceCorrectionDialog(
            policy = state.attendanceRequestPolicy,
            definitions = state.approvalDefinitions.filter { it.templateCode == "CLOCK_CORRECTION" },
            initialDate = correctionDate,
            onDismiss = { application = null },
            onSubmit = { date, type, status, reason, definitionId ->
                application = null
                viewModel.applyAttendanceCorrection(date, type, status, reason, definitionId)
            },
        )
        "CLOCK" -> AttendanceClockDialog(
            onDismiss = { application = null },
            onError = viewModel::showError,
            onSubmit = { input ->
                application = null
                viewModel.clockAttendance(
                    input.clockType, input.method, input.wifiIdentifier, input.latitude, input.longitude,
                    input.locationLabel, input.note, input.privacyAcknowledged,
                )
            },
        )
    }
    cancelLeave?.let { request ->
        LeaveCancellationDialog(
            request = request,
            onDismiss = { cancelLeave = null },
            onConfirm = { reason -> cancelLeave = null; viewModel.cancelApprovedLeave(request.id, reason) },
        )
    }
}

@Composable
private fun AttendanceQuickActions(onLeave: () -> Unit, onCorrection: () -> Unit, onClock: () -> Unit) {
    val specs = attendanceQuickActionSpecs()
    val actions = listOf(onLeave, onCorrection, onClock)
    val icons = listOf(Icons.Default.EventAvailable, Icons.AutoMirrored.Filled.Rule, Icons.Default.Fingerprint)
    val actionHeight = minimumPrimaryActionHeight(LocalDensity.current.fontScale).dp
    Surface(shadowElevation = 8.dp) {
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            specs.forEachIndexed { index, spec ->
                val content: @Composable RowScope.() -> Unit = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(icons[index], null, Modifier.size(20.dp))
                        Text(spec.label, fontSize = 11.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
                if (spec.primary) Button(actions[index], Modifier.weight(1f).heightIn(min = actionHeight), content = content)
                else OutlinedButton(actions[index], Modifier.weight(1f).heightIn(min = actionHeight), content = content)
            }
        }
    }
}

@Composable
private fun AttendanceOverview(
    state: MainUiState,
    onCancelLeave: (LeaveRequestSummary) -> Unit,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onCurrentMonth: () -> Unit,
    onCorrectResult: (String) -> Unit,
    onOpenApproval: (String) -> Unit,
    modifier: Modifier,
) {
    var resultFilter by remember(state.attendanceMonth) { mutableStateOf("ALL") }
    var leaveFilter by remember { mutableStateOf("ALL") }
    var correctionFilter by remember { mutableStateOf("ALL") }
    var selectedDate by rememberSaveable(state.attendanceMonth) { mutableStateOf<String?>(null) }
    var calendarExpanded by rememberSaveable(state.attendanceMonth) { mutableStateOf(true) }
    val visibleResults = remember(state.attendanceResults, resultFilter) {
        filterAttendanceResults(state.attendanceResults, resultFilter)
    }
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onPreviousMonth) { Icon(Icons.Default.ChevronLeft, "上个月") }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(attendanceMonthLabel(state.attendanceMonth), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text("本人考勤结果", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onNextMonth, enabled = state.attendanceMonth != java.time.YearMonth.now().toString()) {
                        Icon(Icons.Default.ChevronRight, "下个月")
                    }
                }
                if (state.attendanceMonth != java.time.YearMonth.now().toString()) {
                    TextButton(onCurrentMonth) { Text("回到本月") }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column {
                    Row(
                        Modifier.fillMaxWidth()
                            .semantics {
                                role = Role.Button
                                contentDescription = attendanceCalendarExpansionState(calendarExpanded)
                            }
                            .clickable(
                                role = Role.Button,
                                onClickLabel = if (calendarExpanded) "收起月历" else "展开月历",
                            ) { calendarExpanded = !calendarExpanded }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(if (calendarExpanded) "收起月历" else "展开月历", fontWeight = FontWeight.SemiBold)
                            Text(
                                attendanceCalendarCollapseSummary(
                                    state.attendanceSummary,
                                    selectedDate,
                                    state.attendanceResults.firstOrNull { it.date == selectedDate },
                                ),
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(if (calendarExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
                    }
                    if (calendarExpanded) {
                        AttendanceMonthCalendar(
                            days = attendanceCalendarDays(state.attendanceMonth, state.attendanceResults),
                            today = state.attendanceToday?.date,
                            selectedDate = selectedDate,
                            onSelect = { selectedDate = it },
                            embedded = true,
                        )
                    }
                }
            }
        }
        selectedDate?.let { date ->
            item {
                AttendanceSelectedDay(
                    date = date,
                    result = state.attendanceResults.firstOrNull { it.date == date },
                    onDismiss = { selectedDate = null },
                    onCorrect = { onCorrectResult(date) },
                )
            }
        }
        item { DetailSectionHeader("今日考勤", "打卡记录和排班均来自服务端") }
        item {
            val today = state.attendanceToday
            if (today == null) {
                EmptyState("暂无今日安排", "下拉或点击右上角刷新", Modifier.fillMaxWidth())
            } else {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(today.date, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            AssistChip(
                                onClick = {}, enabled = false,
                                label = { Text(attendanceDayLabel(today)) },
                            )
                        }
                        Text(attendanceScheduleLabel(today), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (!today.assignmentReason.isNullOrBlank()) {
                            Text(today.assignmentReason, fontSize = 12.sp, color = MaterialTheme.colorScheme.outline)
                        }
                        HorizontalDivider(Modifier.padding(vertical = 6.dp))
                        Text(
                            if (today.records.isEmpty()) "今日暂无打卡记录"
                            else today.records.joinToString(" · ") {
                                "${attendanceClockTypeLabel(it.clockType)} ${formatAttendanceTime(it.clockedAt)}"
                            },
                        )
                    }
                }
            }
        }
        item { DetailSectionHeader("假期余额", "仅展示本人当前可用余额") }
        if (state.leaveBalances.isEmpty()) {
            item { Text("暂无可用假期余额", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            items(state.leaveBalances, key = { it.leaveTypeId }) { balance ->
                ListItem(
                    headlineContent = { Text(balance.name) },
                    supportingContent = { Text("已用 ${formatAttendanceMinutes(balance.usedMinutes)} / 共 ${formatAttendanceMinutes(balance.allocatedMinutes)}") },
                    trailingContent = {
                        Text(formatAttendanceMinutes(balance.remainingMinutes), color = MaterialTheme.colorScheme.primary)
                    },
                )
            }
        }
        item {
            DetailSectionHeader("每日结果", "可按正常、异常、请假和休息筛选")
        }
        item {
            val summary = state.attendanceSummary
            if (summary == null) {
                Text("暂无本月考勤汇总", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${summary.from} 至 ${summary.to}", fontWeight = FontWeight.SemiBold)
                        Text(attendanceSummaryLabel(summary), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (summary.correctedDays > 0) {
                            Text("其中 ${summary.correctedDays} 天有人工纠正记录", fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.outline)
                        }
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                attendanceResultFilters().forEach { option ->
                    FilterChip(resultFilter == option.first, { resultFilter = option.first },
                        label = { Text(option.second) })
                }
            }
        }
        if (visibleResults.isEmpty()) {
            item { Text("暂无本月每日结果", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            items(visibleResults.asReversed(), key = { it.date }) { result ->
                ListItem(
                    headlineContent = { Text(result.date) },
                    supportingContent = {
                        Text(listOfNotNull(result.shiftName, result.statusDescription.takeIf { it.isNotBlank() },
                            "${result.clockCount} 次打卡").joinToString(" · "))
                    },
                    trailingContent = {
                        Column(horizontalAlignment = Alignment.End) {
                            Text(attendanceStatusLabel(result.statusCode), color = MaterialTheme.colorScheme.primary)
                            if (result.corrected) Text("已纠正", fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.outline)
                            if (canRequestAttendanceCorrection(result)) {
                                TextButton({ onCorrectResult(result.date) }, contentPadding = PaddingValues(0.dp)) {
                                    Text("补卡/申诉")
                                }
                            }
                        }
                    },
                )
            }
        }
        item { DetailSectionHeader("我的申请", "请假申请及其审批状态") }
        item {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                attendanceRequestFilters().forEach { option ->
                    FilterChip(leaveFilter == option.first, { leaveFilter = option.first },
                        label = { Text(option.second) })
                }
            }
        }
        val visibleLeaves = filterLeaveRequests(state.leaveRequests, leaveFilter)
        if (visibleLeaves.isEmpty()) {
            item { Text("暂无请假申请", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            items(visibleLeaves, key = { it.id }) { request ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(request.leaveTypeName, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Text(attendanceRequestStatusLabel(request.status), color = MaterialTheme.colorScheme.primary)
                        }
                        Text("${request.startDate} 至 ${request.endDate}")
                        Text(
                            "${formatAttendanceMinutes(request.requestedMinutes)} · ${request.reason}",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (request.status == "APPROVED") {
                            TextButton({ onCancelLeave(request) }, contentPadding = PaddingValues(0.dp)) {
                                Text("申请销假")
                            }
                        }
                        TextButton({ onOpenApproval(request.approvalInstanceId) },
                            contentPadding = PaddingValues(0.dp)) { Text("查看审批流程") }
                    }
                }
            }
        }
        item { DetailSectionHeader("我的补卡与申诉", "异常结果的纠正申请及审批状态") }
        item {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                attendanceRequestFilters().forEach { option ->
                    FilterChip(correctionFilter == option.first, { correctionFilter = option.first },
                        label = { Text(option.second) })
                }
            }
        }
        val visibleCorrections = filterCorrectionRequests(state.attendanceCorrections, correctionFilter)
        if (visibleCorrections.isEmpty()) {
            item { Text("暂无补卡或申诉申请", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            items(visibleCorrections, key = { it.id }) { request ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth()) {
                            Text(attendanceCorrectionTypeLabel(request.requestType), fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f))
                            Text(attendanceRequestStatusLabel(request.status), color = MaterialTheme.colorScheme.primary)
                        }
                        Text("${request.date} · ${attendanceStatusLabel(request.originalStatusCode)} → ${attendanceStatusLabel(request.requestedStatusCode)}")
                        Text(request.reason, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton({ onOpenApproval(request.approvalInstanceId) },
                            contentPadding = PaddingValues(0.dp)) { Text("查看审批流程") }
                    }
                }
            }
        }
        item {
            Text(
                "移动端支持 Wi-Fi/外勤打卡、请假、销假、补卡和申诉；管理配置和报表导出仍请使用受控 Web 入口。",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AttendanceMonthCalendar(
    days: List<AttendanceCalendarDay>,
    today: String?,
    selectedDate: String?,
    onSelect: (String) -> Unit,
    embedded: Boolean = false,
) {
    val content: @Composable () -> Unit = {
        Column(Modifier.padding(horizontal = 4.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth()) {
                listOf("一", "二", "三", "四", "五", "六", "日").forEach { label ->
                    Text(label, Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            days.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    week.forEach { day ->
                        val dayLabel = attendanceCalendarDayAccessibilityLabel(day, today, selectedDate)
                        val daySelectable = day.inSelectedMonth && day.date != null
                        Box(
                            Modifier.weight(1f).heightIn(min = 48.dp)
                                .semantics(mergeDescendants = true) {
                                    contentDescription = dayLabel
                                    if (day.date == selectedDate) selected = true
                                    if (!day.inSelectedMonth) disabled()
                                }
                                .then(
                                    if (daySelectable) Modifier.clickable(
                                        role = Role.Button,
                                        onClickLabel = "查看$dayLabel",
                                    ) { day.date?.let(onSelect) }
                                    else Modifier,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (day.dayOfMonth != null) {
                                val isToday = day.date == today
                                Surface(
                                    modifier = Modifier.size(34.dp),
                                    shape = CircleShape,
                                    color = when {
                                        day.date == selectedDate -> MaterialTheme.colorScheme.secondaryContainer
                                        isToday -> MaterialTheme.colorScheme.primaryContainer
                                        else -> Color.Transparent
                                    },
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(day.dayOfMonth.toString(), fontSize = 12.sp,
                                            fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                                            color = if (day.inSelectedMonth) Color.Unspecified
                                            else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
                                        day.statusCode?.let {
                                            Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp).size(5.dp)
                                                .clip(CircleShape).background(attendanceStatusColor(it)))
                                        }
                                        if (day.corrected) Text("修", Modifier.align(Alignment.TopEnd).padding(1.dp),
                                            fontSize = 7.sp, color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                AttendanceLegend(Color(0xFF28A76F), "正常")
                AttendanceLegend(Color(0xFFE6A23C), "异常")
                AttendanceLegend(MaterialTheme.colorScheme.primary, "请假")
                AttendanceLegend(MaterialTheme.colorScheme.outline, "休息")
                Text("修 已纠正", fontSize = 10.sp, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
    if (embedded) content() else Card(Modifier.fillMaxWidth()) { content() }
}

@Composable
private fun AttendanceSelectedDay(
    date: String,
    result: AttendanceDailyResult?,
    onDismiss: () -> Unit,
    onCorrect: () -> Unit,
) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(attendanceSelectedDayTitle(date), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                IconButton(onDismiss, Modifier.size(minimumTouchTargetDp.dp)) {
                    Icon(Icons.Default.Close, "关闭日期详情")
                }
            }
            if (result == null) {
                Text("服务端未返回这一天的考勤结果。未返回不等于缺卡或异常。",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(attendanceStatusLabel(result.statusCode), color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold)
                    if (result.corrected) Text(" · 已纠正", fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.outline)
                }
                Text(result.statusDescription.ifBlank { "暂无结果说明" })
                Text(listOfNotNull(result.shiftName, "${result.clockCount} 次打卡").joinToString(" · "),
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (canRequestAttendanceCorrection(result)) {
                    Button(onCorrect, Modifier.align(Alignment.End)) { Text("申请补卡/申诉") }
                }
            }
        }
    }
}

@Composable
private fun AttendanceLegend(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(color))
        Text(label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp))
    }
}

private fun attendanceStatusColor(status: String): Color = when (attendanceStatusGroup(status)) {
    "NORMAL" -> Color(0xFF28A76F)
    "LEAVE" -> Color(0xFF3267E3)
    "REST" -> Color(0xFF7D8799)
    else -> Color(0xFFE6A23C)
}

@Composable
private fun LeaveCancellationDialog(
    request: LeaveRequestSummary,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("确认销假？") },
        text = {
            Column {
                Text("${request.leaveTypeName} · ${request.startDate} 至 ${request.endDate}。服务端只允许销掉本人已批准的请假，并恢复余额。")
                OutlinedTextField(reason, { reason = it.take(500) }, Modifier.fillMaxWidth().padding(top = 10.dp),
                    label = { Text("销假原因") }, minLines = 3, maxLines = 6)
            }
        },
        confirmButton = {
            Button({ onConfirm(reason) }, enabled = reason.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) {
                Text("确认销假")
            }
        },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

internal fun attendanceWorkbenchSubtitle(today: AttendanceToday?): String = when {
    today == null -> "今日安排与假期"
    today.nonWorking -> today.calendarName ?: "今日休息"
    today.shiftName != null -> today.shiftName
    else -> "今日未排班"
}

internal fun attendanceQuickActionSpecs(): List<AttendanceQuickActionSpec> = listOf(
    AttendanceQuickActionSpec("LEAVE", "请假", false),
    AttendanceQuickActionSpec("CORRECTION", "补卡/申诉", false),
    AttendanceQuickActionSpec("CLOCK", "打卡", true),
)

internal fun attendanceDayLabel(today: AttendanceToday): String = when {
    today.nonWorking -> "休息日"
    today.records.isNotEmpty() -> "已打卡"
    today.shiftName != null -> "待打卡"
    else -> "未排班"
}

internal fun attendanceScheduleLabel(today: AttendanceToday): String = when {
    today.nonWorking -> today.calendarName ?: "非工作日"
    today.shiftName != null -> listOfNotNull(
        today.groupName,
        today.shiftName,
        if (today.startTime != null && today.endTime != null) "${today.startTime}–${today.endTime}" else null,
    ).joinToString(" · ")
    else -> "未找到生效的考勤组或班次"
}

internal fun attendanceClockTypeLabel(type: String): String = when (type) {
    "IN" -> "上班"
    "OUT" -> "下班"
    else -> type
}

internal fun attendanceRequestStatusLabel(status: String): String = when (status) {
    "PENDING" -> "审批中"
    "APPROVED" -> "已通过"
    "REJECTED" -> "已拒绝"
    "CANCELLED" -> "已取消"
    else -> status
}

internal fun attendanceCorrectionTypeLabel(type: String): String = when (type) {
    "CLOCK_CORRECTION" -> "补卡申请"
    "APPEAL" -> "考勤申诉"
    else -> type
}

internal fun attendanceStatusLabel(status: String): String = when (status) {
    "NORMAL" -> "正常"
    "LATE" -> "迟到"
    "EARLY" -> "早退"
    "LATE_EARLY" -> "迟到且早退"
    "MISSING_IN" -> "缺上班卡"
    "MISSING_OUT" -> "缺下班卡"
    "MISSING_BOTH" -> "缺上下班卡"
    "INSUFFICIENT_MINUTES" -> "工时不足"
    "LATE_INSUFFICIENT" -> "迟到且工时不足"
    "LEAVE" -> "请假"
    "NON_WORKING" -> "休息日"
    "UNASSIGNED" -> "未排班"
    else -> status
}

internal fun attendanceSummaryLabel(summary: AttendanceResultSummary): String =
    "出勤 ${summary.workingDays} 天 · 正常 ${summary.normalDays} 天 · 异常 ${summary.abnormalDays} 天 · " +
        "请假 ${summary.leaveDays} 天 · 休息 ${summary.nonWorkingDays} 天"

internal fun attendanceCalendarCollapseSummary(
    summary: AttendanceResultSummary?,
    selectedDate: String?,
    selectedResult: AttendanceDailyResult?,
): String = when {
    selectedDate != null && selectedResult != null ->
        "${attendanceSelectedDayTitle(selectedDate)} · ${attendanceStatusLabel(selectedResult.statusCode)}"
    selectedDate != null -> "${attendanceSelectedDayTitle(selectedDate)} · 服务端暂无结果"
    summary != null -> "正常 ${summary.normalDays} · 异常 ${summary.abnormalDays} · 请假 ${summary.leaveDays} · 休息 ${summary.nonWorkingDays}"
    else -> "选择日期可查看服务端返回的考勤结果"
}

internal fun attendanceMonthLabel(raw: String): String = runCatching {
    val month = java.time.YearMonth.parse(raw)
    "${month.year}年${month.monthValue}月"
}.getOrDefault(raw)

internal fun attendanceResultFilters(): List<Pair<String, String>> = listOf(
    "ALL" to "全部", "NORMAL" to "正常", "ABNORMAL" to "异常", "LEAVE" to "请假", "REST" to "休息/未排班",
)

internal fun attendanceStatusGroup(status: String): String = when (status) {
    "NORMAL" -> "NORMAL"
    "LEAVE" -> "LEAVE"
    "NON_WORKING", "UNASSIGNED" -> "REST"
    else -> "ABNORMAL"
}

internal fun attendanceCalendarDays(
    month: String,
    results: List<AttendanceDailyResult>,
): List<AttendanceCalendarDay> {
    val yearMonth = runCatching { java.time.YearMonth.parse(month) }.getOrNull() ?: return emptyList()
    val byDate = results.mapNotNull { result ->
        runCatching { java.time.LocalDate.parse(result.date) }.getOrNull()
            ?.takeIf { java.time.YearMonth.from(it) == yearMonth }
            ?.let { it to result }
    }.toMap()
    val leading = yearMonth.atDay(1).dayOfWeek.value - 1
    val occupied = leading + yearMonth.lengthOfMonth()
    val cellCount = if (occupied <= 35) 35 else 42
    val firstCell = yearMonth.atDay(1).minusDays(leading.toLong())
    return (0 until cellCount).map { index ->
        val date = firstCell.plusDays(index.toLong())
        val inSelectedMonth = java.time.YearMonth.from(date) == yearMonth
        val result = if (inSelectedMonth) byDate[date] else null
        AttendanceCalendarDay(
            date.toString(), date.dayOfMonth, result?.statusCode, result?.corrected == true, inSelectedMonth,
        )
    }
}

internal fun attendanceSelectedDayTitle(date: String): String = runCatching {
    val parsed = java.time.LocalDate.parse(date)
    "${parsed.monthValue}月${parsed.dayOfMonth}日 · ${listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")[parsed.dayOfWeek.value - 1]}"
}.getOrDefault(date)

internal fun filterAttendanceResults(
    results: List<AttendanceDailyResult>,
    filter: String,
): List<AttendanceDailyResult> = results.filter { result ->
    when (filter) {
        "NORMAL" -> result.statusCode == "NORMAL"
        "LEAVE" -> result.statusCode == "LEAVE"
        "REST" -> result.statusCode in setOf("NON_WORKING", "UNASSIGNED")
        "ABNORMAL" -> result.statusCode !in setOf("NORMAL", "LEAVE", "NON_WORKING", "UNASSIGNED")
        else -> true
    }
}

internal fun canRequestAttendanceCorrection(result: AttendanceDailyResult): Boolean =
    !result.corrected && result.statusCode !in setOf("NORMAL", "LEAVE", "NON_WORKING", "UNASSIGNED")

internal fun attendanceRequestFilters(): List<Pair<String, String>> = listOf(
    "ALL" to "全部", "PENDING" to "审批中", "APPROVED" to "已通过",
    "REJECTED" to "已拒绝", "CANCELLED" to "已取消",
)

internal fun filterLeaveRequests(
    requests: List<LeaveRequestSummary>,
    status: String,
): List<LeaveRequestSummary> = if (status == "ALL") requests else requests.filter { it.status == status }

internal fun filterCorrectionRequests(
    requests: List<AttendanceCorrectionRequest>,
    status: String,
): List<AttendanceCorrectionRequest> = if (status == "ALL") requests else requests.filter { it.status == status }

internal fun formatAttendanceMinutes(minutes: Int): String {
    val sign = if (minutes < 0) "-" else ""
    val absolute = kotlin.math.abs(minutes)
    val days = absolute / 480
    val remainder = absolute % 480
    val hours = remainder / 60
    val minutePart = remainder % 60
    return sign + buildList {
        if (days > 0) add("${days}天")
        if (hours > 0) add("${hours}小时")
        if (minutePart > 0 || isEmpty()) add("${minutePart}分钟")
    }.joinToString("")
}

private fun formatAttendanceTime(raw: String): String = runCatching {
    DateTimeFormatter.ofPattern("HH:mm").format(Instant.parse(raw).atZone(ZoneId.systemDefault()))
}.getOrDefault(raw)

@Composable
private fun ProfileScreen(
    state: MainUiState,
    viewModel: MainViewModel,
    themePreference: ThemePreference,
    onThemePreferenceChange: (ThemePreference) -> Unit,
    modifier: Modifier,
) {
    val session = state.session!!
    val identity = state.identity
    val security = accountSecuritySummary(state.devices)
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Card(Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(identity?.displayName ?: session.displayName, size = 64)
                    Column(Modifier.padding(start = 14.dp).weight(1f)) {
                        Text(identity?.displayName ?: session.displayName, fontSize = 22.sp,
                            fontWeight = FontWeight.Bold)
                        Text(identityRoleLabel(identity?.role ?: session.role),
                            color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text(identity?.tenantName ?: "正在读取企业身份…", fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
            }
        }
        item { DetailSectionHeader("企业身份", "服务端只读资料，移动端不能修改角色或企业权限") }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ProfileValue("企业", identity?.tenantName ?: "正在读取…")
                    identity?.let {
                        ProfileValue("企业代码", it.tenantCode)
                        ProfileValue("登录账号", it.username)
                        ProfileValue("账号状态", identityStatusLabel(it.status))
                        ProfileValue("当前设备", listOfNotNull(it.deviceName, it.devicePlatform).joinToString(" · ").ifBlank { "未登记" })
                    }
                }
            }
        }
        item { DetailSectionHeader("账号安全", "会话凭据由 Android 系统密钥加密保存") }
        item {
            Card(Modifier.fillMaxWidth().clickable(onClick = viewModel::openDevices)) {
                ListItem(
                    headlineContent = { Text(security.headline, fontWeight = FontWeight.SemiBold) },
                    supportingContent = {
                        Column {
                            Text("${security.activeSessions} 个活跃会话 · ${state.devices.size} 台本人设备")
                            Text(sessionExpiryLabel(session.refreshExpiresAt), fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.outline)
                        }
                    },
                    leadingContent = { Icon(Icons.Default.Security, null,
                        tint = if (security.riskDevices > 0) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.primary) },
                    trailingContent = { Icon(Icons.Default.ChevronRight, "查看登录设备") },
                )
            }
        }
        item { DetailSectionHeader("外观", "仅保存在本机，不改变账号、企业权限或业务数据") }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemePreference.entries.forEach { option ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                .clickable { onThemePreferenceChange(option) }.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(themePreference == option, { onThemePreferenceChange(option) })
                            Column(Modifier.padding(start = 8.dp)) {
                                Text(option.label, fontWeight = FontWeight.SemiBold)
                                Text(themePreferenceDescription(option), fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
        item {
            OutlinedButton(viewModel::loadIdentity, Modifier.fillMaxWidth()) { Text("刷新账号资料") }
        }
        item {
            OutlinedButton(viewModel::logout, Modifier.fillMaxWidth()) { Text("退出登录") }
        }
    }
}

@Composable
private fun ProfileValue(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(88.dp))
        Text(value, modifier = Modifier.weight(1f))
    }
}

internal fun identityRoleLabel(role: String): String = when (role) {
    "TENANT_ADMIN" -> "企业管理员"
    "MEMBER" -> "企业成员"
    else -> role
}

internal fun identityStatusLabel(status: String): String = when (status) {
    "ACTIVE" -> "正常"
    "LOCKED" -> "已锁定"
    "DEACTIVATED" -> "已停用"
    else -> status
}

internal fun themePreferenceDescription(preference: ThemePreference): String = when (preference) {
    ThemePreference.SYSTEM -> "随 Android 系统的浅色或深色设置自动切换"
    ThemePreference.LIGHT -> "始终使用浅色界面"
    ThemePreference.DARK -> "始终使用深色界面"
}

internal fun sessionExpiryLabel(raw: String, now: Instant = Instant.now()): String = runCatching {
    val expiry = Instant.parse(raw)
    val hours = java.time.Duration.between(now, expiry).toHours()
    when {
        hours < 0 -> "刷新会话已到期，请重新登录"
        hours < 24 -> "将在 ${hours.coerceAtLeast(0)} 小时内到期"
        else -> "有效至 ${DateTimeFormatter.ofPattern("yyyy年M月d日").format(expiry.atZone(ZoneId.systemDefault()))}"
    }
}.getOrDefault("有效期由服务端管理")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DeviceCenter(state: MainUiState, viewModel: MainViewModel) {
    var pendingAction by remember { mutableStateOf<DeviceSecurityAction?>(null) }
    var filter by rememberSaveable { mutableStateOf("ALL") }
    val visibleDevices = remember(state.devices, filter) { filterDevices(state.devices, filter) }
    val summary = remember(state.devices) { accountSecuritySummary(state.devices) }
    val sections = remember(visibleDevices) { deviceSections(visibleDevices) }
    BackHandler(onBack = viewModel::closeDevices)
    Surface(Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("登录设备") },
                    navigationIcon = {
                        IconButton(viewModel::closeDevices) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回")
                        }
                    },
                    actions = {
                        IconButton(viewModel::loadDevices) { Icon(Icons.Default.Refresh, "刷新设备") }
                    },
                )
            },
        ) { padding ->
            if (state.devices.isEmpty()) {
                EmptyState("暂无设备", "登录过的设备会显示在这里", Modifier.padding(padding))
            } else {
                LazyColumn(
                    Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        Card(Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                            Column(Modifier.padding(16.dp)) {
                                Text(summary.headline, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                                Text("${state.devices.size} 台设备 · ${summary.activeSessions} 个活跃会话",
                                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                summary.currentDeviceName?.let { Text("本机：$it", fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer) }
                            }
                        }
                    }
                    item {
                        Text("仅展示当前账号的登录设备。高风险操作必须二次确认，执行后会由服务端立即撤销相关会话。",
                            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    }
                    item {
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            deviceFilters().forEach { option ->
                                FilterChip(filter == option.first, { filter = option.first },
                                    label = { Text(option.second) })
                            }
                        }
                    }
                    sections.forEach { section ->
                        item(key = "device-section-${section.code}") {
                            Text("${section.title} · ${section.devices.size}", fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp))
                        }
                        items(section.devices, key = { it.id }) { device ->
                            DeviceCard(device) { action -> pendingAction = DeviceSecurityAction(device, action) }
                        }
                    }
                    if (visibleDevices.isEmpty()) item {
                        Text("此分类暂无设备，可切换其他筛选", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
    pendingAction?.let { pending ->
        val disabling = pending.action == "DISABLE"
        val restoring = pending.action == "RESTORE"
        AlertDialog(
            onDismissRequest = { pendingAction = null },
            title = { Text(deviceActionTitle(pending.action)) },
            text = { Text(deviceActionDescription(pending.device, pending.action)) },
            confirmButton = {
                Button(
                    onClick = {
                        pendingAction = null
                        if (pending.action == "REMOTE_LOGOUT") viewModel.remoteLogoutDevice(pending.device.id)
                        else viewModel.changeDeviceStatus(pending.device.id, disabled = disabling)
                    },
                    colors = if (restoring) ButtonDefaults.buttonColors()
                        else ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text(if (restoring) "确认恢复" else "确认执行") }
            },
            dismissButton = { TextButton({ pendingAction = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun DeviceCard(device: AccountDevice, onAction: (String) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(devicePlatformIcon(device.platform), null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    device.name,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f).padding(start = 10.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (device.current) AssistChip(onClick = {}, enabled = false, label = { Text("本机") })
            }
            Text(
                listOf(devicePlatformLabel(device.platform), deviceTrustLabel(device.trustStatus),
                    deviceRiskLabel(device.riskStatus)).joinToString(" · "),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "活跃会话 ${device.activeSessionCount} · 最近活跃 ${formatDeviceTime(device.lastActiveAt)}",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.outline,
            )
            if (!device.current) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    if (device.activeSessionCount > 0 && device.trustStatus != "DISABLED") {
                        TextButton({ onAction("REMOTE_LOGOUT") }) { Text("远程退出") }
                    }
                    if (device.trustStatus == "DISABLED") {
                        TextButton({ onAction("RESTORE") }) { Text("恢复设备") }
                    } else {
                        TextButton({ onAction("DISABLE") }) { Text("禁用设备") }
                    }
                }
            } else {
                Text("本机安全操作请先在其他受信任设备登录后执行", fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.outline)
            }
        }
    }
}

private data class DeviceSecurityAction(val device: AccountDevice, val action: String)

internal fun deviceActionTitle(action: String): String = when (action) {
    "REMOTE_LOGOUT" -> "远程退出设备？"
    "DISABLE" -> "禁用这台设备？"
    "RESTORE" -> "恢复这台设备？"
    else -> "确认设备操作？"
}

internal fun deviceActionDescription(device: AccountDevice, action: String): String = when (action) {
    "REMOTE_LOGOUT" -> "将撤销“${device.name}”上的 ${device.activeSessionCount} 个活跃会话，需要重新登录。"
    "DISABLE" -> "将禁用“${device.name}”并立即撤销全部会话；恢复前不能再次登录。"
    "RESTORE" -> "将恢复“${device.name}”为受信任状态，但不会自动创建登录会话。"
    else -> "设备操作将被记录到安全审计。"
}

internal fun deviceWorkbenchSubtitle(devices: List<AccountDevice>): String = when {
    devices.isEmpty() -> "凭据由系统密钥加密"
    devices.any(::deviceNeedsAttention) -> "${devices.count(::deviceNeedsAttention)} 台设备需关注"
    else -> "${devices.size} 台设备 · ${devices.sumOf { it.activeSessionCount }} 个活跃会话"
}

internal fun accountSecuritySummary(devices: List<AccountDevice>): AccountSecuritySummary {
    val risk = devices.count(::deviceNeedsAttention)
    return AccountSecuritySummary(
        riskDevices = risk,
        activeSessions = devices.sumOf { it.activeSessionCount.coerceAtLeast(0) },
        currentDeviceName = devices.firstOrNull { it.current }?.name,
        headline = when {
            devices.isEmpty() -> "设备信息待刷新"
            risk > 0 -> "$risk 台设备需要关注"
            else -> "账号安全状态正常"
        },
    )
}

internal fun deviceFilters(): List<Pair<String, String>> = listOf(
    "ALL" to "全部", "ATTENTION" to "需关注", "ACTIVE" to "有会话", "DISABLED" to "已禁用",
)

internal fun filterDevices(devices: List<AccountDevice>, filter: String): List<AccountDevice> = devices.filter { device ->
    when (filter) {
        "ATTENTION" -> deviceNeedsAttention(device)
        "ACTIVE" -> device.activeSessionCount > 0
        "DISABLED" -> device.trustStatus == "DISABLED"
        else -> true
    }
}

internal fun deviceSections(devices: List<AccountDevice>): List<DeviceSection> {
    val latestFirst = compareByDescending<AccountDevice> { it.lastActiveAt }
    return listOfNotNull(
        devices.filter { it.current }.takeIf { it.isNotEmpty() }
            ?.let { DeviceSection("CURRENT", "当前设备", it.sortedWith(latestFirst)) },
        devices.filter { !it.current && deviceNeedsAttention(it) }
            .takeIf { it.isNotEmpty() }
            ?.let { DeviceSection("ATTENTION", "需关注设备", it.sortedWith(latestFirst)) },
        devices.filter { !it.current && !deviceNeedsAttention(it) }
            .takeIf { it.isNotEmpty() }
            ?.let { DeviceSection("OTHER", "其他设备", it.sortedWith(latestFirst)) },
    )
}

internal fun deviceNeedsAttention(device: AccountDevice): Boolean =
    device.riskStatus != "NORMAL" || device.trustStatus == "DISABLED"

internal fun devicePlatformLabel(platform: String): String = when (platform) {
    "ANDROID" -> "Android"
    "IOS" -> "iPhone / iPad"
    "WEB" -> "网页"
    "WINDOWS" -> "Windows"
    "COMPATIBLE" -> "兼容客户端"
    else -> platform
}

internal fun deviceTrustLabel(status: String): String = when (status) {
    "TRUSTED" -> "已信任"
    "PENDING" -> "待验证"
    "DISABLED" -> "已禁用"
    else -> status
}

internal fun deviceRiskLabel(status: String): String = when (status) {
    "NORMAL" -> "风险正常"
    "REVIEW" -> "需要复核"
    "BLOCKED" -> "已阻断"
    else -> status
}

private fun devicePlatformIcon(platform: String): ImageVector = when (platform) {
    "ANDROID", "IOS" -> Icons.Default.Smartphone
    "WINDOWS" -> Icons.Default.DesktopWindows
    else -> Icons.Default.Devices
}

private fun formatDeviceTime(raw: String): String = runCatching {
    DateTimeFormatter.ofPattern("M月d日 HH:mm").format(Instant.parse(raw).atZone(ZoneId.systemDefault()))
}.getOrDefault(raw)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FileLibraryCenter(state: MainUiState, viewModel: MainViewModel) {
    BackHandler(onBack = viewModel::closeFileLibrary)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingDownload by remember { mutableStateOf<PendingDownload?>(null) }
    var renameFile by remember { mutableStateOf<SecureFile?>(null) }
    var deleteFile by remember { mutableStateOf<SecureFile?>(null) }
    var moveFile by remember { mutableStateOf<SecureFile?>(null) }
    var copyFile by remember { mutableStateOf<SecureFile?>(null) }
    var sendFile by remember { mutableStateOf<SecureFile?>(null) }
    var restoreVersion by remember { mutableStateOf<FileVersion?>(null) }
    val uploadLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        val type = context.contentResolver.getType(uri) ?: "application/octet-stream"
                        val name = queryDisplayName(context, uri)
                        val bytes = context.contentResolver.openInputStream(uri)?.use(::readLimited)
                            ?: error("无法读取所选文件")
                        Triple(name, type, bytes)
                    }
                }.onSuccess { (name, type, bytes) -> viewModel.uploadLibraryFile(name, type, bytes) }
                    .onFailure { viewModel.showError(it.message ?: "无法读取所选文件") }
            }
        }
    }
    val versionUploadLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val file = state.selectedLibraryFile
        if (uri != null && file != null) {
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        val type = context.contentResolver.getType(uri) ?: "application/octet-stream"
                        val name = queryDisplayName(context, uri)
                        val bytes = context.contentResolver.openInputStream(uri)?.use(::readLimited)
                            ?: error("无法读取所选文件")
                        Triple(name, type, bytes)
                    }
                }.onSuccess { (name, type, bytes) ->
                    viewModel.uploadLibraryFileVersion(file.id, name, type, bytes)
                }.onFailure { viewModel.showError(it.message ?: "无法读取所选文件") }
            }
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
    Surface(Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(if (state.selectedLibraryFile == null) "安全文件" else "文件详情") },
                    navigationIcon = {
                        IconButton(viewModel::closeFileLibrary) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回")
                        }
                    },
                    actions = {
                        if (state.selectedLibraryFile == null) {
                            if (state.fileLibraryStatus == "AVAILABLE") {
                                IconButton({ uploadLauncher.launch(arrayOf("*/*")) }) {
                                    Icon(Icons.Default.UploadFile, "上传文件")
                                }
                            }
                            IconButton(viewModel::loadFileLibrary) { Icon(Icons.Default.Refresh, "刷新文件") }
                        }
                    },
                )
            },
        ) { padding ->
            state.selectedLibraryFile?.let { file ->
                FileLibraryDetail(
                    file,
                    versions = state.fileVersions,
                    versionsLoading = state.fileVersionsLoading,
                    onPreview = { scope.launch { previewFile(context, viewModel, file.id) } },
                    onDownload = {
                        pendingDownload = PendingDownload(file.id, file.displayName, file.mediaType)
                        downloadLauncher.launch(
                            Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                                .setType(file.mediaType).putExtra(Intent.EXTRA_TITLE, file.displayName),
                        )
                    },
                    onRename = { renameFile = file },
                    onDelete = { deleteFile = file },
                    onMove = { moveFile = file },
                    onCopy = { copyFile = file },
                    onSend = { sendFile = file },
                    onUploadVersion = { versionUploadLauncher.launch(arrayOf("*/*")) },
                    onRestoreVersion = { restoreVersion = it },
                    modifier = Modifier.padding(padding),
                )
            } ?: FileLibraryList(state, viewModel, Modifier.padding(padding))
        }
    }
    renameFile?.let { file ->
        RenameFileDialog(file.displayName, { renameFile = null }) { name ->
            renameFile = null
            viewModel.renameLibraryFile(file.id, name)
        }
    }
    deleteFile?.let { file ->
        AlertDialog(
            onDismissRequest = { deleteFile = null },
            title = { Text("将文件移入回收站？") },
            text = { Text("“${file.displayName}”将不可继续预览或下载，但具备恢复权限时可从回收站恢复。") },
            confirmButton = {
                Button({ deleteFile = null; viewModel.deleteLibraryFile(file.id) },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) {
                    Text("确认删除")
                }
            },
            dismissButton = { TextButton({ deleteFile = null }) { Text("取消") } },
        )
    }
    moveFile?.let { file ->
        FileLocationDialog(
            title = "移动文件",
            currentName = null,
            currentLocation = file.locationCode,
            onDismiss = { moveFile = null },
        ) { _, location ->
            moveFile = null
            viewModel.moveLibraryFile(file.id, location)
        }
    }
    copyFile?.let { file ->
        FileLocationDialog(
            title = "创建文件副本",
            currentName = file.displayName,
            currentLocation = file.locationCode,
            onDismiss = { copyFile = null },
        ) { name, location ->
            copyFile = null
            viewModel.copyLibraryFile(file.id, name.orEmpty(), location)
        }
    }
    sendFile?.let { file ->
        FileConversationPicker(
            fileName = file.displayName,
            conversations = state.conversations,
            groups = state.groups,
            onDismiss = { sendFile = null },
        ) { targetId, group ->
            sendFile = null
            viewModel.sendLibraryFile(file.id, targetId, group)
        }
    }
    restoreVersion?.let { version ->
        val file = state.selectedLibraryFile
        AlertDialog(
            onDismissRequest = { restoreVersion = null },
            title = { Text("恢复 v${version.versionNo}？") },
            text = { Text("系统会把该历史内容创建为新的最新版本，已有版本和审计记录不会被覆盖。") },
            confirmButton = {
                Button({
                    restoreVersion = null
                    if (file != null) viewModel.restoreLibraryFileVersion(file.id, version.versionNo)
                }) { Text("确认恢复") }
            },
            dismissButton = { TextButton({ restoreVersion = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun FileLibraryList(state: MainUiState, viewModel: MainViewModel, modifier: Modifier) {
    var sort by rememberSaveable(state.fileLibraryStatus) { mutableStateOf("NEWEST") }
    Column(modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = if (state.fileLibraryStatus == "AVAILABLE") 0 else 1) {
            Tab(state.fileLibraryStatus == "AVAILABLE", { viewModel.selectFileLibraryStatus("AVAILABLE") },
                text = { Text("可用文件") })
            Tab(state.fileLibraryStatus == "DELETED", { viewModel.selectFileLibraryStatus("DELETED") },
                text = { Text("回收站") })
        }
        OutlinedTextField(
            value = state.fileLibraryQuery,
            onValueChange = viewModel::searchFileLibrary,
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            label = { Text("搜索文件") },
            placeholder = { Text("至少输入 2 个字符") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = {
                if (state.fileLibrarySearching) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            },
            singleLine = true,
        )
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            fileLocationFilters().forEach { option ->
                FilterChip(
                    selected = state.fileLibraryLocation == option.first,
                    onClick = { viewModel.selectFileLibraryLocation(option.first) },
                    label = { Text(option.second) },
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            fileSortOptions().forEach { option ->
                FilterChip(sort == option.first, { sort = option.first }, label = { Text(option.second) })
            }
        }
        val visibleFiles = sortFiles(
            filterFilesByLocation(state.fileLibrary, state.fileLibraryLocation), sort,
        )
        val workspaceSummary = fileWorkspaceSummary(visibleFiles, state.fileLibraryLocation, sort)
        val guidance = fileSearchGuidance(state.fileLibraryQuery, visibleFiles, state.fileLibraryStatus,
            sourceHasFiles = state.fileLibrary.isNotEmpty(), location = state.fileLibraryLocation)
        if (guidance != null) {
            EmptyState(guidance.first, guidance.second, Modifier.weight(1f))
            return@Column
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Card(Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${workspaceSummary.visibleCount} 个文件", fontSize = 19.sp,
                                fontWeight = FontWeight.Bold)
                            Text("${workspaceSummary.locationLabel} · ${workspaceSummary.sortLabel} · ${formatBytes(workspaceSummary.totalBytes)}",
                                fontSize = 11.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                        Icon(Icons.Default.Security, "受控文件", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            item {
                Text(if (state.fileLibraryStatus == "AVAILABLE") "仅显示当前账号有权查看的文件"
                    else "仅显示当前账号有恢复权限的已删除文件",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
            }
            items(visibleFiles, key = { it.id }) { file ->
            Card(Modifier.fillMaxWidth().then(if (state.fileLibraryStatus == "AVAILABLE")
                Modifier.clickable { viewModel.openLibraryFile(file.id) } else Modifier)) {
                ListItem(
                    headlineContent = { Text(file.displayName, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    supportingContent = {
                        Column {
                            Text("${formatBytes(file.sizeBytes)} · v${file.currentVersion}")
                            Text(fileLocationLabel(file.locationCode), fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.primary)
                        }
                    },
                    leadingContent = {
                        Surface(shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)) {
                            Icon(fileMediaIcon(file.mediaType), null, Modifier.padding(10.dp),
                                tint = MaterialTheme.colorScheme.primary)
                        }
                    },
                    trailingContent = {
                        if (state.fileLibraryStatus == "DELETED" && file.canRestore) {
                            TextButton({ viewModel.restoreLibraryFile(file.id) }) { Text("恢复") }
                        } else if (state.fileLibraryStatus == "AVAILABLE") {
                            Icon(Icons.Default.ChevronRight, "查看文件详情")
                        }
                    },
                )
            }
        }
        }
    }
}

@Composable
private fun FileLibraryDetail(
    file: SecureFile,
    versions: List<FileVersion>,
    versionsLoading: Boolean,
    onPreview: () -> Unit,
    onDownload: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onSend: () -> Unit,
    onUploadVersion: () -> Unit,
    onRestoreVersion: (FileVersion) -> Unit,
    modifier: Modifier,
) {
    var versionFilter by remember(file.id) { mutableStateOf("ALL") }
    val visibleVersions = remember(versions, versionFilter) { filterFileVersions(versions, versionFilter) }
    val versionSummary = remember(versions) { fileVersionSummary(versions) }
    LazyColumn(
        modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
        Card(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)) {
                    Icon(fileMediaIcon(file.mediaType), null, Modifier.padding(14.dp).size(34.dp),
                        tint = MaterialTheme.colorScheme.primary)
                }
                Column(Modifier.padding(start = 14.dp).weight(1f)) {
                    Text(file.displayName, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                        maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Text("${formatBytes(file.sizeBytes)} · ${file.mediaType}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                    if (file.locationCode.isNotBlank()) {
                        Text(fileLocationLabel(file.locationCode), color = MaterialTheme.colorScheme.primary,
                            fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp))
                    }
                }
            }
        }
        DetailSectionHeader("访问权限", "每项操作均由服务端单独授权并记录")
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(file.permissions.sorted().joinToString(" · ") { filePermissionLabel(it) })
            }
        }
        if (file.previewSupported && "PREVIEW" in file.permissions || "DOWNLOAD" in file.permissions) {
            DetailSectionHeader("主要操作", "仅显示当前账号获准执行的动作")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (file.previewSupported && "PREVIEW" in file.permissions) {
                    Button(onPreview, Modifier.weight(1f)) { Text("安全预览") }
                }
                if ("DOWNLOAD" in file.permissions) {
                    OutlinedButton(onDownload, Modifier.weight(1f)) { Text("另存为") }
                }
            }
        }
        if ("EDIT_CONTENT" in file.permissions && "CREATE_VERSION" in file.permissions) {
            OutlinedButton(onUploadVersion, Modifier.fillMaxWidth()) {
                Icon(Icons.Default.UploadFile, null)
                Spacer(Modifier.width(8.dp))
                Text("上传新版本")
            }
            Text("新版本须与当前文件扩展名一致，单个文件不超过 10 MB。",
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (setOf("RENAME", "MOVE", "COPY", "FORWARD", "DELETE").any(file.permissions::contains)) {
            DetailSectionHeader("更多操作", "变更与流转操作保留原有权限边界")
        }
        if ("RENAME" in file.permissions) {
            OutlinedButton(onRename, Modifier.fillMaxWidth()) { Text("重命名") }
        }
        if ("MOVE" in file.permissions) {
            OutlinedButton(onMove, Modifier.fillMaxWidth()) { Text("移动位置") }
        }
        if ("COPY" in file.permissions) {
            OutlinedButton(onCopy, Modifier.fillMaxWidth()) { Text("创建副本") }
        }
        if ("FORWARD" in file.permissions) {
            OutlinedButton(onSend, Modifier.fillMaxWidth()) {
                Icon(Icons.AutoMirrored.Filled.Send, null)
                Spacer(Modifier.width(8.dp))
                Text("发送到会话")
            }
        }
        if ("DELETE" in file.permissions) {
            OutlinedButton(onDelete, Modifier.fillMaxWidth(),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                Text("移入回收站")
            }
        }
        Text("预览和另存为均由服务端动作权限与短时票据控制。",
            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp))
        }
        if ("VIEW_METADATA" in file.permissions || "VIEW" in file.permissions) {
            item {
                HorizontalDivider(Modifier.padding(vertical = 20.dp))
                DetailSectionHeader("版本历史", "版本链不可变，恢复会创建一个新的最新版本")
                Card(Modifier.fillMaxWidth().padding(top = 10.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(Modifier.padding(14.dp)) {
                        Text(versionSummary.currentVersion?.let { "当前 v$it" } ?: "当前版本待读取",
                            fontWeight = FontWeight.SemiBold)
                        Text("可见 ${versionSummary.visibleVersions} 个 · 直接上传 ${versionSummary.originalVersions} 个 · " +
                            "恢复生成 ${versionSummary.restoredVersions} 个",
                            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    fileVersionFilters().forEach { option ->
                        FilterChip(versionFilter == option.first, { versionFilter = option.first },
                            label = { Text(option.second) })
                    }
                }
                if (versionsLoading) {
                    CircularProgressIndicator(Modifier.padding(24.dp))
                } else if (versions.isEmpty()) {
                    Text("暂无可见版本", color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 18.dp))
                }
            }
            items(visibleVersions, key = { it.versionNo }) { version ->
                val current = version.versionNo == versions.maxOfOrNull { it.versionNo }
                Card(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                    ListItem(
                        headlineContent = { Text("v${version.versionNo}${if (current) " · 当前" else ""}") },
                        supportingContent = {
                            Column {
                                Text(fileVersionSourceLabel(version))
                                Text(fileVersionDescription(version), fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        },
                        trailingContent = {
                            if (!current && "CREATE_VERSION" in file.permissions) {
                                TextButton({ onRestoreVersion(version) }) { Text("恢复") }
                            }
                        },
                    )
                }
            }
        }
    }
}

internal fun fileVersionDescription(version: FileVersion): String {
    val source = version.sourceVersion?.let { " · 恢复自 v$it" }.orEmpty()
    return "${formatBytes(version.sizeBytes)} · ${formatFileTime(version.createdAt)}$source"
}

internal fun fileVersionSourceLabel(version: FileVersion): String =
    version.sourceVersion?.let { "由 v$it 恢复生成" } ?: "直接上传版本"

internal fun fileVersionSummary(versions: List<FileVersion>): FileVersionSummary = FileVersionSummary(
    currentVersion = versions.maxOfOrNull { it.versionNo },
    visibleVersions = versions.size,
    originalVersions = versions.count { it.sourceVersion == null },
    restoredVersions = versions.count { it.sourceVersion != null },
)

internal fun fileMessageAccessLabel(previewSupported: Boolean, permissions: Set<String>): String = when {
    previewSupported && "PREVIEW" in permissions && "DOWNLOAD" in permissions -> "可安全预览 · 可另存为"
    previewSupported && "PREVIEW" in permissions -> "仅可安全预览"
    "DOWNLOAD" in permissions -> "仅可另存为"
    else -> "当前无可执行的文件操作"
}

internal fun secureFileTypeLabel(mediaType: String): String = when {
    mediaType.equals("application/pdf", ignoreCase = true) -> "PDF"
    mediaType.startsWith("image/", ignoreCase = true) -> "图片"
    mediaType.startsWith("text/", ignoreCase = true) -> "文本"
    else -> "文件"
}

internal fun fileVersionFilters(): List<Pair<String, String>> = listOf(
    "ALL" to "全部版本", "RESTORED" to "恢复版本", "ORIGINAL" to "直接上传",
)

internal fun filterFileVersions(versions: List<FileVersion>, filter: String): List<FileVersion> = versions.filter {
    when (filter) {
        "RESTORED" -> it.sourceVersion != null
        "ORIGINAL" -> it.sourceVersion == null
        else -> true
    }
}

private fun formatFileTime(raw: String): String = runCatching {
    DateTimeFormatter.ofPattern("M月d日 HH:mm").format(Instant.parse(raw).atZone(ZoneId.systemDefault()))
}.getOrDefault(raw)

internal fun fileLibrarySubtitle(files: List<FileLibraryItem>): String =
    if (files.isEmpty()) "受控预览与下载" else "${files.size} 个可用文件"

internal fun fileSearchGuidance(
    query: String,
    files: List<FileLibraryItem>,
    status: String = "AVAILABLE",
    sourceHasFiles: Boolean = files.isNotEmpty(),
    location: String = "ALL",
): Pair<String, String>? = when {
    query.length == 1 -> "继续输入" to "至少输入 2 个字符后搜索"
    files.isEmpty() && sourceHasFiles && location != "ALL" ->
        "此位置暂无文件" to "可切换其他位置查看；这里是分类筛选，不是目录树"
    files.isEmpty() && query.isNotEmpty() -> "未找到文件" to "请尝试其他文件名或关键字"
    files.isEmpty() && status == "DELETED" -> "回收站为空" to "已删除且有恢复权限的文件会显示在这里"
    files.isEmpty() -> "暂无可用文件" to "你有权查看的企业文件会显示在这里"
    else -> null
}

internal fun fileLocationFilters(): List<Pair<String, String>> = listOf(
    "ALL" to "全部", "PERSONAL" to "个人", "TEAM" to "团队", "CHAT" to "会话",
)

internal fun filterFilesByLocation(files: List<FileLibraryItem>, location: String): List<FileLibraryItem> {
    if (location == "ALL") return files
    return files.filter { file ->
        when (location) {
            "PERSONAL" -> file.locationCode in setOf("PERSONAL", "MY_FILES")
            "CHAT" -> file.locationCode in setOf("CHAT", "CONVERSATION")
            else -> file.locationCode == location
        }
    }
}

internal fun fileSortOptions(): List<Pair<String, String>> = listOf(
    "NEWEST" to "最新", "NAME" to "名称", "SIZE" to "大小",
)

internal fun sortFiles(files: List<FileLibraryItem>, sort: String): List<FileLibraryItem> = when (sort) {
    "NAME" -> files.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.displayName })
    "SIZE" -> files.sortedByDescending { it.sizeBytes }
    else -> files.sortedByDescending { it.createdAt }
}

internal fun fileWorkspaceSummary(
    files: List<FileLibraryItem>,
    location: String,
    sort: String,
): FileWorkspaceSummary = FileWorkspaceSummary(
    visibleCount = files.size,
    totalBytes = files.sumOf { it.sizeBytes.coerceAtLeast(0) },
    locationLabel = when (location) {
        "ALL" -> "全部位置"
        "PERSONAL" -> "个人文件"
        "TEAM" -> "团队文件"
        "CHAT" -> "会话文件"
        else -> location
    },
    sortLabel = fileSortOptions().firstOrNull { it.first == sort }?.second ?: sort,
)

internal fun fileLocationLabel(location: String): String = when (location) {
    "MY_FILES", "PERSONAL" -> "个人文件"
    "CONVERSATION", "CHAT" -> "会话文件"
    "TEAM" -> "团队文件"
    "APPROVAL" -> "审批附件"
    else -> location
}

@Composable
private fun FileLocationDialog(
    title: String,
    currentName: String?,
    currentLocation: String,
    onDismiss: () -> Unit,
    onConfirm: (String?, String) -> Unit,
) {
    var name by remember(currentName) { mutableStateOf(currentName.orEmpty()) }
    var location by remember(currentLocation) {
        mutableStateOf(if (currentLocation in setOf("PERSONAL", "TEAM", "CHAT")) currentLocation else "PERSONAL")
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (currentName != null) {
                    OutlinedTextField(name, { name = it.take(255) }, Modifier.fillMaxWidth(),
                        label = { Text("副本名称") }, singleLine = true)
                }
                Text("目标位置", fontWeight = FontWeight.SemiBold)
                listOf("PERSONAL" to "个人文件", "TEAM" to "团队文件", "CHAT" to "会话文件").forEach { option ->
                    Row(
                        Modifier.fillMaxWidth().clickable { location = option.first }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(location == option.first, { location = option.first })
                        Text(option.second)
                    }
                }
                Text(if (currentName == null) "移动会改变文件分类，但不会改变版本或权限。"
                    else "副本会成为你拥有的独立文件，并保留来源版本的审计关系。",
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            Button({ onConfirm(currentName?.let { name.trim() }, location) },
                enabled = currentName == null || name.isNotBlank()) { Text("确认") }
        },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

@Composable
private fun FileConversationPicker(
    fileName: String,
    conversations: List<Conversation>,
    groups: List<GroupConversation>,
    onDismiss: () -> Unit,
    onSend: (String, Boolean) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var targetType by remember { mutableStateOf("ALL") }
    var pendingTarget by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val targets = remember(conversations, groups, query, targetType) {
        conversationTargets(conversations, groups, query, targetType)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("发送文件") },
        text = {
            Column {
                Text(fileName, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.primary)
                OutlinedTextField(query, { query = it.take(80) }, Modifier.fillMaxWidth().padding(vertical = 10.dp),
                    placeholder = { Text("搜索会话") }, leadingIcon = { Icon(Icons.Default.Search, null) },
                    singleLine = true)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    conversationTargetFilters().forEach { option ->
                        FilterChip(targetType == option.first, { targetType = option.first },
                            label = { Text(option.second) })
                    }
                }
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(targets, key = { "${it.group}:${it.id}" }) { target ->
                        ListItem(
                            headlineContent = { Text(target.title) },
                            supportingContent = { Text(if (target.group) "内部群 · ${target.memberCount ?: 0} 人" else "单聊") },
                            leadingContent = { Icon(if (target.group) Icons.Default.Group else Icons.Default.Person, null) },
                            modifier = Modifier.clickable { pendingTarget = target.id to target.group },
                        )
                    }
                    if (targets.isEmpty()) item { Text("没有匹配的可见会话", Modifier.padding(16.dp)) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
    pendingTarget?.let { target ->
        val title = (conversations.firstOrNull { !target.second && it.id == target.first }?.title
            ?: groups.firstOrNull { target.second && it.id == target.first }?.title).orEmpty()
        AlertDialog(
            onDismissRequest = { pendingTarget = null },
            title = { Text("确认发送文件？") },
            text = { Text("将“$fileName”发送到“$title”。服务端会重新校验成员资格与转发权限，并向会话成员授予受控访问。") },
            confirmButton = { Button({ pendingTarget = null; onSend(target.first, target.second) }) { Text("确认发送") } },
            dismissButton = { TextButton({ pendingTarget = null }) { Text("返回") } },
        )
    }
}

internal data class ConversationTarget(
    val id: String,
    val group: Boolean,
    val title: String,
    val memberCount: Int? = null,
)

internal fun conversationTargetFilters(): List<Pair<String, String>> = listOf(
    "ALL" to "全部", "DIRECT" to "单聊", "GROUP" to "群聊",
)

internal fun conversationTargets(
    conversations: List<Conversation>,
    groups: List<GroupConversation>,
    query: String,
    filter: String,
): List<ConversationTarget> {
    val keyword = query.trim()
    return (conversations.map { ConversationTarget(it.id, false, it.title) } +
        groups.map { ConversationTarget(it.id, true, it.title, it.memberCount) })
        .filter { target ->
            (filter == "ALL" || filter == "GROUP" && target.group || filter == "DIRECT" && !target.group) &&
                (keyword.isEmpty() || target.title.contains(keyword, ignoreCase = true))
        }
}

internal fun filePermissionLabel(permission: String): String = when (permission) {
    "VIEW", "VIEW_METADATA" -> "查看元数据"
    "PREVIEW" -> "预览"
    "DOWNLOAD" -> "下载"
    "EDIT", "EDIT_CONTENT" -> "编辑内容"
    "CREATE_VERSION" -> "上传版本"
    "RENAME" -> "重命名"
    "MOVE" -> "移动"
    "COPY" -> "复制"
    "FORWARD" -> "转发"
    "SHARE" -> "分享"
    "DELETE" -> "删除"
    "RESTORE" -> "恢复"
    "MANAGE_PERMISSIONS" -> "管理权限"
    "PURGE" -> "彻底删除"
    else -> permission
}

@Composable
private fun RenameFileDialog(currentName: String, onDismiss: () -> Unit, onRename: (String) -> Unit) {
    var name by remember(currentName) { mutableStateOf(currentName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("重命名文件") },
        text = {
            OutlinedTextField(name, { name = it.take(255) }, Modifier.fillMaxWidth(),
                label = { Text("文件名") }, singleLine = true, supportingText = { Text("${name.length}/255") })
        },
        confirmButton = {
            Button({ onRename(name) }, enabled = name.isNotBlank() && name.trim() != currentName) { Text("保存") }
        },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

private fun fileMediaIcon(mediaType: String): ImageVector = when {
    mediaType.startsWith("image/") -> Icons.Default.Image
    mediaType == "application/pdf" -> Icons.Default.PictureAsPdf
    else -> Icons.Default.Description
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AnnouncementCenter(state: MainUiState, viewModel: MainViewModel) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("ALL") }
    val visible = remember(state.announcements, query, filter) {
        filterAnnouncements(state.announcements, query, filter)
    }
    val summary = remember(state.announcements) { announcementSummary(state.announcements) }
    val sections = remember(visible) { announcementSections(visible) }
    BackHandler(onBack = viewModel::closeAnnouncements)
    Surface(Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("群公告") },
                    navigationIcon = {
                        IconButton(viewModel::closeAnnouncements) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回")
                        }
                    },
                    actions = {
                        IconButton(viewModel::loadAnnouncements) { Icon(Icons.Default.Refresh, "刷新公告") }
                    },
                )
            },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Column(Modifier.padding(16.dp)) {
                        Text(if (summary.pending == 0) "公告已全部确认" else "${summary.pending} 条公告待确认",
                            fontSize = 19.sp, fontWeight = FontWeight.Bold)
                        Text("已确认 ${summary.confirmed} 条 · 每个群展示最新一条",
                            fontSize = 11.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
                OutlinedTextField(
                    query, { query = it.take(100) }, Modifier.fillMaxWidth().padding(16.dp),
                    placeholder = { Text("搜索群名、公告或发布人") }, leadingIcon = { Icon(Icons.Default.Search, null) },
                    singleLine = true,
                )
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    announcementFilters().forEach { option ->
                        FilterChip(filter == option.first, { filter = option.first }, label = { Text(option.second) })
                    }
                }
                if (visible.isEmpty()) {
                    EmptyState(if (state.announcements.isEmpty()) "暂无群公告" else "未找到公告",
                        if (state.announcements.isEmpty()) "你所在群聊的最新公告会显示在这里" else "请调整关键词或确认状态",
                        Modifier.weight(1f))
                } else LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    sections.forEach { section ->
                        item(key = "announcement-section-${section.title}") {
                            Text("${section.title} · ${section.items.size}", fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                        }
                        items(section.items, key = { it.id }) { announcement ->
                            AnnouncementCard(announcement) { viewModel.confirmAnnouncement(announcement) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnnouncementCard(announcement: GroupAnnouncement, onConfirm: () -> Unit) {
    var expanded by rememberSaveable(announcement.id) { mutableStateOf(false) }
    val preview = announcementPreview(announcement.content, expanded)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Campaign, null, tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(announcement.groupName, fontWeight = FontWeight.SemiBold)
                    Text("${announcement.publishedByDisplayName} · ${formatAnnouncementTime(announcement.publishedAt)}",
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.outline)
                }
                if (announcement.confirmedByMe) AssistChip(onClick = {}, enabled = false,
                    label = { Text("已确认") })
            }
            Text(preview, maxLines = if (expanded) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis)
            if (announcement.content.length > 120) {
                TextButton({ expanded = !expanded }, contentPadding = PaddingValues(0.dp)) {
                    Text(if (expanded) "收起" else "展开阅读全文")
                }
            }
            HorizontalDivider()
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("${announcement.confirmedCount} 人已确认", fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                if (!announcement.confirmedByMe) {
                    Button(onConfirm) { Text("确认收到") }
                }
            }
        }
    }
}

internal fun announcementWorkbenchSubtitle(announcements: List<GroupAnnouncement>): String = when {
    announcements.isEmpty() -> "我的群公告"
    announcements.any { !it.confirmedByMe } -> "${announcements.count { !it.confirmedByMe }} 条待确认"
    else -> "${announcements.size} 条最新公告"
}

internal fun announcementFilters(): List<Pair<String, String>> = listOf(
    "ALL" to "全部", "PENDING" to "待确认", "CONFIRMED" to "已确认",
)

internal fun filterAnnouncements(
    announcements: List<GroupAnnouncement>,
    query: String,
    filter: String,
): List<GroupAnnouncement> {
    val keyword = query.trim()
    return announcements.filter { announcement ->
        (filter == "ALL" || filter == "PENDING" && !announcement.confirmedByMe ||
            filter == "CONFIRMED" && announcement.confirmedByMe) &&
            (keyword.isEmpty() || listOf(announcement.groupName, announcement.content,
                announcement.publishedByDisplayName).any { it.contains(keyword, ignoreCase = true) })
    }.sortedWith(compareBy<GroupAnnouncement> { it.confirmedByMe }.thenByDescending { it.publishedAt })
}

internal fun announcementSummary(announcements: List<GroupAnnouncement>): AnnouncementSummary = AnnouncementSummary(
    pending = announcements.count { !it.confirmedByMe },
    confirmed = announcements.count { it.confirmedByMe },
)

internal fun announcementSections(announcements: List<GroupAnnouncement>): List<AnnouncementSection> = listOfNotNull(
    announcements.filter { !it.confirmedByMe }.takeIf { it.isNotEmpty() }
        ?.let { AnnouncementSection("待确认", it.sortedByDescending(GroupAnnouncement::publishedAt)) },
    announcements.filter { it.confirmedByMe }.takeIf { it.isNotEmpty() }
        ?.let { AnnouncementSection("已确认", it.sortedByDescending(GroupAnnouncement::publishedAt)) },
)

internal fun announcementPreview(content: String, expanded: Boolean): String =
    if (expanded || content.length <= 120) content else content.take(120).trimEnd() + "…"

private fun formatAnnouncementTime(raw: String): String = runCatching {
    DateTimeFormatter.ofPattern("M月d日 HH:mm").format(Instant.parse(raw).atZone(ZoneId.systemDefault()))
}.getOrDefault(raw)

@Composable
private fun Avatar(name: String, icon: ImageVector? = null, size: Int = 46) {
    Box(Modifier.size(size.dp).clip(RoundedCornerShape((size / 3).dp)).background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center) {
        if (icon != null) Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
        else Text(name.trim().take(1).ifEmpty { "?" }, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

@Composable
private fun EmptyState(title: String, subtitle: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center) {
        Icon(Icons.Default.Forum, null, Modifier.size(52.dp), tint = MaterialTheme.colorScheme.outline)
        Text(title, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 14.dp))
        Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun RowScope.NavItem(section: HomeSection, selected: HomeSection, icon: ImageVector, label: String,
    viewModel: MainViewModel) {
    NavigationBarItem(section == selected, { viewModel.selectSection(section) }, { Icon(icon, label) }, label = { Text(label) })
}

@Composable
private fun ColumnScope.RailNavItem(
    section: HomeSection,
    selected: HomeSection,
    icon: ImageVector,
    label: String,
    viewModel: MainViewModel,
) {
    NavigationRailItem(
        selected = section == selected,
        onClick = { viewModel.selectSection(section) },
        icon = { Icon(icon, label) },
        label = { Text(label) },
    )
}

private fun sectionTitle(section: HomeSection) = when (section) {
    HomeSection.MESSAGES -> "消息"
    HomeSection.WORKBENCH -> "工作台"
    HomeSection.DIRECTORY -> "通讯录"
    HomeSection.PROFILE -> "我的"
}

private fun filterLabel(filter: ConversationFilter) = when (filter) {
    ConversationFilter.ALL -> "全部"
    ConversationFilter.UNREAD -> "未读"
    ConversationFilter.DIRECT -> "单聊"
    ConversationFilter.GROUP -> "群聊"
}
