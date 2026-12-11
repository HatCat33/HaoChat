package com.haochat.mobile

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.haochat.mobile.model.*
import com.haochat.mobile.network.HaoChatApi
import com.haochat.mobile.network.RealtimeConnection
import com.haochat.mobile.security.DeviceIdentity
import com.haochat.mobile.security.SecureSessionStore
import com.haochat.mobile.notification.NotificationSyncWorker
import com.haochat.sync.CursorSyncEngine
import com.haochat.sync.SequencedItem
import com.haochat.sync.SessionLifecyclePolicy
import com.haochat.sync.compensate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.io.OutputStream
import java.time.LocalDate
import java.time.YearMonth

enum class HomeSection { MESSAGES, WORKBENCH, DIRECTORY, PROFILE }
enum class ConversationFilter { ALL, PINNED, UNREAD, DIRECT, GROUP }
enum class ApprovalView { TASKS, MINE, WATCHING }
enum class MessageDiscoveryView { SEARCH, FAVORITES }
enum class NotificationDestination { APPROVAL, GROUP, ANNOUNCEMENT, FILE, MESSAGE, NONE }

data class PendingChallenge(val challenge: DeviceChallenge, val tenant: String, val username: String)
data class SelectedChat(val id: String, val title: String, val group: Boolean, val draft: String)
private data class ChatKey(val id: String, val group: Boolean)
private data class AttendanceLoadResult(
    val today: AttendanceToday,
    val results: List<AttendanceDailyResult>,
    val summary: AttendanceResultSummary?,
    val balances: List<LeaveBalance>,
    val requests: List<LeaveRequestSummary>,
    val types: List<LeaveType>,
    val corrections: List<AttendanceCorrectionRequest>,
    val policy: AttendanceRequestPolicy,
)
private data class HomeLoadResult(
    val conversations: List<Conversation>,
    val groups: List<GroupConversation>,
    val directory: List<DirectoryMember>,
    val departments: List<OrganizationDepartment>,
)
private data class WorkbenchLoadResult(
    val approvalTasks: List<ApprovalTask>,
    val approvalInstances: List<ApprovalSummary>,
    val approvalDefinitions: List<ApprovalDefinitionSummary>,
    val attendanceToday: AttendanceToday,
    val files: List<FileLibraryItem>,
    val announcements: List<GroupAnnouncement>,
)

internal class BusyCounter {
    private var activeOperations = 0
    val busy: Boolean get() = activeOperations > 0

    fun begin(): Boolean {
        activeOperations += 1
        return busy
    }

    fun end(): Boolean {
        activeOperations = (activeOperations - 1).coerceAtLeast(0)
        return busy
    }

    fun clear(): Boolean {
        activeOperations = 0
        return busy
    }
}

data class MainUiState(
    val restoringSession: Boolean = true,
    val session: Session? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val notice: String? = null,
    val pendingChallenge: PendingChallenge? = null,
    val identity: AccountIdentity? = null,
    val conversations: List<Conversation> = emptyList(),
    val groups: List<GroupConversation> = emptyList(),
    val directory: List<DirectoryMember> = emptyList(),
    val directoryQuery: String = "",
    val directorySearching: Boolean = false,
    val departments: List<OrganizationDepartment> = emptyList(),
    val directoryDepartmentId: String? = null,
    val selectedDirectoryMember: DirectoryMember? = null,
    val groupCandidates: List<DirectoryMember> = emptyList(),
    val groupCandidateDepartmentId: String? = null,
    val groupCandidatesLoading: Boolean = false,
    val section: HomeSection = HomeSection.MESSAGES,
    val filter: ConversationFilter = ConversationFilter.ALL,
    val selectedChat: SelectedChat? = null,
    val messages: List<ChatMessage> = emptyList(),
    val focusedMessageId: String? = null,
    val messageFocusResolved: Boolean = false,
    val files: Map<String, SecureFile> = emptyMap(),
    val notifications: List<AppNotification> = emptyList(),
    val notificationsOpen: Boolean = false,
    val approvalsOpen: Boolean = false,
    val approvalView: ApprovalView = ApprovalView.TASKS,
    val approvalTasks: List<ApprovalTask> = emptyList(),
    val approvalInstances: List<ApprovalSummary> = emptyList(),
    val watchingApprovalInstances: List<ApprovalSummary> = emptyList(),
    val selectedApproval: ApprovalInstance? = null,
    val selectedApprovalTaskId: String? = null,
    val approvalDefinitions: List<ApprovalDefinitionSummary> = emptyList(),
    val selectedApprovalDefinition: ApprovalDefinition? = null,
    val approvalDraftAttachments: List<SecureFile> = emptyList(),
    val attendanceOpen: Boolean = false,
    val attendanceToday: AttendanceToday? = null,
    val attendanceResults: List<AttendanceDailyResult> = emptyList(),
    val attendanceSummary: AttendanceResultSummary? = null,
    val attendanceMonth: String = YearMonth.now().toString(),
    val leaveBalances: List<LeaveBalance> = emptyList(),
    val leaveRequests: List<LeaveRequestSummary> = emptyList(),
    val leaveTypes: List<LeaveType> = emptyList(),
    val attendanceCorrections: List<AttendanceCorrectionRequest> = emptyList(),
    val attendanceRequestPolicy: AttendanceRequestPolicy? = null,
    val devicesOpen: Boolean = false,
    val devices: List<AccountDevice> = emptyList(),
    val fileLibraryOpen: Boolean = false,
    val fileLibraryReturnToApproval: Boolean = false,
    val fileLibrary: List<FileLibraryItem> = emptyList(),
    val fileLibraryQuery: String = "",
    val fileLibrarySearching: Boolean = false,
    val fileLibraryStatus: String = "AVAILABLE",
    val fileLibraryLocation: String = "ALL",
    val selectedLibraryFile: SecureFile? = null,
    val fileVersions: List<FileVersion> = emptyList(),
    val fileVersionsLoading: Boolean = false,
    val announcementsOpen: Boolean = false,
    val announcements: List<GroupAnnouncement> = emptyList(),
    val messageDiscoveryOpen: Boolean = false,
    val messageDiscoveryView: MessageDiscoveryView = MessageDiscoveryView.SEARCH,
    val messageDiscoveryQuery: String = "",
    val messageDiscoverySearching: Boolean = false,
    val messageDiscoveryConversationId: String? = null,
    val messageDiscoveryConversationGroup: Boolean? = null,
    val messageDiscoveryScopeTitle: String? = null,
    val messageSearchResults: List<MessageDiscoveryItem> = emptyList(),
    val favoriteMessages: List<MessageDiscoveryItem> = emptyList(),
    val favoriteMessageIds: Set<String> = emptySet(),
    val messageConfirmations: Map<String, MessageConfirmation> = emptyMap(),
    val replyingToMessageId: String? = null,
    val composeImportant: Boolean = false,
    val groupMembers: List<GroupMember> = emptyList(),
    val mentionedUserIds: Set<String> = emptySet(),
    val mentionAll: Boolean = false,
    val groupInfoOpen: Boolean = false,
    val messageSending: Boolean = false,
    val realtimeConnected: Boolean = false,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val sessions = SecureSessionStore(application)
    private val api = HaoChatApi(BuildConfig.API_BASE_URL, DeviceIdentity(application), sessions)
    private val messageEngines = mutableMapOf<ChatKey, CursorSyncEngine<ChatMessage>>()
    private val messageSyncLocks = mutableMapOf<ChatKey, Mutex>()
    private val _state = MutableStateFlow(MainUiState())
    val state: StateFlow<MainUiState> = _state.asStateFlow()
    private var appInForeground = false
    private var directorySearchJob: Job? = null
    private var fileSearchJob: Job? = null
    private var messageSearchJob: Job? = null
    private var openNotificationsWhenReady = false
    private val draftSaveJobs = mutableMapOf<ChatKey, Job>()
    private val preferenceLocks = mutableMapOf<ChatKey, Mutex>()
    private val busyCounter = BusyCounter()
    private val realtime = RealtimeConnection(api, viewModelScope,
        onConnection = { connected -> _state.value = _state.value.copy(realtimeConnected = connected) },
        onEvent = { event -> handleRealtime(event) })

    init {
        viewModelScope.launch {
            val restored = withContext(Dispatchers.IO) { sessions.load() }
            _state.value = _state.value.copy(restoringSession = false, session = restored)
            if (SessionLifecyclePolicy.shouldEnableBackgroundSync(restored != null)) {
                enableNotificationRecovery()
                consumePendingNotificationCenter()
                if (appInForeground) loadHome()
            }
        }
    }

    fun login(tenant: String, username: String, password: String) {
        if (tenant.isBlank() || username.isBlank() || password.isBlank()) {
            updateError("请完整填写企业、账号和密码")
            return
        }
        viewModelScope.launch {
            busy(true)
            try {
                val session = api.login(tenant.trim(), username.trim(), password)
                _state.value = _state.value.copy(session = session, pendingChallenge = null, error = null)
                enableNotificationRecovery()
                consumePendingNotificationCenter()
                if (appInForeground) loadHome()
            } catch (failure: ApiException) {
                if (failure.code == "DEVICE_VERIFICATION_REQUIRED" || failure.status == 428) {
                    runCatching { api.createChallenge(tenant.trim(), username.trim(), password) }
                        .onSuccess { challenge ->
                            _state.value = _state.value.copy(
                                pendingChallenge = PendingChallenge(challenge, tenant.trim(), username.trim()),
                                error = null,
                            )
                        }.onFailure(::showFailure)
                } else showFailure(failure)
            } catch (failure: Exception) { showFailure(failure) }
            finally { busy(false) }
        }
    }

    fun verifyChallenge(code: String) {
        val pending = _state.value.pendingChallenge ?: return
        if (!code.matches(Regex("[0-9]{6}"))) { updateError("请输入 6 位验证码"); return }
        viewModelScope.launch {
            busy(true)
            try {
                val session = api.verifyChallenge(pending.challenge.id, code)
                _state.value = _state.value.copy(session = session, pendingChallenge = null, error = null)
                enableNotificationRecovery()
                consumePendingNotificationCenter()
                if (appInForeground) loadHome()
            } catch (failure: Exception) { showFailure(failure) }
            finally { busy(false) }
        }
    }

    fun cancelChallenge() { _state.value = _state.value.copy(pendingChallenge = null, error = null) }

    fun loadHome() {
        viewModelScope.launch {
            busy(true)
            try {
                if (SessionLifecyclePolicy.shouldKeepRealtimeConnected(
                        hasSession = _state.value.session != null,
                        appInForeground = appInForeground,
                    )
                ) realtime.start()
                val home = coroutineScope {
                    val conversations = async { api.conversations() }
                    val groups = async { api.groups() }
                    val directory = async { api.directory() }
                    val departments = async { api.departments() }
                    HomeLoadResult(conversations.await(), groups.await(), directory.await(), departments.await())
                }
                _state.value = _state.value.copy(
                    conversations = home.conversations, groups = home.groups, directory = home.directory,
                    departments = home.departments,
                    error = null,
                )
                loadNotifications()
            } catch (failure: Exception) { showFailure(failure) }
            finally { busy(false) }
        }
    }

    fun selectSection(section: HomeSection) {
        _state.value = _state.value.copy(section = section)
        if (section == HomeSection.WORKBENCH) loadWorkbench()
        if (section == HomeSection.PROFILE) loadIdentity()
    }
    fun selectFilter(filter: ConversationFilter) { _state.value = _state.value.copy(filter = filter) }

    fun createGroup(name: String, memberIds: List<String>) {
        val clean = name.trim()
        if (clean.isEmpty() || memberIds.isEmpty()) {
            updateError("请填写群名称并选择至少一位同事")
            return
        }
        viewModelScope.launch {
            busy(true)
            try {
                val group = api.createGroup(clean, memberIds.distinct())
                _state.value = _state.value.copy(
                    groups = (_state.value.groups + group).distinctBy { it.id },
                    notice = "群聊已创建", error = null,
                )
                openGroup(group)
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    fun loadGroupCandidates(departmentId: String? = null) {
        _state.value = _state.value.copy(
            groupCandidateDepartmentId = departmentId,
            groupCandidatesLoading = true,
        )
        viewModelScope.launch {
            try {
                val members = api.directory(departmentId = departmentId)
                if (_state.value.groupCandidateDepartmentId == departmentId) {
                    _state.value = _state.value.copy(
                        groupCandidates = members.filter { it.status == "ACTIVE" },
                        groupCandidatesLoading = false,
                        error = null,
                    )
                }
            } catch (failure: Exception) {
                if (_state.value.groupCandidateDepartmentId == departmentId) {
                    _state.value = _state.value.copy(groupCandidatesLoading = false)
                    showFailure(failure)
                }
            }
        }
    }

    fun searchDirectory(query: String) {
        directorySearchJob?.cancel()
        val normalized = query.trim()
        val departmentId = _state.value.directoryDepartmentId
        _state.value = _state.value.copy(directoryQuery = normalized)
        directorySearchJob = viewModelScope.launch {
            delay(300)
            _state.value = _state.value.copy(directorySearching = true)
            try {
                val members = api.directory(normalized.takeIf(String::isNotEmpty), departmentId)
                if (_state.value.directoryQuery == normalized && _state.value.directoryDepartmentId == departmentId) {
                    _state.value = _state.value.copy(directory = members, directorySearching = false, error = null)
                }
            } catch (failure: Exception) {
                if (_state.value.directoryQuery == normalized && _state.value.directoryDepartmentId == departmentId) {
                    _state.value = _state.value.copy(directorySearching = false)
                    showFailure(failure)
                }
            }
        }
    }

    fun selectDirectoryDepartment(departmentId: String?) {
        if (departmentId == _state.value.directoryDepartmentId) return
        directorySearchJob?.cancel()
        _state.value = _state.value.copy(
            directoryDepartmentId = departmentId, directoryQuery = "", directorySearching = true,
        )
        directorySearchJob = viewModelScope.launch {
            try {
                val members = api.directory(departmentId = departmentId)
                if (_state.value.directoryDepartmentId == departmentId) {
                    _state.value = _state.value.copy(directory = members, directorySearching = false, error = null)
                }
            } catch (failure: Exception) {
                if (_state.value.directoryDepartmentId == departmentId) {
                    _state.value = _state.value.copy(directorySearching = false)
                    showFailure(failure)
                }
            }
        }
    }

    fun updateConversationPreference(id: String, group: Boolean, pinned: Boolean? = null, muted: Boolean? = null) {
        viewModelScope.launch {
            persistConversationPreference(ChatKey(id, group), pinned, muted)
        }
    }

    fun updateConversationDraft(draft: String) {
        val chat = _state.value.selectedChat ?: return
        val value = draft.take(4000)
        val key = ChatKey(chat.id, chat.group)
        updateLocalDraft(key, value)
        draftSaveJobs.remove(key)?.cancel()
        draftSaveJobs[key] = viewModelScope.launch {
            delay(500)
            persistConversationPreference(key)
            draftSaveJobs.remove(key)
        }
    }

    fun openConversation(conversation: Conversation) = openConversation(conversation, null)

    private fun openConversation(conversation: Conversation, focusedMessageId: String?) {
        _state.value = _state.value.copy(selectedChat = SelectedChat(conversation.id, conversation.title, false, conversation.draft),
            messages = emptyList(), messageConfirmations = emptyMap(), replyingToMessageId = null,
            composeImportant = false, groupMembers = emptyList(), mentionedUserIds = emptySet(),
            mentionAll = false, focusedMessageId = focusedMessageId, messageFocusResolved = false, error = null)
        viewModelScope.launch { syncChat(conversation.id, false) }
    }

    fun openGroup(group: GroupConversation) = openGroup(group, null)

    private fun openGroup(group: GroupConversation, focusedMessageId: String?) {
        _state.value = _state.value.copy(selectedChat = SelectedChat(group.id, group.title, true, group.draft),
            messages = emptyList(), messageConfirmations = emptyMap(), replyingToMessageId = null,
            composeImportant = false, groupMembers = emptyList(), mentionedUserIds = emptySet(),
            mentionAll = false, focusedMessageId = focusedMessageId, messageFocusResolved = false, error = null)
        viewModelScope.launch {
            try {
                val members = coroutineScope {
                    val sync = async { syncChat(group.id, true) }
                    val loadedMembers = async { api.groupMembers(group.id) }
                    sync.await()
                    loadedMembers.await()
                }
                if (_state.value.selectedChat?.let { it.id == group.id && it.group } == true) {
                    _state.value = _state.value.copy(groupMembers = members, error = null)
                }
            } catch (failure: Exception) {
                showFailure(failure)
            }
        }
    }

    fun openDirectoryMember(member: DirectoryMember) {
        _state.value = _state.value.copy(selectedDirectoryMember = member)
    }

    fun closeDirectoryMember() {
        _state.value = _state.value.copy(selectedDirectoryMember = null)
    }

    fun startDirectoryConversation(member: DirectoryMember) {
        _state.value = _state.value.copy(selectedDirectoryMember = null)
        val current = _state.value
        if (member.id == current.session?.userId) {
            updateError("不能与自己发起单聊")
            return
        }
        current.conversations.firstOrNull { it.peerUserId == member.id }?.let {
            openConversation(it)
            return
        }
        viewModelScope.launch {
            busy(true)
            try {
                val conversation = api.openConversation(member.id)
                _state.value = _state.value.copy(
                    conversations = (_state.value.conversations + conversation).distinctBy { it.id },
                    selectedChat = SelectedChat(conversation.id, conversation.title, false, conversation.draft),
                    messages = emptyList(), replyingToMessageId = null, composeImportant = false,
                    groupMembers = emptyList(), mentionedUserIds = emptySet(), mentionAll = false,
                    focusedMessageId = null, messageFocusResolved = false, error = null,
                )
                syncChat(conversation.id, false)
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    fun closeConversation() {
        _state.value = _state.value.copy(selectedChat = null, messages = emptyList(), messageConfirmations = emptyMap(),
            replyingToMessageId = null, composeImportant = false, groupMembers = emptyList(),
            mentionedUserIds = emptySet(), mentionAll = false, groupInfoOpen = false,
            focusedMessageId = null, messageFocusResolved = false)
        if (appInForeground && _state.value.session != null) loadHome()
    }

    fun sendMessage(content: String) {
        if (_state.value.messageSending) return
        val chat = _state.value.selectedChat ?: return
        val clean = content.trim()
        if (clean.isEmpty()) return
        val replyToMessageId = _state.value.replyingToMessageId
        val important = _state.value.composeImportant
        val mentions = _state.value.mentionedUserIds.toList()
        val mentionAll = _state.value.mentionAll
        _state.value = _state.value.copy(messageSending = true, error = null)
        viewModelScope.launch {
            try {
                val sent = if (chat.group) api.sendGroupMessage(
                    chat.id, clean, replyToMessageId, important, mentions, mentionAll,
                )
                    else api.sendMessage(chat.id, clean, replyToMessageId, important)
                mergeMessages(chat.id, chat.group, listOf(sent))
                if (_state.value.replyingToMessageId == replyToMessageId) {
                    _state.value = _state.value.copy(replyingToMessageId = null)
                }
                if (_state.value.composeImportant == important) {
                    _state.value = _state.value.copy(composeImportant = false)
                }
                if (_state.value.mentionedUserIds == mentions.toSet()) {
                    _state.value = _state.value.copy(mentionedUserIds = emptySet())
                }
                if (_state.value.mentionAll == mentionAll) _state.value = _state.value.copy(mentionAll = false)
                val latest = _state.value.selectedChat
                if (latest?.id == chat.id && latest.group == chat.group && latest.draft.trim() == clean) {
                    val key = ChatKey(chat.id, chat.group)
                    draftSaveJobs.remove(key)?.cancel()
                    updateLocalDraft(key, "")
                    persistConversationPreference(key)
                }
            } catch (failure: Exception) { showFailure(failure) }
            finally { _state.value = _state.value.copy(messageSending = false) }
        }
    }

    fun replyToMessage(messageId: String) {
        if (_state.value.messages.any { it.id == messageId && it.recalledAt == null }) {
            _state.value = _state.value.copy(replyingToMessageId = messageId)
        }
    }

    fun cancelMessageReply() { _state.value = _state.value.copy(replyingToMessageId = null) }

    fun toggleComposeImportant() {
        _state.value = _state.value.copy(composeImportant = !_state.value.composeImportant)
    }

    fun toggleMention(userId: String) {
        val current = _state.value.mentionedUserIds
        _state.value = _state.value.copy(
            mentionedUserIds = if (userId in current) current - userId else current + userId,
            mentionAll = false,
        )
    }

    fun toggleMentionAll() {
        val chat = _state.value.selectedChat?.takeIf { it.group } ?: return
        val role = _state.value.groups.firstOrNull { it.id == chat.id }?.role
        if (role !in setOf("OWNER", "ADMIN")) {
            updateError("只有群主或管理员可以提醒所有人")
            return
        }
        _state.value = _state.value.copy(
            mentionAll = !_state.value.mentionAll, mentionedUserIds = emptySet(),
        )
    }

    fun clearMentions() { _state.value = _state.value.copy(
        mentionedUserIds = emptySet(), mentionAll = false,
    ) }

    fun openGroupInfo() {
        if (_state.value.selectedChat?.group == true) _state.value = _state.value.copy(groupInfoOpen = true)
    }

    fun closeGroupInfo() { _state.value = _state.value.copy(groupInfoOpen = false) }

    fun updateGroupProfile(name: String, description: String) {
        val chat = _state.value.selectedChat?.takeIf { it.group } ?: return
        val cleanName = name.trim()
        if (cleanName.isEmpty()) {
            updateError("群名称不能为空")
            return
        }
        viewModelScope.launch {
            busy(true)
            try {
                val updated = api.updateGroupProfile(chat.id, cleanName, description.trim())
                _state.value = _state.value.copy(
                    groups = _state.value.groups.map { if (it.id == updated.id) updated else it },
                    selectedChat = chat.copy(title = updated.title),
                    notice = "群资料已更新", error = null,
                )
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    fun updateGroupPolicy(muteAll: Boolean, memberListVisibility: String) {
        val chat = _state.value.selectedChat?.takeIf { it.group } ?: return
        if (memberListVisibility !in setOf("ALL_MEMBERS", "MANAGERS_ONLY")) {
            updateError("成员列表可见范围无效")
            return
        }
        viewModelScope.launch {
            busy(true)
            try {
                val updated = api.updateGroupPolicy(chat.id, muteAll, memberListVisibility)
                _state.value = _state.value.copy(
                    groups = _state.value.groups.map { if (it.id == updated.id) updated else it },
                    groupMembers = api.groupMembers(chat.id),
                    notice = "群治理策略已更新", error = null,
                )
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    fun inviteGroupMembers(userIds: List<String>) {
        val chat = _state.value.selectedChat?.takeIf { it.group } ?: return
        val existing = _state.value.groupMembers.mapTo(mutableSetOf()) { it.userId }
        val invited = userIds.filterNot { it in existing }.distinct()
        if (invited.isEmpty()) {
            updateError("请选择尚未入群的同事")
            return
        }
        viewModelScope.launch {
            busy(true)
            try {
                val members = api.inviteGroupMembers(chat.id, invited)
                _state.value = _state.value.copy(
                    groupMembers = members,
                    groups = _state.value.groups.map {
                        if (it.id == chat.id) it.copy(memberCount = members.size) else it
                    },
                    notice = "成员已加入群聊", error = null,
                )
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    fun removeGroupMember(userId: String) = mutateGroupMembership("成员已移出群聊") { groupId ->
        api.removeGroupMember(groupId, userId)
    }

    fun changeGroupMemberRole(userId: String, role: String) = mutateGroupMembership(
        if (role == "ADMIN") "已设为管理员" else "已取消管理员",
    ) { groupId -> api.changeGroupMemberRole(groupId, userId, role) }

    fun transferGroupOwner(userId: String) = mutateGroupMembership("群主已转让") { groupId ->
        api.transferGroupOwner(groupId, userId)
    }

    fun updateGroupMemberMute(userId: String, mutedUntil: String?) = mutateGroupMembership(
        if (mutedUntil == null) "成员禁言已解除" else "成员已禁言 24 小时",
    ) { groupId -> api.updateGroupMemberMute(groupId, userId, mutedUntil) }

    fun leaveCurrentGroup() = exitGroup("已退出群聊") { groupId -> api.leaveGroup(groupId) }

    fun dissolveCurrentGroup() = exitGroup("群聊已解散") { groupId -> api.dissolveGroup(groupId) }

    private fun mutateGroupMembership(success: String, action: suspend (String) -> Unit) {
        val groupId = _state.value.selectedChat?.takeIf { it.group }?.id ?: return
        viewModelScope.launch {
            busy(true)
            try {
                action(groupId)
                val groups = api.groups()
                _state.value = _state.value.copy(
                    groups = groups, groupMembers = api.groupMembers(groupId), notice = success, error = null,
                )
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    private fun exitGroup(success: String, action: suspend (String) -> Unit) {
        val groupId = _state.value.selectedChat?.takeIf { it.group }?.id ?: return
        viewModelScope.launch {
            busy(true)
            try {
                action(groupId)
                _state.value = _state.value.copy(
                    selectedChat = null, groupInfoOpen = false, groupMembers = emptyList(),
                    groups = api.groups(), focusedMessageId = null, messageFocusResolved = false,
                    notice = success, error = null,
                )
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    fun publishGroupAnnouncement(content: String) {
        val chat = _state.value.selectedChat?.takeIf { it.group } ?: return
        val clean = content.trim()
        if (clean.isEmpty()) {
            updateError("公告内容不能为空")
            return
        }
        viewModelScope.launch {
            busy(true)
            try {
                val announcement = api.publishAnnouncement(chat.id, chat.title, clean)
                _state.value = _state.value.copy(
                    announcements = listOf(announcement) + _state.value.announcements.filterNot {
                        it.groupId == chat.id
                    },
                    notice = "群公告已发布", error = null,
                )
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    fun editMessage(messageId: String, content: String) {
        val chat = _state.value.selectedChat ?: return
        val clean = content.trim()
        if (clean.isEmpty()) {
            updateError("消息内容不能为空")
            return
        }
        viewModelScope.launch {
            try {
                val updated = api.editMessage(chat.id, messageId, clean, chat.group)
                mergeMessages(chat.id, chat.group, listOf(updated))
            } catch (failure: Exception) {
                showFailure(failure)
            }
        }
    }

    fun recallMessage(messageId: String) {
        val chat = _state.value.selectedChat ?: return
        viewModelScope.launch {
            try {
                val updated = api.recallMessage(chat.id, messageId, chat.group)
                mergeMessages(chat.id, chat.group, listOf(updated))
                _state.value = _state.value.copy(
                    replyingToMessageId = _state.value.replyingToMessageId.takeUnless { it == messageId },
                    favoriteMessageIds = _state.value.favoriteMessageIds - messageId,
                )
            } catch (failure: Exception) {
                showFailure(failure)
            }
        }
    }

    fun forwardMessage(messageId: String, targetId: String, targetGroup: Boolean) {
        val source = _state.value.selectedChat ?: return
        viewModelScope.launch {
            try {
                api.forwardMessage(source.id, source.group, messageId, targetId, targetGroup)
                if (source.id == targetId && source.group == targetGroup) syncChat(targetId, targetGroup)
                else loadHome()
                _state.value = _state.value.copy(notice = "消息已安全转发")
            } catch (failure: Exception) {
                showFailure(failure)
            }
        }
    }

    fun sendFile(name: String, mediaType: String, bytes: ByteArray) {
        val chat = _state.value.selectedChat ?: return
        viewModelScope.launch {
            busy(true)
            try {
                val file = api.uploadFile(name, mediaType, bytes)
                val sent = api.sendFileMessage(chat.id, chat.group, file.id)
                _state.value = _state.value.copy(files = _state.value.files + (file.id to file))
                mergeMessages(chat.id, chat.group, listOf(sent))
            } catch (failure: Exception) { showFailure(failure) }
            finally { busy(false) }
        }
    }

    fun toggleMessageFavorite(messageId: String) {
        val chat = _state.value.selectedChat ?: return
        val wasFavorite = messageId in _state.value.favoriteMessageIds
        viewModelScope.launch {
            try {
                if (wasFavorite) api.unfavoriteMessage(chat.id, messageId, chat.group)
                else api.favoriteMessage(chat.id, messageId, chat.group)
                val ids = if (wasFavorite) _state.value.favoriteMessageIds - messageId
                    else _state.value.favoriteMessageIds + messageId
                _state.value = _state.value.copy(favoriteMessageIds = ids, error = null)
                if (_state.value.messageDiscoveryOpen) loadFavoriteMessages()
            } catch (failure: Exception) {
                showFailure(failure)
            }
        }
    }

    fun confirmImportantMessage(messageId: String) {
        val chat = _state.value.selectedChat ?: return
        viewModelScope.launch {
            try {
                val confirmation = api.confirmImportant(chat.id, messageId, chat.group)
                _state.value = _state.value.copy(
                    messageConfirmations = _state.value.messageConfirmations + (messageId to confirmation),
                    error = null,
                )
            } catch (failure: Exception) {
                showFailure(failure)
            }
        }
    }

    fun loadFile(fileId: String) {
        if (_state.value.files.containsKey(fileId)) return
        viewModelScope.launch {
            runCatching { api.fileMetadata(fileId) }
                .onSuccess { _state.value = _state.value.copy(files = _state.value.files + (fileId to it)) }
                .onFailure(::showFailure)
        }
    }

    suspend fun writeFileContent(
        fileId: String,
        action: String,
        output: OutputStream,
        maximumBytes: Long,
    ): FileTransfer = api.writeFileContent(fileId, action, output, maximumBytes)

    fun loadNotifications() {
        viewModelScope.launch {
            runCatching { api.notifications() }
                .onSuccess { _state.value = _state.value.copy(notifications = it, error = null) }
                .onFailure(::showFailure)
        }
    }

    fun openNotifications() {
        _state.value = _state.value.copy(notificationsOpen = true)
        loadNotifications()
    }

    fun closeNotifications() { _state.value = _state.value.copy(notificationsOpen = false) }

    fun markAllNotificationsRead() {
        viewModelScope.launch {
            runCatching { api.markAllNotificationsRead(); api.notifications() }
                .onSuccess { _state.value = _state.value.copy(notifications = it) }
                .onFailure(::showFailure)
        }
    }

    fun markNotificationRead(notificationId: String) {
        viewModelScope.launch {
            runCatching { api.markNotificationRead(notificationId); api.notifications() }
                .onSuccess { _state.value = _state.value.copy(notifications = it, error = null) }
                .onFailure(::showFailure)
        }
    }

    fun requestNotificationCenter() {
        openNotificationsWhenReady = true
        consumePendingNotificationCenter()
    }

    private fun consumePendingNotificationCenter() {
        if (openNotificationsWhenReady && _state.value.session != null) {
            openNotificationsWhenReady = false
            openNotifications()
        }
    }

    fun openNotification(notification: AppNotification) {
        viewModelScope.launch {
            busy(true)
            try {
                if (notification.readAt == null) api.markNotificationRead(notification.id)
                when (notificationDestination(notification.resourceType)) {
                    NotificationDestination.APPROVAL -> {
                        val (detail, tasks, mine) = coroutineScope {
                            val detail = async { api.approvalInstance(notification.resourceId) }
                            val tasks = async { api.approvalTasks() }
                            val mine = async { api.approvalInstances() }
                            Triple(detail.await(), tasks.await(), mine.await())
                        }
                        _state.value = _state.value.copy(
                            notificationsOpen = false, approvalsOpen = true,
                            selectedApproval = detail,
                            selectedApprovalTaskId = tasks.firstOrNull {
                                it.instanceId == notification.resourceId && it.status == "PENDING"
                            }?.id,
                            approvalTasks = tasks, approvalInstances = mine,
                            notifications = markNotificationReadLocally(notification.id), error = null,
                        )
                    }
                    NotificationDestination.GROUP -> {
                        val groups = api.groups()
                        val group = groups.firstOrNull { it.id == notification.resourceId }
                            ?: throw IllegalStateException("该群聊已不可访问")
                        _state.value = _state.value.copy(
                            notificationsOpen = false, groups = groups,
                            notifications = markNotificationReadLocally(notification.id),
                        )
                        openGroup(group)
                    }
                    NotificationDestination.ANNOUNCEMENT -> {
                        _state.value = _state.value.copy(
                            notificationsOpen = false,
                            notifications = markNotificationReadLocally(notification.id),
                        )
                        openAnnouncements()
                    }
                    NotificationDestination.FILE -> {
                        _state.value = _state.value.copy(
                            notificationsOpen = false, fileLibraryOpen = true,
                            fileLibraryStatus = "AVAILABLE", selectedLibraryFile = null,
                            notifications = markNotificationReadLocally(notification.id),
                        )
                        openLibraryFile(notification.resourceId)
                    }
                    NotificationDestination.MESSAGE -> {
                        _state.value = _state.value.copy(
                            notificationsOpen = false, messageDiscoveryOpen = true,
                            messageDiscoveryView = MessageDiscoveryView.SEARCH,
                            messageDiscoveryConversationId = null,
                            messageDiscoveryConversationGroup = null,
                            messageDiscoveryScopeTitle = null,
                            notifications = markNotificationReadLocally(notification.id),
                            notice = "已打开消息检索；当前通知未提供会话标识，未进行不可靠跳转",
                        )
                    }
                    NotificationDestination.NONE -> {
                        _state.value = _state.value.copy(
                            notifications = api.notifications(), notice = "通知已标记为已读", error = null,
                        )
                    }
                }
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    private fun markNotificationReadLocally(id: String): List<AppNotification> =
        _state.value.notifications.map {
            if (it.id == id) it.copy(readAt = java.time.Instant.now().toString()) else it
        }

    fun openApprovals() {
        _state.value = _state.value.copy(approvalsOpen = true, selectedApproval = null)
        loadApprovals()
    }

    fun closeApprovals() {
        if (_state.value.selectedApproval != null) {
            _state.value = _state.value.copy(selectedApproval = null, selectedApprovalTaskId = null)
        } else {
            _state.value = _state.value.copy(approvalsOpen = false)
        }
    }

    fun selectApprovalView(view: ApprovalView) {
        _state.value = _state.value.copy(approvalView = view, selectedApproval = null, selectedApprovalTaskId = null)
        if (view == ApprovalView.WATCHING) loadWatchingApprovals()
    }

    private fun loadWatchingApprovals() {
        viewModelScope.launch {
            busy(true)
            try {
                _state.value = _state.value.copy(
                    watchingApprovalInstances = api.approvalInstances("WATCHING"), error = null,
                )
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    fun loadApprovals() {
        viewModelScope.launch {
            busy(true)
            try {
                val (tasks, mine, definitions) = coroutineScope {
                    val tasks = async { api.approvalTasks() }
                    val mine = async { api.approvalInstances() }
                    val definitions = async { api.approvalDefinitions() }
                    Triple(tasks.await(), mine.await(), definitions.await())
                }
                _state.value = _state.value.copy(
                    approvalTasks = tasks,
                    approvalInstances = mine,
                    approvalDefinitions = definitions.filter { it.status == "PUBLISHED" },
                    error = null,
                )
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    private fun loadWorkbench() {
        viewModelScope.launch {
            busy(true)
            try {
                val snapshot = coroutineScope {
                    val tasks = async { api.approvalTasks() }
                    val mine = async { api.approvalInstances() }
                    val definitions = async { api.approvalDefinitions() }
                    val attendance = async { api.attendanceToday() }
                    val files = async { api.fileLibrary() }
                    val announcements = _state.value.groups.map { group ->
                        async { api.latestAnnouncement(group.id, group.title) }
                    }
                    WorkbenchLoadResult(
                        approvalTasks = tasks.await(),
                        approvalInstances = mine.await(),
                        approvalDefinitions = definitions.await(),
                        attendanceToday = attendance.await(),
                        files = files.await(),
                        announcements = announcements.awaitAll().filterNotNull().sortedByDescending { it.publishedAt },
                    )
                }
                _state.value = _state.value.copy(
                    approvalTasks = snapshot.approvalTasks,
                    approvalInstances = snapshot.approvalInstances,
                    approvalDefinitions = snapshot.approvalDefinitions.filter { it.status == "PUBLISHED" },
                    attendanceToday = snapshot.attendanceToday,
                    fileLibrary = snapshot.files,
                    announcements = snapshot.announcements,
                    error = null,
                )
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    fun openApproval(instanceId: String, taskId: String? = null) {
        viewModelScope.launch {
            busy(true)
            try {
                _state.value = _state.value.copy(
                    selectedApproval = api.approvalInstance(instanceId),
                    selectedApprovalTaskId = taskId,
                    error = null,
                )
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    fun openAttendanceApproval(instanceId: String) {
        _state.value = _state.value.copy(attendanceOpen = false, approvalsOpen = true,
            selectedApproval = null, selectedApprovalTaskId = null)
        openApproval(instanceId)
    }

    fun loadApprovalDefinition(definitionId: String) {
        viewModelScope.launch {
            busy(true)
            try {
                _state.value = _state.value.copy(
                    selectedApprovalDefinition = api.approvalDefinition(definitionId),
                    approvalDraftAttachments = emptyList(), error = null,
                )
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    fun closeApprovalDefinition() { _state.value = _state.value.copy(
        selectedApprovalDefinition = null, approvalDraftAttachments = emptyList(),
    ) }

    fun uploadApprovalAttachment(name: String, mediaType: String, bytes: ByteArray) {
        if (_state.value.approvalDraftAttachments.size >= 10) {
            updateError("审批附件不能超过 10 个")
            return
        }
        viewModelScope.launch {
            busy(true)
            try {
                val file = api.uploadFile(name, mediaType, bytes)
                _state.value = _state.value.copy(
                    approvalDraftAttachments = (_state.value.approvalDraftAttachments + file)
                        .distinctBy { it.id }.take(10),
                    notice = "附件已安全上传", error = null,
                )
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    fun removeApprovalDraftAttachment(fileId: String) {
        _state.value = _state.value.copy(
            approvalDraftAttachments = _state.value.approvalDraftAttachments.filterNot { it.id == fileId },
            notice = "已从本次申请移除；安全文件库中的原文件仍保留",
        )
    }

    fun submitApproval(title: String, values: Map<String, String>) {
        val definition = _state.value.selectedApprovalDefinition ?: return
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) {
            updateError("请填写申请标题")
            return
        }
        val invalid = validateApprovalForm(definition.fields, values)
        if (invalid != null) {
            updateError(invalid)
            return
        }
        viewModelScope.launch {
            busy(true)
            try {
                val submitted = api.submitApproval(
                    definition.id, cleanTitle, values.mapValues { it.value.trim() },
                    _state.value.approvalDraftAttachments.map { it.id },
                )
                _state.value = _state.value.copy(
                    selectedApprovalDefinition = null,
                    approvalDraftAttachments = emptyList(),
                    selectedApproval = submitted,
                    selectedApprovalTaskId = null,
                    approvalInstances = api.approvalInstances(),
                    notice = "申请已提交", error = null,
                )
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    fun openApprovalAttachment(attachment: ApprovalAttachment) {
        _state.value = _state.value.copy(
            fileLibraryOpen = true,
            fileLibraryReturnToApproval = true,
            selectedLibraryFile = SecureFile(
                attachment.fileId, attachment.displayName, attachment.mediaType, attachment.sizeBytes,
                attachment.previewSupported, attachment.permissions,
            ),
            fileVersions = emptyList(), fileVersionsLoading = true,
        )
        viewModelScope.launch {
            try {
                _state.value = _state.value.copy(
                    fileVersions = api.fileVersions(attachment.fileId), fileVersionsLoading = false,
                    error = null,
                )
            } catch (failure: Exception) {
                _state.value = _state.value.copy(fileVersionsLoading = false)
                showFailure(failure)
            }
        }
    }

    fun decideApproval(decision: String, opinion: String) {
        val taskId = _state.value.selectedApprovalTaskId ?: return
        val clean = opinion.trim()
        if (clean.isEmpty()) {
            updateError("请填写审批意见")
            return
        }
        mutateApproval(if (decision == "APPROVE") "审批已同意" else "审批已拒绝") {
            api.decideApproval(taskId, decision, clean)
        }
    }

    fun withdrawApproval(reason: String) {
        val instance = _state.value.selectedApproval ?: return
        val clean = reason.trim()
        if (clean.isEmpty()) {
            updateError("请填写撤回原因")
            return
        }
        mutateApproval("申请已撤回") { api.withdrawApproval(instance.id, clean) }
    }

    fun remindApproval() {
        val instance = _state.value.selectedApproval ?: return
        mutateApproval("催办提醒已发送") { api.remindApproval(instance.id) }
    }

    fun transferApproval(userId: String, reason: String) {
        val taskId = _state.value.selectedApprovalTaskId ?: return
        val clean = reason.trim()
        if (clean.isEmpty()) {
            updateError("请填写转交原因")
            return
        }
        mutateApproval("审批待办已转交") { api.transferApproval(taskId, userId, clean) }
    }

    fun returnApproval(reason: String) {
        val taskId = _state.value.selectedApprovalTaskId ?: return
        val clean = reason.trim()
        if (clean.isEmpty()) {
            updateError("请填写退回原因")
            return
        }
        mutateApproval("审批已退回上一步") { api.returnApproval(taskId, clean) }
    }

    fun countersignApproval(userId: String, reason: String) {
        val taskId = _state.value.selectedApprovalTaskId ?: return
        val clean = reason.trim()
        if (clean.isEmpty()) {
            updateError("请填写加签原因")
            return
        }
        mutateApproval("加签处理人已添加") { api.countersignApproval(taskId, userId, clean) }
    }

    private fun mutateApproval(success: String, action: suspend () -> ApprovalInstance) {
        viewModelScope.launch {
            busy(true)
            try {
                val updated = action()
                val tasks = api.approvalTasks()
                val mine = api.approvalInstances()
                _state.value = _state.value.copy(
                    selectedApproval = updated,
                    selectedApprovalTaskId = null,
                    approvalTasks = tasks,
                    approvalInstances = mine,
                    notice = success,
                    error = null,
                )
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    fun openAttendance() {
        _state.value = _state.value.copy(attendanceOpen = true)
        loadAttendance()
    }

    fun closeAttendance() { _state.value = _state.value.copy(attendanceOpen = false) }

    fun loadAttendance() {
        viewModelScope.launch {
            busy(true)
            try {
                val data = coroutineScope {
                    val currentDate = LocalDate.now()
                    val selectedMonth = runCatching { YearMonth.parse(_state.value.attendanceMonth) }
                        .getOrDefault(YearMonth.from(currentDate))
                    val monthStart = selectedMonth.atDay(1)
                    val monthEnd = if (selectedMonth == YearMonth.from(currentDate)) currentDate
                        else selectedMonth.atEndOfMonth()
                    val today = async { api.attendanceToday() }
                    val results = async { api.attendanceResults(monthStart, monthEnd) }
                    val summary = async { api.attendanceSummary(monthStart, monthEnd) }
                    val balances = async { api.leaveBalances() }
                    val requests = async { api.leaveRequests() }
                    val types = async { api.leaveTypes() }
                    val corrections = async { api.correctionRequests() }
                    val policy = async { api.attendanceRequestPolicy() }
                    AttendanceLoadResult(
                        today.await(), results.await(), summary.await(), balances.await(), requests.await(), types.await(),
                        corrections.await(), policy.await(),
                    )
                }
                _state.value = _state.value.copy(
                    attendanceToday = data.today,
                    attendanceResults = data.results,
                    attendanceSummary = data.summary,
                    leaveBalances = data.balances,
                    leaveRequests = data.requests,
                    leaveTypes = data.types.filter { it.status == "ACTIVE" },
                    attendanceCorrections = data.corrections,
                    attendanceRequestPolicy = data.policy,
                    error = null,
                )
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    fun changeAttendanceMonth(offset: Long) {
        val currentMonth = YearMonth.now()
        val selected = runCatching { YearMonth.parse(_state.value.attendanceMonth) }.getOrDefault(currentMonth)
        val target = selected.plusMonths(offset).coerceAtMost(currentMonth)
        if (target == selected) return
        _state.value = _state.value.copy(attendanceMonth = target.toString())
        viewModelScope.launch {
            busy(true)
            try {
                val today = LocalDate.now()
                val from = target.atDay(1)
                val to = if (target == currentMonth) today else target.atEndOfMonth()
                val period = coroutineScope {
                    val results = async { api.attendanceResults(from, to) }
                    val summary = async { api.attendanceSummary(from, to) }
                    results.await() to summary.await()
                }
                if (_state.value.attendanceMonth == target.toString()) {
                    _state.value = _state.value.copy(
                        attendanceResults = period.first, attendanceSummary = period.second, error = null,
                    )
                }
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    fun returnToCurrentAttendanceMonth() {
        val current = YearMonth.now()
        val selected = runCatching { YearMonth.parse(_state.value.attendanceMonth) }.getOrDefault(current)
        val offset = (current.year - selected.year) * 12L + current.monthValue - selected.monthValue
        if (offset > 0) changeAttendanceMonth(offset)
    }

    fun applyLeave(
        leaveTypeId: String,
        startDate: String,
        endDate: String,
        durationUnit: String,
        requestedMinutes: Int?,
        reason: String,
        approvalDefinitionId: String,
    ) {
        val error = validateLeaveApplication(startDate, endDate, durationUnit, requestedMinutes, reason)
        if (error != null) {
            updateError(error)
            return
        }
        mutateAttendance("请假申请已提交") {
            api.applyLeave(leaveTypeId, startDate, endDate, durationUnit, requestedMinutes,
                reason.trim(), approvalDefinitionId)
        }
    }

    fun applyAttendanceCorrection(
        date: String,
        requestType: String,
        requestedStatusCode: String,
        reason: String,
        approvalDefinitionId: String,
    ) {
        val error = validateAttendanceCorrection(date, reason)
        if (error != null) {
            updateError(error)
            return
        }
        mutateAttendance(if (requestType == "CLOCK_CORRECTION") "补卡申请已提交" else "考勤申诉已提交") {
            api.applyAttendanceCorrection(date, requestType, requestedStatusCode, reason.trim(), approvalDefinitionId)
        }
    }

    fun clockAttendance(
        clockType: String,
        method: String,
        wifiIdentifier: String?,
        latitude: Double?,
        longitude: Double?,
        locationLabel: String?,
        note: String,
        privacyAcknowledged: Boolean,
    ) {
        val error = validateAttendanceClock(
            clockType, method, wifiIdentifier, latitude, longitude, locationLabel, privacyAcknowledged,
        )
        if (error != null) {
            updateError(error)
            return
        }
        viewModelScope.launch {
            busy(true)
            try {
                _state.value = _state.value.copy(
                    attendanceToday = api.clockAttendance(
                        clockType, method, wifiIdentifier?.trim(), latitude, longitude,
                        locationLabel?.trim(), note.trim(), privacyAcknowledged,
                    ),
                    notice = if (clockType == "IN") "上班打卡成功" else "下班打卡成功",
                    error = null,
                )
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    fun cancelApprovedLeave(leaveRequestId: String, reason: String) {
        val clean = reason.trim()
        if (clean.isEmpty()) {
            updateError("请填写销假原因")
            return
        }
        viewModelScope.launch {
            busy(true)
            try {
                api.cancelApprovedLeave(leaveRequestId, clean)
                _state.value = _state.value.copy(
                    leaveRequests = api.leaveRequests(), leaveBalances = api.leaveBalances(),
                    notice = "销假成功，余额已由服务端恢复", error = null,
                )
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    private fun mutateAttendance(success: String, action: suspend () -> Any) {
        viewModelScope.launch {
            busy(true)
            try {
                action()
                val requests = api.leaveRequests()
                val corrections = api.correctionRequests()
                _state.value = _state.value.copy(
                    leaveRequests = requests,
                    attendanceCorrections = corrections,
                    notice = success,
                    error = null,
                )
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    fun openDevices() {
        _state.value = _state.value.copy(devicesOpen = true)
        loadDevices()
    }

    fun loadIdentity() {
        viewModelScope.launch {
            busy(true)
            try {
                val profile = coroutineScope {
                    val identity = async { api.identity() }
                    val devices = async { api.devices() }
                    identity.await() to devices.await()
                }
                _state.value = _state.value.copy(
                    identity = profile.first,
                    devices = profile.second,
                    error = null,
                )
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    fun closeDevices() { _state.value = _state.value.copy(devicesOpen = false) }

    fun loadDevices() {
        viewModelScope.launch {
            busy(true)
            try {
                _state.value = _state.value.copy(devices = api.devices(), error = null)
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    fun remoteLogoutDevice(deviceId: String) {
        mutateDevice("已远程退出该设备") { api.remoteLogoutDevice(deviceId) }
    }

    fun changeDeviceStatus(deviceId: String, disabled: Boolean) {
        mutateDevice(if (disabled) "设备已禁用" else "设备已恢复") {
            api.changeDeviceStatus(deviceId, disabled)
        }
    }

    private fun mutateDevice(success: String, action: suspend () -> Unit) {
        viewModelScope.launch {
            busy(true)
            try {
                action()
                _state.value = _state.value.copy(devices = api.devices(), notice = success, error = null)
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    fun openFileLibrary() {
        _state.value = _state.value.copy(
            fileLibraryOpen = true, fileLibraryReturnToApproval = false,
            selectedLibraryFile = null, fileVersions = emptyList(),
            fileVersionsLoading = false,
        )
        loadFileLibrary()
    }

    fun closeFileLibrary() {
        if (_state.value.fileLibraryReturnToApproval) {
            _state.value = _state.value.copy(
                fileLibraryOpen = false, fileLibraryReturnToApproval = false,
                selectedLibraryFile = null, fileVersions = emptyList(), fileVersionsLoading = false,
            )
        } else if (_state.value.selectedLibraryFile != null) {
            _state.value = _state.value.copy(
                selectedLibraryFile = null, fileVersions = emptyList(), fileVersionsLoading = false,
            )
        } else {
            _state.value = _state.value.copy(fileLibraryOpen = false)
        }
    }

    fun loadFileLibrary() {
        viewModelScope.launch {
            busy(true)
            try {
                _state.value = _state.value.copy(
                    fileLibrary = api.fileLibrary(_state.value.fileLibraryStatus), error = null,
                )
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    fun searchFileLibrary(query: String) {
        fileSearchJob?.cancel()
        val normalized = query.trim()
        _state.value = _state.value.copy(fileLibraryQuery = normalized)
        fileSearchJob = viewModelScope.launch {
            delay(300)
            if (normalized.length == 1) {
                _state.value = _state.value.copy(fileLibrarySearching = false)
                return@launch
            }
            _state.value = _state.value.copy(fileLibrarySearching = true)
            try {
                val files = if (normalized.isEmpty()) api.fileLibrary(_state.value.fileLibraryStatus)
                    else api.searchFiles(normalized)
                if (_state.value.fileLibraryQuery == normalized) {
                    _state.value = _state.value.copy(fileLibrary = files, fileLibrarySearching = false, error = null)
                }
            } catch (failure: Exception) {
                if (_state.value.fileLibraryQuery == normalized) {
                    _state.value = _state.value.copy(fileLibrarySearching = false)
                    showFailure(failure)
                }
            }
        }
    }

    fun openLibraryFile(fileId: String) {
        viewModelScope.launch {
            busy(true)
            try {
                val file = api.fileMetadata(fileId)
                _state.value = _state.value.copy(
                    selectedLibraryFile = file, fileVersions = emptyList(),
                    fileVersionsLoading = "VIEW_METADATA" in file.permissions || "VIEW" in file.permissions,
                    error = null,
                )
                if ("VIEW_METADATA" in file.permissions || "VIEW" in file.permissions) {
                    _state.value = _state.value.copy(
                        fileVersions = api.fileVersions(fileId), fileVersionsLoading = false,
                    )
                }
            } catch (failure: Exception) {
                _state.value = _state.value.copy(fileVersionsLoading = false)
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    fun selectFileLibraryStatus(status: String) {
        if (status !in setOf("AVAILABLE", "DELETED") || status == _state.value.fileLibraryStatus) return
        fileSearchJob?.cancel()
        _state.value = _state.value.copy(
            fileLibraryStatus = status,
            fileLibraryQuery = "",
            fileLibrarySearching = false,
            fileLibraryLocation = "ALL",
            selectedLibraryFile = null,
            fileVersions = emptyList(),
            fileVersionsLoading = false,
        )
        loadFileLibrary()
    }

    fun selectFileLibraryLocation(location: String) {
        if (location !in setOf("ALL", "PERSONAL", "TEAM", "CHAT") ||
            location == _state.value.fileLibraryLocation) return
        _state.value = _state.value.copy(fileLibraryLocation = location)
    }

    fun uploadLibraryFile(name: String, mediaType: String, bytes: ByteArray) {
        viewModelScope.launch {
            busy(true)
            try {
                api.uploadFile(name, mediaType, bytes)
                _state.value = _state.value.copy(
                    fileLibraryStatus = "AVAILABLE",
                    fileLibraryQuery = "",
                    fileLibrary = api.fileLibrary(),
                    notice = "文件已安全上传", error = null,
                )
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    fun renameLibraryFile(fileId: String, displayName: String) {
        val clean = displayName.trim()
        if (clean.isEmpty()) {
            updateError("文件名不能为空")
            return
        }
        viewModelScope.launch {
            busy(true)
            try {
                val updated = api.renameFile(fileId, clean)
                _state.value = _state.value.copy(
                    selectedLibraryFile = updated,
                    fileLibrary = api.fileLibrary(_state.value.fileLibraryStatus),
                    notice = "文件已重命名", error = null,
                )
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    fun moveLibraryFile(fileId: String, locationCode: String) {
        if (locationCode !in setOf("PERSONAL", "TEAM", "CHAT")) {
            updateError("文件位置无效")
            return
        }
        viewModelScope.launch {
            busy(true)
            try {
                val updated = api.moveFile(fileId, locationCode)
                _state.value = _state.value.copy(
                    selectedLibraryFile = updated,
                    fileLibrary = api.fileLibrary(_state.value.fileLibraryStatus),
                    notice = "文件已移动到${fileLocationLabelText(locationCode)}", error = null,
                )
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    fun copyLibraryFile(fileId: String, displayName: String, locationCode: String) {
        val clean = displayName.trim()
        if (clean.isEmpty()) {
            updateError("副本名称不能为空")
            return
        }
        if (locationCode !in setOf("PERSONAL", "TEAM", "CHAT")) {
            updateError("文件位置无效")
            return
        }
        viewModelScope.launch {
            busy(true)
            try {
                val copied = api.copyFile(fileId, clean, locationCode)
                _state.value = _state.value.copy(
                    selectedLibraryFile = copied,
                    fileLibrary = api.fileLibrary(_state.value.fileLibraryStatus),
                    fileVersions = api.fileVersions(copied.id),
                    notice = "副本已创建", error = null,
                )
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    fun sendLibraryFile(fileId: String, targetId: String, group: Boolean) {
        viewModelScope.launch {
            busy(true)
            try {
                api.sendFileMessage(targetId, group, fileId)
                _state.value = _state.value.copy(
                    fileLibraryOpen = false, fileLibraryReturnToApproval = false,
                    selectedLibraryFile = null, fileVersions = emptyList(),
                    notice = "文件已发送到${if (group) "群聊" else "单聊"}", error = null,
                )
                loadHome()
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    fun deleteLibraryFile(fileId: String) {
        viewModelScope.launch {
            busy(true)
            try {
                api.deleteFile(fileId)
                _state.value = _state.value.copy(
                    selectedLibraryFile = null,
                    fileLibrary = api.fileLibrary(_state.value.fileLibraryStatus),
                    notice = "文件已移入回收站", error = null,
                )
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    fun restoreLibraryFile(fileId: String) {
        viewModelScope.launch {
            busy(true)
            try {
                api.restoreFile(fileId)
                _state.value = _state.value.copy(
                    fileLibrary = api.fileLibrary("DELETED"),
                    notice = "文件已恢复到我的文件", error = null,
                )
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    fun uploadLibraryFileVersion(fileId: String, name: String, mediaType: String, bytes: ByteArray) {
        viewModelScope.launch {
            busy(true)
            try {
                val updated = api.uploadFileVersion(fileId, name, mediaType, bytes)
                _state.value = _state.value.copy(
                    selectedLibraryFile = updated,
                    fileVersions = api.fileVersions(fileId),
                    fileLibrary = api.fileLibrary(_state.value.fileLibraryStatus),
                    notice = "新版本已上传", error = null,
                )
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    fun restoreLibraryFileVersion(fileId: String, versionNo: Int) {
        viewModelScope.launch {
            busy(true)
            try {
                val updated = api.restoreFileVersion(fileId, versionNo)
                _state.value = _state.value.copy(
                    selectedLibraryFile = updated,
                    fileVersions = api.fileVersions(fileId),
                    fileLibrary = api.fileLibrary(_state.value.fileLibraryStatus),
                    notice = "历史版本已恢复为最新版本", error = null,
                )
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    fun openAnnouncements() {
        _state.value = _state.value.copy(announcementsOpen = true)
        loadAnnouncements()
    }

    fun closeAnnouncements() { _state.value = _state.value.copy(announcementsOpen = false) }

    fun loadAnnouncements() {
        viewModelScope.launch {
            busy(true)
            try {
                val groups = _state.value.groups
                val announcements = coroutineScope {
                    groups.map { group ->
                        async { api.latestAnnouncement(group.id, group.title) }
                    }.awaitAll().filterNotNull().sortedByDescending { it.publishedAt }
                }
                _state.value = _state.value.copy(announcements = announcements, error = null)
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    fun confirmAnnouncement(announcement: GroupAnnouncement) {
        viewModelScope.launch {
            busy(true)
            try {
                val updated = api.confirmAnnouncement(
                    announcement.groupId, announcement.groupName, announcement.id,
                )
                _state.value = _state.value.copy(
                    announcements = _state.value.announcements.map { if (it.id == updated.id) updated else it },
                    error = null,
                )
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    fun openMessageDiscovery() {
        _state.value = _state.value.copy(
            messageDiscoveryOpen = true,
            messageDiscoveryConversationId = null,
            messageDiscoveryConversationGroup = null,
            messageDiscoveryScopeTitle = null,
        )
        loadFavoriteMessages()
    }

    fun openCurrentChatMessageDiscovery() {
        val chat = _state.value.selectedChat ?: return
        _state.value = _state.value.copy(
            messageDiscoveryOpen = true,
            messageDiscoveryConversationId = chat.id,
            messageDiscoveryConversationGroup = chat.group,
            messageDiscoveryScopeTitle = chat.title,
        )
        loadFavoriteMessages()
    }

    fun clearMessageDiscoveryScope() {
        _state.value = _state.value.copy(
            messageDiscoveryConversationId = null,
            messageDiscoveryConversationGroup = null,
            messageDiscoveryScopeTitle = null,
        )
    }

    fun closeMessageDiscovery() { _state.value = _state.value.copy(messageDiscoveryOpen = false) }

    fun selectMessageDiscoveryView(view: MessageDiscoveryView) {
        _state.value = _state.value.copy(messageDiscoveryView = view)
        if (view == MessageDiscoveryView.FAVORITES) loadFavoriteMessages()
    }

    fun searchMessages(query: String) {
        messageSearchJob?.cancel()
        val normalized = query.trim()
        _state.value = _state.value.copy(messageDiscoveryQuery = normalized)
        messageSearchJob = viewModelScope.launch {
            delay(300)
            if (normalized.length < 2) {
                _state.value = _state.value.copy(
                    messageDiscoverySearching = false,
                    messageSearchResults = if (normalized.isEmpty()) emptyList() else _state.value.messageSearchResults,
                )
                return@launch
            }
            _state.value = _state.value.copy(messageDiscoverySearching = true)
            try {
                val results = coroutineScope {
                    val direct = async { api.searchDirectMessages(normalized) }
                    val groups = async { api.searchGroupMessages(normalized) }
                    (direct.await() + groups.await()).sortedByDescending { it.timestamp }
                }
                if (_state.value.messageDiscoveryQuery == normalized) {
                    _state.value = _state.value.copy(
                        messageSearchResults = results, messageDiscoverySearching = false, error = null,
                    )
                }
            } catch (failure: Exception) {
                if (_state.value.messageDiscoveryQuery == normalized) {
                    _state.value = _state.value.copy(messageDiscoverySearching = false)
                    showFailure(failure)
                }
            }
        }
    }

    fun loadFavoriteMessages() {
        viewModelScope.launch {
            busy(true)
            try {
                val favorites = coroutineScope {
                    val direct = async { api.directFavorites() }
                    val groups = async { api.groupFavorites() }
                    (direct.await() + groups.await()).sortedByDescending { it.timestamp }
                }
                _state.value = _state.value.copy(
                    favoriteMessages = favorites,
                    favoriteMessageIds = favorites.mapTo(mutableSetOf()) { it.messageId },
                    error = null,
                )
            } catch (failure: Exception) {
                showFailure(failure)
            } finally {
                busy(false)
            }
        }
    }

    fun openDiscoveredMessage(item: MessageDiscoveryItem) {
        when (val target = resolveDiscoveryTarget(item, _state.value.conversations, _state.value.groups)) {
            is DiscoveryTarget.Direct -> {
                _state.value = _state.value.copy(messageDiscoveryOpen = false)
                openConversation(target.conversation, item.messageId)
            }
            is DiscoveryTarget.Group -> {
                _state.value = _state.value.copy(messageDiscoveryOpen = false)
                openGroup(target.group, item.messageId)
            }
            null -> updateError("原会话当前不可见，无法安全打开；请刷新会话列表后重试")
        }
    }

    fun dismissError() { _state.value = _state.value.copy(error = null) }
    fun dismissNotice() { _state.value = _state.value.copy(notice = null) }
    fun showError(message: String) { updateError(message) }

    fun onAppForeground() {
        val wasForeground = appInForeground
        appInForeground = true
        if (!wasForeground && _state.value.session != null) loadHome()
    }

    fun onAppBackground() {
        appInForeground = false
        realtime.stop()
    }

    fun logout() {
        viewModelScope.launch {
            realtime.stop()
            api.logout()
            NotificationSyncWorker.cancel(getApplication())
            messageEngines.clear()
            messageSyncLocks.clear()
            directorySearchJob?.cancel()
            fileSearchJob?.cancel()
            messageSearchJob?.cancel()
            draftSaveJobs.values.forEach(Job::cancel)
            draftSaveJobs.clear()
            preferenceLocks.clear()
            busyCounter.clear()
            _state.value = MainUiState(restoringSession = false)
        }
    }

    private suspend fun handleRealtime(event: RealtimeEvent) {
        // A callback may already be queued when onStop closes the socket.
        if (!appInForeground) return
        if (event.type == "connection.recovered") {
            _state.value.selectedChat?.let { syncChat(it.id, it.group) }
            loadHome()
            return
        }
        when {
            event.type.startsWith("message.") && event.targetId != null &&
                event.targetId == _state.value.selectedChat?.id -> syncChat(event.targetId, false)
            event.type.startsWith("group.message.") && event.targetId != null &&
                event.targetId == _state.value.selectedChat?.id -> syncChat(event.targetId, true)
            event.type == "notification.created" -> loadNotifications()
            event.type.startsWith("message.") || event.type.startsWith("group.") -> loadHome()
        }
    }

    private suspend fun syncChat(id: String, group: Boolean) {
        val key = ChatKey(id, group)
        messageSyncLocks.getOrPut(key) { Mutex() }.withLock {
            try {
                val engine = messageEngines.getOrPut(key) { CursorSyncEngine() }
                val result = engine.compensate { cursor, limit ->
                    val incoming = if (group) api.groupMessages(id, cursor, limit) else api.messages(id, cursor, limit)
                    incoming.map { SequencedItem(it.sequence, it) }
                }
                publishMessages(key, engine)
                loadImportantConfirmations(id, group, engine.state.items.map { it.value })
                engine.state.items.lastOrNull()?.sequence?.let {
                    if (group) api.markGroupRead(id, it) else api.markRead(id, it)
                }
                val selected = _state.value.selectedChat
                val focusedMessageId = _state.value.focusedMessageId
                if (selected?.id == id && selected.group == group && focusedMessageId != null) {
                    val found = engine.state.items.any { it.value.id == focusedMessageId }
                    _state.value = _state.value.copy(
                        messageFocusResolved = true,
                        notice = if (found) null else "目标消息不在当前同步记录中，可能已受留存或可见性策略影响",
                    )
                }
                if (!result.caughtUp) updateError("消息积压较多，已同步当前进度，请稍后再次刷新")
            } catch (failure: Exception) {
                showFailure(failure)
            }
        }
    }

    private fun mergeMessages(id: String, group: Boolean, messages: List<ChatMessage>) {
        val key = ChatKey(id, group)
        val engine = messageEngines.getOrPut(key) { CursorSyncEngine() }
        engine.merge(messages.map { SequencedItem(it.sequence, it) })
        publishMessages(key, engine)
    }

    private fun publishMessages(key: ChatKey, engine: CursorSyncEngine<ChatMessage>) {
        val selected = _state.value.selectedChat
        if (selected?.id == key.id && selected.group == key.group) {
            _state.value = _state.value.copy(messages = engine.state.items.map { it.value })
            engine.state.items.mapNotNull { it.value.fileId }.distinct().forEach(::loadFile)
        }
    }

    private fun updateLocalDraft(key: ChatKey, draft: String) {
        val state = _state.value
        _state.value = if (key.group) state.copy(
            selectedChat = state.selectedChat?.takeIf { it.id == key.id && it.group }?.copy(draft = draft)
                ?: state.selectedChat,
            groups = state.groups.map { if (it.id == key.id) it.copy(draft = draft) else it },
        ) else state.copy(
            selectedChat = state.selectedChat?.takeIf { it.id == key.id && !it.group }?.copy(draft = draft)
                ?: state.selectedChat,
            conversations = state.conversations.map { if (it.id == key.id) it.copy(draft = draft) else it },
        )
    }

    private suspend fun persistConversationPreference(
        key: ChatKey,
        pinned: Boolean? = null,
        muted: Boolean? = null,
    ) {
        preferenceLocks.getOrPut(key) { Mutex() }.withLock {
            try {
                if (key.group) {
                    val current = _state.value.groups.firstOrNull { it.id == key.id } ?: return@withLock
                    val updated = api.updateGroupPreference(current, pinned ?: current.pinned, muted ?: current.muted)
                    val latestDraft = _state.value.groups.firstOrNull { it.id == key.id }?.draft ?: current.draft
                    _state.value = _state.value.copy(groups = _state.value.groups.map {
                        if (it.id == updated.id) updated.copy(draft = latestDraft) else it
                    })
                } else {
                    val current = _state.value.conversations.firstOrNull { it.id == key.id } ?: return@withLock
                    val updated = api.updateConversationPreference(
                        current, pinned ?: current.pinned, muted ?: current.muted,
                    )
                    val latestDraft = _state.value.conversations.firstOrNull { it.id == key.id }?.draft ?: current.draft
                    _state.value = _state.value.copy(conversations = _state.value.conversations.map {
                        if (it.id == updated.id) updated.copy(draft = latestDraft) else it
                    })
                }
            } catch (failure: Exception) {
                showFailure(failure)
            }
        }
    }

    private suspend fun loadImportantConfirmations(id: String, group: Boolean, messages: List<ChatMessage>) {
        val known = _state.value.messageConfirmations.keys
        val missing = messages.filter { it.important && it.id !in known }
        if (missing.isEmpty()) return
        val loaded = coroutineScope {
            missing.map { message ->
                async { runCatching { api.messageConfirmation(id, message.id, group) }.getOrNull() }
            }.awaitAll().filterNotNull()
        }
        val selected = _state.value.selectedChat
        if (selected?.id == id && selected.group == group && loaded.isNotEmpty()) {
            _state.value = _state.value.copy(
                messageConfirmations = _state.value.messageConfirmations + loaded.associateBy { it.messageId },
            )
        }
    }

    private fun busy(value: Boolean) {
        val loading = if (value) busyCounter.begin() else busyCounter.end()
        _state.value = _state.value.copy(loading = loading)
    }
    private fun updateError(message: String) { _state.value = _state.value.copy(error = message) }
    private fun showFailure(failure: Throwable) {
        if (failure is ApiException && SessionLifecyclePolicy.shouldReturnToLogin(
                failure.status,
                refreshSucceeded = false,
            )
        ) {
            realtime.stop()
            sessions.clear()
            NotificationSyncWorker.cancel(getApplication())
            messageEngines.clear()
            messageSyncLocks.clear()
            directorySearchJob?.cancel()
            _state.value = MainUiState(restoringSession = false, error = "登录状态已失效，请重新登录")
            return
        }
        updateError(
            if (failure is java.io.IOException) "网络连接不可用，正在等待恢复"
            else failure.message?.takeIf(String::isNotBlank) ?: "网络请求失败，请稍后重试",
        )
    }

    private fun enableNotificationRecovery() {
        viewModelScope.launch(Dispatchers.Default) {
            NotificationSyncWorker.createChannel(getApplication())
            NotificationSyncWorker.schedule(getApplication())
        }
    }

    override fun onCleared() { realtime.stop(); super.onCleared() }
}

internal fun notificationDestination(resourceType: String): NotificationDestination = when (resourceType) {
    "APPROVAL" -> NotificationDestination.APPROVAL
    "GROUP" -> NotificationDestination.GROUP
    "ANNOUNCEMENT" -> NotificationDestination.ANNOUNCEMENT
    "FILE" -> NotificationDestination.FILE
    "MESSAGE" -> NotificationDestination.MESSAGE
    else -> NotificationDestination.NONE
}

internal sealed interface DiscoveryTarget {
    data class Direct(val conversation: Conversation) : DiscoveryTarget
    data class Group(val group: GroupConversation) : DiscoveryTarget
}

internal fun resolveDiscoveryTarget(
    item: MessageDiscoveryItem,
    conversations: List<Conversation>,
    groups: List<GroupConversation>,
): DiscoveryTarget? = if (item.group) {
    groups.firstOrNull { it.id == item.conversationId }?.let(DiscoveryTarget::Group)
} else {
    conversations.firstOrNull { it.id == item.conversationId }?.let(DiscoveryTarget::Direct)
}

internal fun fileLocationLabelText(locationCode: String): String = when (locationCode) {
    "PERSONAL", "MY_FILES" -> "个人文件"
    "TEAM" -> "团队文件"
    "CHAT", "CONVERSATION" -> "会话文件"
    "APPROVAL" -> "审批附件"
    else -> locationCode
}
