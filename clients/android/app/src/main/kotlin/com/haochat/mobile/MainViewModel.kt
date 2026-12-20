package com.haochat.mobile

import com.haochat.mobile.office.BusinessSpaceController
import com.haochat.mobile.office.SpaceAction

import com.haochat.mobile.group.GroupWorkspaceController
import com.haochat.mobile.group.GroupWorkspaceKind
import com.haochat.mobile.group.GroupTaskPhase
import com.haochat.mobile.group.voteSelection
import com.haochat.mobile.group.reviewAnswers
import com.haochat.mobile.group.matchesDraft
import com.haochat.mobile.group.taskView
import com.haochat.mobile.group.CollectionDraft
import com.haochat.mobile.group.CheckInDraft
import com.haochat.mobile.group.canRequestMakeup
import com.haochat.mobile.group.canDecideMakeup
import com.haochat.mobile.group.GroupSummaryContext
import com.haochat.mobile.group.GroupSummaryController
import com.haochat.mobile.group.GroupManagementController
import com.haochat.mobile.group.GroupManagementContext
import com.haochat.mobile.group.GroupManagementSnapshot
import com.haochat.mobile.group.GroupCandidates
import com.haochat.mobile.group.GroupCandidatesController
import com.haochat.mobile.group.canManageMember

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.haochat.mobile.model.*
import com.haochat.mobile.media.VoiceMessageMediaController
import com.haochat.mobile.media.VoiceRecordingResult
import com.haochat.mobile.media.RtcMediaMode
import com.haochat.mobile.media.rtcBlocker
import com.haochat.mobile.media.rtcNetworkType
import com.haochat.mobile.media.DisabledRtcMediaEngine
import com.haochat.mobile.media.RtcMediaEngine
import com.haochat.mobile.media.RtcOperationGate
import com.haochat.mobile.media.historyChat
import com.haochat.mobile.media.forCall
import com.haochat.mobile.media.RtcAudioRoute
import com.haochat.mobile.media.RtcNetworkType
import com.haochat.mobile.media.RtcQualityLevel
import com.haochat.mobile.network.HaoChatApi
import com.haochat.mobile.network.RealtimeConnection
import com.haochat.mobile.security.DeviceIdentity
import com.haochat.mobile.security.SecureSessionStore
import com.haochat.mobile.storage.PrivateWorkspace
import com.haochat.mobile.messaging.PendingText
import com.haochat.mobile.messaging.ChatKey
import com.haochat.mobile.files.matchesPreview
import com.haochat.mobile.files.canPreviewInternally
import com.haochat.mobile.files.PreviewBuffer
import com.haochat.mobile.group.MentionSelection
import com.haochat.mobile.group.mentionIssue
import com.haochat.mobile.group.addMention
import com.haochat.mobile.messaging.TimelineRevisions
import com.haochat.mobile.messaging.TimelineVisit
import com.haochat.mobile.messaging.ViewportRead
import com.haochat.mobile.messaging.ViewportReceipts
import com.haochat.mobile.messaging.messageKey
import com.haochat.mobile.messaging.redactedIfRecalled
import com.haochat.mobile.messaging.cachedMessages
import com.haochat.mobile.messaging.directIndex
import com.haochat.mobile.messaging.groupIndex
import com.haochat.mobile.messaging.historyStart
import com.haochat.mobile.messaging.HistoryController
import com.haochat.mobile.messaging.DiscoveryController
import com.haochat.mobile.messaging.DiscoveryLoader
import com.haochat.mobile.messaging.MessageHistory
import com.haochat.sync.SyncState
import com.haochat.mobile.network.section
import com.haochat.mobile.notification.historyTarget
import com.haochat.mobile.notification.invalidateMentions
import com.haochat.mobile.office.OfficeController
import com.haochat.mobile.office.EnterpriseSection
import com.haochat.mobile.office.loadEnterpriseSections
import com.haochat.mobile.office.OfficeStatus
import com.haochat.mobile.office.approvalBatch
import com.haochat.mobile.office.attendanceBatch
import com.haochat.mobile.office.allowedActions
import com.haochat.mobile.office.canPerform
import com.haochat.mobile.office.canStartAdminChange
import com.haochat.mobile.office.canTransitionTo
import com.haochat.mobile.office.withoutAdminData
import com.haochat.mobile.network.AnnouncementLoader
import com.haochat.mobile.ui.allowsCallWindow
import com.haochat.mobile.ui.canSendControlledImportant
import com.haochat.mobile.ui.DocumentCenterItemUi
import com.haochat.mobile.ui.DocumentCenterView
import com.haochat.mobile.ui.LoginMethod
import com.haochat.mobile.ui.methodsFor
import com.haochat.mobile.document.DocumentCatalog
import com.haochat.mobile.document.forDocument
import com.haochat.mobile.ui.NativeDocumentEditorState
import com.haochat.mobile.ui.RtcMeetingParticipantUi
import com.haochat.mobile.ui.RtcMeetingUiState
import com.haochat.mobile.notification.NotificationSyncWorker
import com.haochat.mobile.notification.RtcIncomingCallNotification
import com.haochat.sync.CursorSyncEngine
import com.haochat.sync.SequencedItem
import com.haochat.sync.SessionLifecyclePolicy
import com.haochat.sync.compensate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.async
import com.haochat.mobile.messaging.ImportantReceipts
import com.haochat.mobile.messaging.needsConfirmation
import com.haochat.mobile.messaging.matches
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.OutputStream
import java.io.File
import java.time.YearMonth
import org.json.JSONObject

enum class HomeSection { MESSAGES, WORKBENCH, DIRECTORY, PROFILE }
enum class AdminWorkspaceDomain { ENTERPRISE, PLATFORM, OPERATIONS, SECURITY }
enum class ConversationFilter { ALL, PINNED, UNREAD, DIRECT, GROUP }
enum class ApprovalView { TASKS, MINE, WATCHING }
enum class MessageDiscoveryView { SEARCH, FAVORITES }
enum class NotificationDestination { APPROVAL, GROUP, ANNOUNCEMENT, FILE, MESSAGE, NONE }

data class PendingChallenge(val challenge: DeviceChallenge, val tenant: String, val username: String)
data class PendingVerificationLogin(val challenge: VerificationLoginChallenge, val tenant: String)
data class VoiceDraft(
    val filePath: String,
    val durationSeconds: Int,
    val uploadedFileId: String? = null,
    val clientMessageId: String = java.util.UUID.randomUUID().toString(),
)

enum class RtcCallPhase { OUTGOING, INCOMING, RINGING, CONNECTING, CONNECTED, RECONNECTING, ENDED, ERROR }

data class RtcCallUiState(
    val call: RtcCall,
    val phase: RtcCallPhase,
    val peerName: String,
    val muted: Boolean = false,
    val speaker: Boolean = false,
    val bluetooth: Boolean = false,
    val audioRoute: RtcAudioRoute = RtcAudioRoute.EARPIECE,
    val cameraEnabled: Boolean = false,
    val frontCamera: Boolean = true,
    val degradationMessage: String? = null,
    val quality: RtcQualityLevel = RtcQualityLevel.UNKNOWN,
    val message: String? = null,
)

data class RtcPreflightUiState(
    val peerName: String,
    val mode: RtcMediaMode,
    val mediaAvailable: Boolean = false,
    val conversationId: String? = null,
)
data class SelectedChat(
    val id: String,
    val title: String,
    val group: Boolean,
    val draft: String,
    val peerMemberType: String = "INTERNAL",
    val peerExternalOrganization: String? = null,
    val peerBlocked: Boolean = false,
)
internal fun conversationSwitchRequiresVoiceReset(
    current: SelectedChat?,
    nextId: String,
    nextGroup: Boolean,
): Boolean = current != null && (current.id != nextId || current.group != nextGroup)

private const val MAX_VOICE_BYTES = 5L * 1024L * 1024L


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
    val pendingVerificationLogin: PendingVerificationLogin? = null,
    val loginPolicy: LoginPolicy? = null,
    val invitationPreview: InvitationPreview? = null,
    val identity: AccountIdentity? = null,
    val conversations: List<Conversation> = emptyList(),
    val groups: List<GroupConversation> = emptyList(),
    val directory: List<DirectoryMember> = emptyList(),
    val directoryQuery: String = "",
    val directorySearching: Boolean = false,
    val directoryFailed: Boolean = false,
    val directoryActionPending: Boolean = false,
    val departments: List<OrganizationDepartment> = emptyList(),
    val directoryDepartmentId: String? = null,
    val selectedDirectoryMember: DirectoryMember? = null,
    val groupCandidates: List<DirectoryMember> = emptyList(),
    val groupCandidateDepartmentId: String? = null,
    val groupCandidatesLoading: Boolean = false,
    val groupCreating: Boolean = false,
    val groupCreateIssue: String? = null,
    val groupCandidatesError: String? = null,
    val groupTemplates: List<GroupTemplate> = emptyList(),
    val section: HomeSection = HomeSection.MESSAGES,
    val filter: ConversationFilter = ConversationFilter.ALL,
    val selectedChat: SelectedChat? = null,
    val messages: List<ChatMessage> = emptyList(),
    val timelineVisit: Long = 0,
    val syncedSequence: Long = 0,
    val history: MessageHistory? = null,
    val files: Map<String, SecureFile> = emptyMap(),
    val notifications: List<AppNotification> = emptyList(),
    val notificationsOpen: Boolean = false,
    val inboxLoading: Boolean = false,
    val inboxWriting: Boolean = false,
    val inboxFailed: Boolean = false,
    val inboxRevision: Long = 0,
    val notificationPreference: NotificationPreference? = null,
    val notificationReading: Boolean = false,
    val notificationSaving: Boolean = false,
    val notificationIssue: String? = null,
    val notificationSaved: Long = 0,
    val approvalsOpen: Boolean = false,
    val approvalStatus: OfficeStatus = OfficeStatus(),
    val approvalOpening: Boolean = false,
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
    val attendanceStatus: OfficeStatus = OfficeStatus(),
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
    val fileWorkspace: com.haochat.mobile.files.FileWorkspaceState = com.haochat.mobile.files.FileWorkspaceState(),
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
    val announcementLoading: Boolean = false,
    val announcementSending: AnnouncementKey? = null,
    val announcementTarget: AnnouncementKey? = null,
    val announcementIssue: String? = null,
    val workbenchLoading: Boolean = false,
    val workbenchLoaded: Boolean = false,
    val announcements: List<GroupAnnouncement> = emptyList(),
    val messageDiscoveryOpen: Boolean = false,
    val messageDiscoveryView: MessageDiscoveryView = MessageDiscoveryView.SEARCH,
    val messageDiscoveryQuery: String = "",
    val messageDiscoverySearching: Boolean = false,
    val messageDiscoveryWarning: String? = null,
    val unifiedSearchResults: UnifiedSearchResults? = null,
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
    val offlineIndex: Boolean = false,
    val historyBefore: Long = 0,
    val historyLoading: Boolean = false,
    val workbenchWarning: String? = null,
    val pendingTexts: Map<String, PendingText> = emptyMap(),
    val failedDrafts: Set<String> = emptySet(),
    val offlineMessages: Boolean = false,
    val catchUpPending: Boolean = false,
    val catchUpRunning: Boolean = false,
    val mediaSending: Boolean = false,
    val forwardSending: Boolean = false,
    val voiceRecording: Boolean = false,
    val voiceRecordingSeconds: Int = 0,
    val voiceDraft: VoiceDraft? = null,
    val voiceSending: Boolean = false,
    val voicePlayingMessageId: String? = null,
    val voiceLoadingMessageId: String? = null,
    val voicePosition: com.haochat.mobile.media.PlaybackPosition? = null,
    val rtcCall: RtcCallUiState? = null,
    val rtcPreflight: RtcPreflightUiState? = null,
    val rtcHistoryOpen: Boolean = false,
    val rtcHistory: List<RtcCallHistory> = emptyList(),
    val rtcHistoryLoading: Boolean = false,
    val rtcHistoryError: String? = null,
    val rtcMeeting: RtcMeetingUiState? = null,
    val rtcMeetingModel: RtcMeeting? = null,
    val rtcMeetings: List<RtcMeeting> = emptyList(),
    val meetingDirectory: com.haochat.mobile.media.MeetingDirectory? = null,
    val meetingWriting: Boolean = false,
    val realtimeConnected: Boolean = false,
    val businessSpacesOpen: Boolean = false,
    val spacesLoading: Boolean = false,
    val spacesWriting: Boolean = false,
    val spacesReceipt: String? = null,
    val spacesIssue: String? = null,
    val businessSpaces: List<BusinessSpace> = emptyList(),
    val groupPollsOpen: Boolean = false,
    val groupWorkspaces: Map<com.haochat.mobile.group.GroupWorkspaceKind, com.haochat.mobile.group.GroupWorkspaceState> = emptyMap(),
    val groupPolls: List<GroupPoll> = emptyList(),
    val groupCheckInsOpen: Boolean = false,
    val groupCheckIns: List<GroupCheckIn> = emptyList(),
    val collectionTasksOpen: Boolean = false,
    val collectionTasks: List<CollectionTask> = emptyList(),
    val documentCenterOpen: Boolean = false,
    val documentCenterView: DocumentCenterView = DocumentCenterView.RECENT,
    val documents: List<DocumentCenterItemUi> = emptyList(),
    val documentCatalog: DocumentCatalog = DocumentCatalog(),
    val documentWriting: Boolean = false,
    val documentWriteBlocked: Boolean = false,
    val documentScopeId: String? = null,
    val documentFolderId: String? = null,
    val documentQuery: String = "",
    val documentLoading: Boolean = false,
    val documentResourcesLoading: Boolean = false,
    val documentError: String? = null,
    val documentNotice: String? = null,
    val documentEditor: NativeDocumentEditorState? = null,
    val documentReview: com.haochat.mobile.document.DocumentReview? = null,
    val documentVersions: List<DocumentVersion> = emptyList(),
    val adminAccess: AdminAccess? = null,
    val adminWorkspaceOpen: Boolean = false,
    val adminDomain: AdminWorkspaceDomain = AdminWorkspaceDomain.ENTERPRISE,
    val adminLoading: Boolean = false,
    val adminWriting: Boolean = false,
    val adminReceipt: String? = null,
    val deviceLoading: Boolean = false,
    val deviceWriting: Boolean = false,
    val deviceError: String? = null,
    val deviceReceipt: String? = null,
    val adminError: String? = null,
    val enterpriseAdminDashboard: AdminDashboard? = null,
    val adminPositions: List<OrganizationPosition> = emptyList(),
    val adminDepartments: List<OrganizationDepartment> = emptyList(),
    val adminUnavailable: Set<EnterpriseSection> = emptySet(),
    val adminRoles: List<OrganizationRole> = emptyList(),
    val adminRoleAssignments: List<OrganizationRoleAssignment> = emptyList(),
    val adminInvitations: List<AdminInvitation> = emptyList(),
    val adminLifecycleUsers: List<LifecycleUser> = emptyList(),
    val adminLoginPolicy: LoginPolicy? = null,
    val adminRtcPolicy: RtcTenantPolicy? = null,
    val adminMeetingPolicy: RtcMeetingPolicy? = null,
    val adminRtcQualitySummary: List<RtcQualitySummarySample> = emptyList(),
    val mobilePlatformSummary: MobilePlatformSummary? = null,
    val mobileOperationsSummary: MobileOperationsSummary? = null,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val sessions = SecureSessionStore(application)
    internal val server = sessions.server
    private val workspace = PrivateWorkspace(application, sessions::load, server.suffix)
    private val api = HaoChatApi(DeviceIdentity(application, server.suffix), sessions)
    private val voiceMedia = VoiceMessageMediaController(application, server.suffix)
    private val rtcOperations = RtcOperationGate()
    private val rtcMediaEngine: RtcMediaEngine = DisabledRtcMediaEngine()
    private var voiceRecordingTicker: Job? = null
    private val messageEngines = mutableMapOf<ChatKey, CursorSyncEngine<ChatMessage>>()
    private val messageSyncLocks = mutableMapOf<ChatKey, Mutex>()
    private val revisions = TimelineRevisions()
    private val viewportReceipts = ViewportReceipts()
    private var timelineGeneration = 0L
    private val messageActions = mutableSetOf<Triple<ChatKey, String, String>>()
    private val fileRequests = mutableMapOf<String, Job>()
    private val filePermits = kotlinx.coroutines.sync.Semaphore(4)
    private val _state = MutableStateFlow(MainUiState())
    private val callHistory = com.haochat.mobile.media.CallHistoryController(
        _state, viewModelScope, { api.rtcCallHistory() }, ::showFailure,
    )
    internal val meetings = com.haochat.mobile.media.MeetingController(
        viewModelScope, _state, api::rtcMeetings, api::groupMembers, api::createRtcMeeting,
        { meeting, operation, target, action ->
            val extra = JSONObject()
            if (operation == "govern") extra.put("userId", target).put("action", action)
            api.rtcMeetingCommand(meeting, operation, extra)
        }, ::showFailure,
    )
    private val voicePlayback = com.haochat.mobile.media.VoicePlayback(
        viewModelScope, voiceMedia::stopPlayback, voiceMedia::playbackPosition, voiceMedia::play,
    ) { progress ->
        _state.value = _state.value.copy(voiceLoadingMessageId = progress.loading,
            voicePlayingMessageId = progress.playing, voicePosition = progress.position)
    }
    private val approvalOffice = OfficeController(viewModelScope, _state, ::showFailure, true) { _, _ -> approvalBatch(api) }
    private val attendanceOffice = OfficeController(viewModelScope, _state, ::showFailure, false) { month, partial ->
        attendanceBatch(api, month, partial)
    }
    val state: StateFlow<MainUiState> = _state.asStateFlow()
    internal val historyController = HistoryController(viewModelScope, _state, api::messageContext, ::showFailure)
    private val discovery = DiscoveryController(viewModelScope, _state, DiscoveryLoader(
        api::searchDirectMessages, api::searchGroupMessages, api::directFavorites, api::groupFavorites,
        { api.directory(it) }, api::searchFiles,
    )::fetch, ::showFailure)
    private var appInForeground = false
    private val announcements = AnnouncementLoader(api::latestAnnouncement)
    private var homeJob: Job? = null
    private var refreshAgain = false
    private var workbenchJob: Job? = null
    internal val announcementCenter = AnnouncementController(
        _state, viewModelScope, announcements::load, api::confirmAnnouncement, ::showFailure,
    )
    private var adminRequest = 0L
    private var adminAccessRequest = 0L
    private var deviceRequest = 0L
    private var profileRequest = 0L
    internal val directoryController = DirectoryController(
        _state, viewModelScope, api::directory, api::updateContactPreference, api::openConversation,
        ::openConversation, ::showFailure,
    )
    private var openNotificationsWhenReady = false
    private var pendingNotificationId: String? = null
    private val inbox = com.haochat.mobile.notification.NotificationInbox(
        _state, viewModelScope, { api.notifications() },
        { id -> if (id == null) api.markAllNotificationsRead() else api.markNotificationRead(id) },
        { account, id -> NotificationSyncWorker.withdraw(getApplication(), account, id) },
        ::routeNotification, ::showFailure,
    )
    private val preferences = com.haochat.mobile.messaging.ConversationPreferences(
        _state, viewModelScope, api::updateConversationPreference, api::updateGroupPreference, ::showFailure,
    )
    private val busyCounter = BusyCounter()
    private val realtime = RealtimeConnection(api, viewModelScope,
        onConnection = { connected -> _state.value = _state.value.copy(realtimeConnected = connected) },
        onEvent = { event -> handleRealtime(event) })

    init {
        viewModelScope.launch {
            val restored = withContext(Dispatchers.IO) {
                voiceMedia.cleanupCache()
                voiceMedia.cleanupStaleDrafts()
                sessions.load()
            }
            _state.value = _state.value.copy(restoringSession = false, session = restored)
            if (SessionLifecyclePolicy.shouldEnableBackgroundSync(restored != null)) {
                enableNotificationRecovery()
                consumePendingNotificationCenter()
                if (appInForeground) loadHome()
            }
        }
    }

    internal enum class SwitchStatus { IDLE, WRITING, FAILED, RESTART }
    private val switchStatus = MutableStateFlow(SwitchStatus.IDLE)
    internal val serverSwitch = switchStatus.asStateFlow()

    private fun canStartLogin() = switchStatus.value in listOf(SwitchStatus.IDLE, SwitchStatus.FAILED) && _state.value.run {
        !loading && !restoringSession && session == null && pendingChallenge == null &&
            pendingVerificationLogin == null && invitationPreview == null
    }

    internal fun switchTestServer(checked: com.haochat.mobile.connection.CheckedServer?) {
        if (!BuildConfig.DEBUG || !canStartLogin()) return
        switchStatus.value = SwitchStatus.WRITING
        api.cancelAuthentication()
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching { sessions.switchServer(checked, android.os.SystemClock.elapsedRealtime()) }.getOrDefault(false)
            }
            switchStatus.value = if (saved) SwitchStatus.RESTART else SwitchStatus.FAILED
        }
    }

    internal fun dismissSwitchFailure() {
        switchStatus.compareAndSet(SwitchStatus.FAILED, SwitchStatus.IDLE)
    }

    fun login(tenant: String, username: String, password: String) {
        if (!canStartLogin() || LoginMethod.PASSWORD !in _state.value.loginPolicy.methodsFor(tenant)) return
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

    fun loadLoginPolicy(tenant: String) {
        if (!canStartLogin()) return
        if (tenant.isBlank()) { updateError("请先填写企业代码"); return }
        viewModelScope.launch {
            busy(true)
            try {
                val policy = api.loginPolicy(tenant.trim())
                _state.value = _state.value.copy(loginPolicy = policy, error = null)
            }
            catch (failure: Exception) { showFailure(failure) }
            finally { busy(false) }
        }
    }

    fun requestVerificationLogin(tenant: String, destination: String, channel: String) {
        if (!canStartLogin() || _state.value.loginPolicy.methodsFor(tenant).none {
                it != LoginMethod.PASSWORD && it.name == channel
            }) return
        if (tenant.isBlank() || destination.isBlank()) { updateError("请填写企业代码和验证目标"); return }
        viewModelScope.launch {
            busy(true)
            try {
                val challenge = api.requestVerificationLogin(tenant.trim(), destination.trim(), channel)
                if (!challenge.delivered) updateError("验证码投递失败，请联系企业管理员检查投递配置")
                else _state.value = _state.value.copy(
                    pendingVerificationLogin = PendingVerificationLogin(challenge, tenant.trim()), error = null)
            } catch (failure: Exception) { showFailure(failure) }
            finally { busy(false) }
        }
    }

    fun verifyVerificationLogin(code: String) {
        if (_state.value.loading || _state.value.session != null) return
        val pending = _state.value.pendingVerificationLogin ?: return
        if (!code.matches(Regex("[0-9]{6}"))) { updateError("请输入 6 位验证码"); return }
        viewModelScope.launch {
            busy(true)
            try {
                val session = api.verifyVerificationLogin(pending.challenge.id, code)
                _state.value = _state.value.copy(session = session, pendingVerificationLogin = null, error = null)
                enableNotificationRecovery(); consumePendingNotificationCenter(); if (appInForeground) loadHome()
            } catch (failure: Exception) { showFailure(failure) }
            finally { busy(false) }
        }
    }

    fun loadInvitation(token: String) {
        if (!canStartLogin()) return
        if (token.isBlank()) { updateError("请输入邀请口令"); return }
        viewModelScope.launch {
            busy(true)
            try {
                val invitation = api.invitation(token.trim())
                _state.value = _state.value.copy(invitationPreview = invitation, error = null)
            }
            catch (failure: Exception) { showFailure(failure) }
            finally { busy(false) }
        }
    }

    fun acceptInvitation(token: String, username: String?, displayName: String?, password: String,
        email: String?, phone: String?) {
        if (_state.value.loading || _state.value.session != null || _state.value.invitationPreview == null) return
        if (token.isBlank() || password.length < 12) { updateError("邀请口令不能为空，密码至少 12 位"); return }
        viewModelScope.launch {
            busy(true)
            try {
                val session = api.acceptInvitation(token.trim(), username, displayName, password, email, phone)
                _state.value = _state.value.copy(session = session, invitationPreview = null, error = null)
                enableNotificationRecovery(); consumePendingNotificationCenter(); if (appInForeground) loadHome()
            } catch (failure: Exception) { showFailure(failure) }
            finally { busy(false) }
        }
    }

    fun resetAuthFlow() {
        api.cancelAuthentication()
        _state.value = _state.value.copy(pendingChallenge = null, pendingVerificationLogin = null,
            invitationPreview = null, error = null)
    }

    fun verifyChallenge(code: String) {
        if (_state.value.loading || _state.value.session != null) return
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

    fun cancelChallenge() {
        api.cancelAuthentication()
        _state.value = _state.value.copy(pendingChallenge = null, error = null)
    }

    fun loadHome() {
        val account = _state.value.session ?: return
        if (homeJob?.isActive == true) {
            refreshAgain = true
            return
        }
        homeJob = viewModelScope.launch {
            busy(true)
            try {
                if (appInForeground) realtime.start()
                val local = workspace.bind(account)
                coroutineScope {
                    val refreshStart = preferences.beforeRefresh()
                    val direct = async { section { api.conversations() } }
                    val groups = async { section { api.groups() } }
                    val acceptDirectory = directoryController.homeGuard()
                    val directory = async { section { api.directory() } }
                    val departments = async { section { api.departments() } }
                    val d = direct.await()
                    val g = groups.await()
                    if (_state.value.session !== account) return@coroutineScope
                    val offlineD = d.exceptionOrNull() is java.io.IOException
                    val offlineG = g.exceptionOrNull() is java.io.IOException
                    val dm = d.getOrNull() ?: if (offlineD) runCatching {
                        local.read("direct")?.let(api::decodeDirectIndex)
                    }.getOrNull() else null
                    val gm = g.getOrNull() ?: if (offlineG) runCatching {
                        local.read("groups")?.let(api::decodeGroupIndex)
                    }.getOrNull() else null
                    if (_state.value.session !== account) return@coroutineScope
                    _state.value = _state.value.copy(
                        conversations = preferences.mergeDirect(dm.orEmpty(), refreshStart),
                        groups = preferences.mergeGroups(gm.orEmpty(), refreshStart),
                        offlineIndex = offlineD || offlineG,
                        error = if (d.isFailure || g.isFailure) "部分会话未能刷新" else null)
                    loadNotifications()
                    loadAdminAccess()
                    if (!offlineD) runCatching { local.write("direct", dm?.let(::directIndex), 900) }
                    if (!offlineG) runCatching { local.write("groups", gm?.let(::groupIndex), 900) }
                    val members = directory.await()
                    val units = departments.await()
                    val now = _state.value
                    if (now.session !== account) return@coroutineScope
                    _state.value = now.copy(
                        directory = if (acceptDirectory()) members.getOrNull().orEmpty() else now.directory,
                        directoryFailed = if (acceptDirectory()) members.isFailure else now.directoryFailed,
                        departments = units.getOrNull().orEmpty(),
                        error = now.error ?: if (members.isFailure || units.isFailure) "通讯录暂时无法完整加载" else null)
                }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                if (_state.value.session === account) showFailure(failure)
            } finally {
                if (_state.value.session === account) {
                    busy(false)
                    homeJob = null
                    if (refreshAgain && appInForeground) {
                        refreshAgain = false
                        loadHome()
                    }
                }
            }
        }
    }

    fun selectSection(section: HomeSection) {
        if (section != HomeSection.DIRECTORY) directoryController.close()
        _state.value = _state.value.copy(section = section)
        if (section == HomeSection.WORKBENCH) loadWorkbench()
        if (section == HomeSection.PROFILE) { loadIdentity(); loadNotificationPreference() }
    }

    private fun loadAdminAccess() {
        val account = _state.value.session ?: return
        val epoch = ++adminAccessRequest
        viewModelScope.launch {
            runCatching { api.adminAccess() }
                .onSuccess { access ->
                    if (_state.value.session !== account || epoch != adminAccessRequest) return@onSuccess
                    val visible = adminDomainVisible(access, _state.value.adminDomain)
                    if (!visible) closeAdminWorkspace()
                    _state.value = _state.value.copy(adminAccess = access)
                }
                .onFailure { failure ->
                    if (failure is CancellationException) throw failure
                    if (_state.value.session !== account || epoch != adminAccessRequest) return@onFailure
                    if (failure is ApiException && failure.status == 401) showFailure(failure)
                    else {
                        closeAdminWorkspace()
                        _state.value = _state.value.copy(adminAccess = null)
                    }
                }
        }
    }

    fun openAdminWorkspace() {
        val access = _state.value.adminAccess ?: return
        val domain = when {
            access.enterpriseAdmin -> AdminWorkspaceDomain.ENTERPRISE
            access.platformOperator && access.trustedDevice -> AdminWorkspaceDomain.PLATFORM
            access.operations && access.trustedDevice -> AdminWorkspaceDomain.OPERATIONS
            access.securityAuditor && access.trustedDevice -> AdminWorkspaceDomain.SECURITY
            else -> return
        }
        _state.value = _state.value.copy(adminWorkspaceOpen = true, adminDomain = domain, adminError = null)
        loadAdminDomain(domain)
    }

    fun closeAdminWorkspace() {
        adminRequest++
        _state.value = _state.value.withoutAdminData().copy(adminWorkspaceOpen = false, adminError = null, adminLoading = false)
    }

    fun selectAdminDomain(domain: AdminWorkspaceDomain) {
        if (!adminDomainVisible(_state.value.adminAccess, domain)) return
        if (_state.value.adminWriting || !_state.value.adminWorkspaceOpen) return
        _state.value = _state.value.withoutAdminData().copy(adminDomain = domain, adminError = null)
        loadAdminDomain(domain)
    }

    fun retryAdminWorkspace() = loadAdminDomain(_state.value.adminDomain, _state.value.adminWindow().first)

    fun moveAdminPage(page: Int) {
        val (current, hasNext) = _state.value.adminWindow()
        if (page < 0 || _state.value.adminLoading || (page != current - 1 && !(page == current + 1 && hasNext))) return
        loadAdminDomain(_state.value.adminDomain, page)
    }

    private fun loadAdminDomain(domain: AdminWorkspaceDomain, page: Int = 0) {
        val account = _state.value.session ?: return
        if (!_state.value.adminWorkspaceOpen || _state.value.adminDomain != domain || _state.value.adminWriting) return
        if (!adminDomainVisible(_state.value.adminAccess, domain)) return
        val request = ++adminRequest
        fun active() = request == adminRequest && _state.value.session === account &&
            _state.value.adminWorkspaceOpen && _state.value.adminDomain == domain && adminDomainVisible(_state.value.adminAccess, domain)
        viewModelScope.launch {
            _state.value = _state.value.copy(adminLoading = true, adminError = null)
            try {
                when (domain) {
                    AdminWorkspaceDomain.ENTERPRISE -> {
                        val result = loadEnterpriseSections(api)
                        if (active()) _state.value = result.merge(_state.value)
                    }
                    AdminWorkspaceDomain.PLATFORM -> {
                        val data = api.mobilePlatformSummary(page, 15)
                        if (active()) _state.value = _state.value.copy(mobilePlatformSummary = data)
                    }
                    AdminWorkspaceDomain.OPERATIONS, AdminWorkspaceDomain.SECURITY -> {
                        val data = api.mobileOperationsSummary(page, 15)
                        if (active()) _state.value = _state.value.copy(mobileOperationsSummary = data)
                    }
                }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                if (active()) {
                    if (domain == AdminWorkspaceDomain.ENTERPRISE || failure is ApiException && failure.status in setOf(403, 404)) {
                        _state.value = _state.value.withoutAdminData()
                    }
                    showAdminFailure(failure)
                }
            } finally {
                if (active()) _state.value = _state.value.copy(adminLoading = false)
            }
        }
    }

    private fun <T> submitAdminAction(
        domain: AdminWorkspaceDomain, success: String, send: suspend () -> T, apply: MainUiState.(T) -> MainUiState,
    ) {
        val account = _state.value.session ?: return
        if (!_state.value.canStartAdminChange(domain)) return
        val request = ++adminRequest
        fun active() = request == adminRequest && _state.value.adminWorkspaceOpen && _state.value.adminDomain == domain &&
            adminDomainVisible(_state.value.adminAccess, domain)
        _state.value = _state.value.copy(adminWriting = true, adminReceipt = null)
        viewModelScope.launch {
            try {
                val result = send()
                if (_state.value.session !== account) return@launch
                if (active()) {
                    _state.value = _state.value.apply(result).copy(adminReceipt = success)
                }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                if (_state.value.session !== account) return@launch
                if (failure is ApiException && failure.status == 401) return@launch showFailure(failure)
                if (!active()) return@launch
                if (failure is ApiException && failure.status in setOf(403, 404)) {
                    _state.value = _state.value.withoutAdminData()
                }
                if (failure is java.io.IOException) {
                    _state.value = _state.value.copy(adminError = "未收到操作回执，请先刷新核对服务端状态，不要重复提交。")
                } else showAdminFailure(failure)
            } finally {
                if (_state.value.session === account) {
                    _state.value = _state.value.copy(adminWriting = false)
                    if (!active() && _state.value.adminWorkspaceOpen) retryAdminWorkspace()
                }
            }
        }
    }

    fun changeAdminMemberLifecycle(userId: String, action: String, reason: String, confirmation: String) {
        val current = _state.value
        if (EnterpriseSection.MEMBERS in current.adminUnavailable) return
        val member = current.adminLifecycleUsers.singleOrNull { it.id == userId } ?: return
        if (action !in member.allowedActions(current.session?.userId)) return
        val expected = lifecycleConfirmation(action) ?: return
        if (reason.trim().length !in 2..1000 || confirmation != expected) {
            _state.value = current.copy(adminError = "请填写原因并输入确认词 $expected")
            return
        }
        submitAdminAction(AdminWorkspaceDomain.ENTERPRISE, "成员状态已更新", {
            api.changeLifecycle(userId, action, reason.trim(), confirmation).also { check(it.id == userId) }
        }) { updated ->
            copy(adminLifecycleUsers = adminLifecycleUsers.map { if (it.id == userId) updated else it })
        }
    }

    fun updateAdminRtcPolicy(
        enabled: Boolean,
        audioEnabled: Boolean,
        videoEnabled: Boolean,
        weakNetworkAudioFirst: Boolean,
        reason: String,
        confirmation: String,
    ) {
        if (EnterpriseSection.MEDIA in _state.value.adminUnavailable) return
        val current = _state.value.adminRtcPolicy ?: return
        if (reason.trim().length !in 2..1000 || confirmation != "CONFIRM_RTC_POLICY_CHANGE") {
            _state.value = _state.value.copy(adminError = "请填写变更原因并输入确认词 CONFIRM_RTC_POLICY_CHANGE")
            return
        }
        submitAdminAction(AdminWorkspaceDomain.ENTERPRISE, "通话策略已更新并记录审计，外部媒体就绪度不变", {
            api.updateRtcTenantPolicy(current, enabled, audioEnabled, videoEnabled,
                weakNetworkAudioFirst, reason.trim(), confirmation)
        }) { copy(adminRtcPolicy = it) }
    }

    fun handleAdminRiskAlert(alertId: String, status: String, resolution: String, confirmation: String) {
        val target = _state.value.mobileOperationsSummary?.riskAlerts?.singleOrNull { it.id == alertId } ?: return
        if (!target.canTransitionTo(status)) return
        if (resolution.trim().length !in 2..1000 || confirmation != "CONFIRM_ALERT_HANDLING") {
            _state.value = _state.value.copy(adminError = "请填写处置原因并输入确认词 CONFIRM_ALERT_HANDLING")
            return
        }
        submitAdminAction(AdminWorkspaceDomain.SECURITY, "风险告警处置已审计", {
            api.handleRiskAlert(alertId, status, resolution.trim(), confirmation).also {
                check(it.id == alertId && it.tenantId == target.tenantId)
            }
        }) { updated ->
            val summary = mobileOperationsSummary
            copy(mobileOperationsSummary = summary?.copy(riskAlerts = summary.riskAlerts.map {
                if (it.id == updated.id) updated else it
            }))
        }
    }

    private fun showAdminFailure(failure: Throwable) {
        if (failure is ApiException && SessionLifecyclePolicy.shouldReturnToLogin(failure.status, false)) {
            showFailure(failure)
        } else {
            _state.value = _state.value.copy(adminError = when {
                failure is java.io.IOException -> "网络不可用；已停止加载管理数据，可恢复后重试"
                failure is ApiException && failure.status == 403 -> "当前角色、设备信任或数据范围不允许此操作"
                else -> failure.message?.takeIf(String::isNotBlank) ?: "管理数据加载失败"
            })
        }
    }

    internal val spaces = BusinessSpaceController(_state, viewModelScope, api::businessSpaces,
        { decision, reason ->
            val id = decision.space.id
            when (decision.action) {
                SpaceAction.JOIN, SpaceAction.APPLY -> api.applyToBusinessSpace(id, reason)
                SpaceAction.CANCEL -> api.cancelBusinessSpaceRequest(id)
                SpaceAction.LEAVE -> api.leaveBusinessSpace(id)
                SpaceAction.APPROVE, SpaceAction.REJECT -> api.decideBusinessSpace(
                    id, requireNotNull(decision.request).id, decision.action == SpaceAction.APPROVE)
            }
        }, ::showFailure,
    )

    fun openBusinessSpaces() = spaces.open()
    fun closeBusinessSpaces() = spaces.close()

    internal val notificationSettings = NotificationSettings(
        _state, viewModelScope, api::notificationPreference, api::updateNotificationPreference, ::showFailure,
    )

    fun loadNotificationPreference() = notificationSettings.refresh()

    fun refreshProfile() {
        loadIdentity()
        loadNotificationPreference()
        loadAdminAccess()
    }

    fun selectFilter(filter: ConversationFilter) { _state.value = _state.value.copy(filter = filter) }

    internal val groupCandidatesController = GroupCandidatesController(viewModelScope, _state, { departmentId, creating ->
        coroutineScope {
            val members = async { api.directory(departmentId = departmentId) }
            val templates = async { if (creating) api.groupTemplates() else emptyList() }
            GroupCandidates(members.await(), templates.await())
        }
    }, ::showFailure)

    internal val groupCreator = com.haochat.mobile.group.GroupCreator(
        _state, viewModelScope, groupCandidatesController,
        { draft -> api.createGroup(draft.name.trim(), draft.members.map { it.id }, draft.type, draft.template?.templateKey) },
        ::openGroup, ::showFailure,
    )

    fun openGroupCandidates() = groupCandidatesController.enter()
    fun closeGroupCandidates() = groupCandidatesController.close()
    fun loadGroupCandidates(departmentId: String? = null) = groupCandidatesController.selectDepartment(departmentId)

    fun updateConversationPreference(id: String, group: Boolean, pinned: Boolean? = null, muted: Boolean? = null) {
        preferences.persist(ChatKey(id, group), pinned, muted)
    }

    fun updateConversationDraft(draft: String) {
        val chat = _state.value.selectedChat ?: return
        preferences.edit(ChatKey(chat.id, chat.group), draft.take(4000))
    }

    fun retryDraft() {
        val chat = _state.value.selectedChat ?: return
        val key = ChatKey(chat.id, chat.group)
        if (key.slot in _state.value.failedDrafts) preferences.persist(key)
    }

    fun openConversation(conversation: Conversation) {
        resetGroupWorkspaces()
        if (conversationSwitchRequiresVoiceReset(_state.value.selectedChat, conversation.id, false)) {
            cancelVoiceRecording()
            discardVoiceDraft()
        }
        stopVoicePlayback()
        _state.value = _state.value.copy(selectedChat = SelectedChat(
            conversation.id, conversation.title, false, conversation.draft, conversation.peerMemberType,
            conversation.peerExternalOrganization, conversation.peerBlocked,
        ),
            timelineVisit = ++timelineGeneration, syncedSequence = 0, catchUpPending = false, catchUpRunning = false,
            messages = emptyList(), offlineMessages = false, historyBefore = 0, historyLoading = false,
            messageConfirmations = emptyMap(), replyingToMessageId = null,
            composeImportant = false, groupMembers = emptyList(), mentionedUserIds = emptySet(),
            mentionAll = false, error = null)
        viewModelScope.launch { syncChat(conversation.id, false, reload = true) }
    }

    fun openGroup(group: GroupConversation) {
        val account = _state.value.session ?: return
        resetGroupWorkspaces()
        val memberRequest = ++groupMemberRequest
        if (conversationSwitchRequiresVoiceReset(_state.value.selectedChat, group.id, true)) {
            cancelVoiceRecording()
            discardVoiceDraft()
        }
        stopVoicePlayback()
        _state.value = _state.value.copy(selectedChat = SelectedChat(group.id, group.title, true, group.draft),
            timelineVisit = ++timelineGeneration, syncedSequence = 0, catchUpPending = false, catchUpRunning = false,
            messages = emptyList(), offlineMessages = false, historyBefore = 0, historyLoading = false,
            messageConfirmations = emptyMap(), replyingToMessageId = null,
            composeImportant = false, groupMembers = emptyList(), mentionedUserIds = emptySet(),
            mentionAll = false, error = null)
        viewModelScope.launch {
            try {
                val members = coroutineScope {
                    val sync = async { syncChat(group.id, true, reload = true) }
                    val loadedMembers = async { section { api.groupMembers(group.id) } }
                    sync.await()
                    loadedMembers.await().getOrNull().orEmpty()
                }
                if (_state.value.session === account && memberRequest == groupMemberRequest &&
                    _state.value.selectedChat?.let { it.id == group.id && it.group } == true) {
                    _state.value = _state.value.copy(groupMembers = members)
                }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                if (_state.value.session === account && memberRequest == groupMemberRequest) showFailure(failure)
            }
        }
    }

    fun closeConversation() {
        viewportReceipts.clear()
        resetGroupWorkspaces()
        stopVoicePlayback()
        cancelVoiceRecording()
        discardVoiceDraft()
        meetings.close()
        _state.value = _state.value.copy(selectedChat = null, messages = emptyList(), messageConfirmations = emptyMap(),
            replyingToMessageId = null, composeImportant = false, groupMembers = emptyList(),
            mentionedUserIds = emptySet(), mentionAll = false, groupInfoOpen = false,
            groupPollsOpen = false, groupPolls = emptyList(),
            groupCheckInsOpen = false, groupCheckIns = emptyList(),
            collectionTasksOpen = false, collectionTasks = emptyList())
        if (appInForeground && _state.value.session != null) loadHome()
    }

    fun prepareRtcCall(mode: RtcMediaMode) {
        val chat = _state.value.selectedChat ?: return
        if (chat.group || chat.peerBlocked || _state.value.rtcCall != null) return
        _state.value = _state.value.copy(rtcPreflight = RtcPreflightUiState(chat.title, mode,
            rtcMediaEngine.availability().available, chat.id))
    }

    fun dismissRtcPreflight() {
        _state.value = _state.value.copy(rtcPreflight = null)
    }

    fun confirmRtcPreflight() {
        val preflight = _state.value.rtcPreflight ?: return
        _state.value = _state.value.copy(rtcPreflight = null)
        if (preflight.conversationId == _state.value.selectedChat?.id) startRtcCall(preflight.mode)
    }

    fun startRtcCall(mode: RtcMediaMode = RtcMediaMode.AUDIO) {
        val chat = _state.value.selectedChat ?: return
        if (chat.group || chat.peerBlocked || _state.value.rtcCall != null) return
        getApplication<Application>().rtcBlocker(mode, rtcMediaEngine)?.let { return updateError(it) }
        val attempt = rtcOperations.begin(_state.value.session, null) ?: return
        viewModelScope.launch {
            var outgoing: RtcOperationGate.Operation? = null
            try {
                val created = api.createRtcCall(chat.id, mode.name)
                if (!attempt.owns(_state.value.session, _state.value.rtcCall)) return@launch
                check(created.initiatorUserId == attempt.account.userId && created.conversationId == chat.id &&
                    created.mediaKind == mode.name && created.state == "INVITING")
                val ring = rtcOperations.begin(attempt.account, created.id) ?: return@launch
                outgoing = ring
                _state.value = _state.value.copy(rtcCall = RtcCallUiState(created, RtcCallPhase.OUTGOING, chat.title))
                val ringing = api.rtcCommand(created, "ring")
                if (!ring.accepts(_state.value.session, _state.value.rtcCall, ringing) ||
                    ringing.state != "RINGING") return@launch
                _state.value = _state.value.copy(rtcCall = _state.value.rtcCall?.copy(
                    call = ringing, phase = RtcCallPhase.RINGING, message = "正在等待对方接听",
                ))
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                if ((outgoing ?: attempt).owns(_state.value.session, _state.value.rtcCall)) showFailure(failure)
            } finally {
                outgoing?.finish()
                attempt.finish()
            }
        }
    }

    fun acceptRtcCall() {
        val current = _state.value.rtcCall ?: return
        if (current.phase != RtcCallPhase.INCOMING || current.call.calleeUserId != _state.value.session?.userId) return
        val mode = if (current.call.mediaKind == "VIDEO") RtcMediaMode.VIDEO else RtcMediaMode.AUDIO
        getApplication<Application>().rtcBlocker(mode, rtcMediaEngine)?.let {
            _state.value = _state.value.copy(rtcCall = current.copy(message = it))
            return
        }
        acceptRtcCallWithMedia()
    }
    fun rejectRtcCall() = rtcAction("reject", RtcCallPhase.ENDED, "USER_REJECTED")
    fun cancelRtcCall() = rtcAction("cancel", RtcCallPhase.ENDED)
    fun hangupRtcCall() = rtcAction("hangup", RtcCallPhase.ENDED, "USER_HANGUP")
    fun retryRtcConnection() = reconnectRtcCall()

    fun canEnterRtcPictureInPicture(): Boolean =
        _state.value.allowsCallWindow(rtcMediaEngine.availability().available)

    fun toggleRtcMute() {
        val current = _state.value.rtcCall ?: return
        if (current.phase != RtcCallPhase.CONNECTED) return
        val muted = !current.muted
        val result = rtcMediaEngine.setMicrophoneEnabled(!muted)
        if (result.success) {
            _state.value = _state.value.copy(rtcCall = current.copy(muted = muted, message = null))
        } else showRtcMediaFailure(current, result.message)
    }

    fun toggleRtcSpeaker() {
        _state.value = _state.value.copy(rtcCall = _state.value.rtcCall?.let {
            val route = if (it.audioRoute == RtcAudioRoute.SPEAKER) RtcAudioRoute.EARPIECE else RtcAudioRoute.SPEAKER
            it.copy(speaker = route == RtcAudioRoute.SPEAKER, bluetooth = false, audioRoute = route)
        })
    }

    fun setRtcAudioRoute(route: RtcAudioRoute) {
        val current = _state.value.rtcCall ?: return
        if (current.phase != RtcCallPhase.CONNECTED) return
        val result = rtcMediaEngine.setAudioRoute(route)
        if (result.success) {
            _state.value = _state.value.copy(rtcCall = current.copy(
                speaker = route == RtcAudioRoute.SPEAKER,
                bluetooth = route == RtcAudioRoute.BLUETOOTH,
                audioRoute = route,
                message = null,
            ))
        } else showRtcMediaFailure(current, result.message)
    }

    fun toggleRtcCamera() {
        val current = _state.value.rtcCall ?: return
        if (current.phase != RtcCallPhase.CONNECTED || current.call.mediaKind != "VIDEO") return
        val enabled = !current.cameraEnabled
        val result = rtcMediaEngine.setCameraEnabled(enabled)
        if (result.success) {
            _state.value = _state.value.copy(rtcCall = current.copy(cameraEnabled = enabled, message = null))
        } else showRtcMediaFailure(current, result.message)
    }

    fun switchRtcCamera() {
        val current = _state.value.rtcCall ?: return
        if (current.phase != RtcCallPhase.CONNECTED || current.call.mediaKind != "VIDEO" || !current.cameraEnabled) return
        val result = rtcMediaEngine.switchCamera()
        if (result.success) {
            _state.value = _state.value.copy(rtcCall = current.copy(frontCamera = !current.frontCamera, message = null))
        } else showRtcMediaFailure(current, result.message)
    }

    fun dismissRtcCall() {
        rtcOperations.invalidate()
        rtcMediaEngine.stop("DISMISSED")
        _state.value = _state.value.copy(rtcCall = null)
    }

    fun openRtcHistory() = callHistory.open()
    fun closeRtcHistory() = callHistory.close()
    fun loadRtcHistory() = callHistory.refresh()

    fun returnToHistoryChat(record: RtcCallHistory) {
        val current = _state.value
        if (!current.rtcHistoryOpen || current.rtcHistory.none { it === record } || current.voiceDraft != null ||
            current.voiceRecording || current.voiceSending || current.mediaSending || current.messageSending) return
        val chat = current.historyChat(record) ?: return
        callHistory.close()
        if (current.selectedChat?.id != chat.id || current.selectedChat.group) openConversation(chat)
    }

    fun openRtcMeetings() {
        stopVoicePlayback()
        meetings.open()
    }

    fun joinRtcMeeting() = meetings.act("join")
    fun leaveRtcMeeting() = meetings.act("leave")
    fun manageRtcMeetingParticipant(participant: RtcMeetingParticipantUi, action: String) =
        meetings.act(action, participant.userId)

    fun openRtcCall(callId: String) { viewModelScope.launch { refreshRtcCall(callId) } }

    fun handleRtcNotificationAction(callId: String, action: String) {
        viewModelScope.launch {
            refreshRtcCall(callId)
            val incoming = _state.value.rtcCall ?: return@launch
            if (incoming.call.id != callId || incoming.phase != RtcCallPhase.INCOMING) return@launch
            when (action) {
                RtcIncomingCallNotification.ACTION_ACCEPT -> acceptRtcCall()
                RtcIncomingCallNotification.ACTION_REJECT -> rejectRtcCall()
            }
        }
    }

    private fun rtcAction(command: String, phase: RtcCallPhase, reason: String? = null) {
        val current = _state.value.rtcCall ?: return
        val attempt = rtcOperations.begin(_state.value.session, current.call.id, ending = true) ?: return
        rtcMediaEngine.stop(command.uppercase())
        viewModelScope.launch {
            try {
                val updated = api.rtcCommand(current.call, command, reason)
                if (!attempt.accepts(_state.value.session, _state.value.rtcCall, updated)) return@launch
                _state.value = _state.value.copy(rtcCall = current.copy(call = updated, phase = phase, message = null))
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                if (!attempt.owns(_state.value.session, _state.value.rtcCall)) return@launch
                _state.value = _state.value.copy(rtcCall = current.copy(
                    phase = RtcCallPhase.ERROR, message = "本机媒体已停止，请刷新确认通话状态",
                ))
            } finally {
                attempt.finish()
            }
        }
    }

    private fun acceptRtcCallWithMedia() = connectMedia(reconnect = false)
    private fun reconnectRtcCall() = connectMedia(reconnect = true)

    private fun connectMedia(reconnect: Boolean) {
        val current = _state.value.rtcCall ?: return
        if (reconnect && current.phase != RtcCallPhase.RECONNECTING) return
        val attempt = rtcOperations.begin(_state.value.session, current.call.id) ?: return
        fun active() = attempt.owns(_state.value.session, _state.value.rtcCall)
        fun accepts(reply: RtcCall) = attempt.accepts(_state.value.session, _state.value.rtcCall, reply)
        viewModelScope.launch {
            var accepted: RtcCall? = if (reconnect) current.call else null
            try {
                if (reconnect) {
                    val network = getApplication<Application>().rtcNetworkType()
                    if (network == RtcNetworkType.OFFLINE) return@launch updateError("网络仍未恢复，请联网后重试")
                    check(rtcMediaEngine.onNetworkChanged(network).success)
                } else {
                    val call = api.rtcCommand(current.call, "accept")
                    if (!accepts(call)) return@launch
                    check(call.state == "CONNECTING")
                    accepted = call
                    _state.value = _state.value.copy(rtcCall = current.copy(
                        call = call, phase = RtcCallPhase.CONNECTING, message = "正在建立安全媒体连接",
                    ))
                    val session = api.rtcMediaSession(call.id)
                    if (!accepts(call)) return@launch
                    val config = session.forCall(call, attempt.account.userId, java.time.Instant.now())
                    check(rtcMediaEngine.prepare(config).success)
                    check(rtcMediaEngine.start().success)
                }
                val call = requireNotNull(accepted)
                check(rtcMediaEngine.connected(call.id))
                val reply = api.rtcCommand(call, if (reconnect) "reconnect" else "connected")
                if (!accepts(reply)) return@launch
                check(reply.state == "CONNECTED")
                accepted = reply
                check(rtcMediaEngine.connected(reply.id))
                _state.value = _state.value.copy(rtcCall = _state.value.rtcCall?.copy(
                    call = reply, phase = RtcCallPhase.CONNECTED, message = null,
                ))
            } catch (failure: Exception) {
                if (active()) rtcMediaEngine.stop(if (reconnect) "RECONNECT_FAILED" else "ACCEPT_FAILED")
                if (failure is CancellationException) throw failure
                if (!active()) return@launch
                val terminal = accepted?.takeIf(::accepts)?.let { call ->
                    try {
                        api.rtcCommand(call, "hangup", if (reconnect) "NETWORK_LOST" else "MEDIA_UNAVAILABLE")
                    } catch (cancel: CancellationException) { throw cancel }
                    catch (_: Exception) { null }
                }
                if (!active()) return@launch
                _state.value = _state.value.copy(rtcCall = _state.value.rtcCall?.let {
                    it.copy(call = terminal?.takeIf(::accepts) ?: it.call, phase = RtcCallPhase.ERROR,
                        message = if (reconnect) "网络重连失败，通话未恢复" else "媒体不可用，已安全停止连接")
                })
            } finally {
                attempt.finish()
            }
        }
    }

    private fun showRtcMediaFailure(current: RtcCallUiState, message: String?) {
        _state.value = _state.value.copy(rtcCall = current.copy(
            message = message ?: "媒体控制不可用，状态未改变",
        ))
    }

    fun discardPendingText() {
        val state = _state.value
        val account = state.session ?: return
        val chat = state.selectedChat ?: return
        val slot = ChatKey(chat.id, chat.group).slot
        if (state.messageSending || slot !in state.pendingTexts) return
        _state.value = state.copy(messageSending = true)
        viewModelScope.launch {
            try {
                workspace.bind(account).write("out:$slot", null)
                if (_state.value.session === account) _state.value = _state.value.copy(pendingTexts = _state.value.pendingTexts - slot)
            } catch (failure: Exception) { showFailure(failure) }
            finally { if (_state.value.session === account) _state.value = _state.value.copy(messageSending = false) }
        }
    }

    fun sendMessage(content: String, deliveryReason: String? = null, retry: Boolean = false) {
        if (_state.value.messageSending) return
        val chat = _state.value.selectedChat ?: return
        val account = _state.value.session ?: return
        val key = ChatKey(chat.id, chat.group)
        val local = workspace.bind(account)
        val draftRevision = preferences.revision(key)
        val visit = _state.value.timelineVisit
        val pending = _state.value.pendingTexts[key.slot]
        if (!retry && pending != null) return updateError("请先处理上一条待发送消息")
        val command = if (retry) pending ?: return else PendingText(chat.id, chat.group, content.trim(),
            _state.value.replyingToMessageId, _state.value.composeImportant,
            _state.value.mentionedUserIds.toList(), _state.value.mentionAll, deliveryReason)
        val clean = command.text
        if (clean.isEmpty() || command.target != chat.id || command.group != chat.group) return
        val replyToMessageId = command.reply
        val important = command.important
        val mentions = command.mentions
        val mentionAll = command.everyone
        if (!retry && chat.group && (mentions.isNotEmpty() || mentionAll)) {
            _state.value.mentionIssue(MentionSelection(mentions.toSet(), mentionAll), chat.id, visit)?.let {
                return updateError(it)
            }
        }
        _state.value = _state.value.copy(messageSending = true, error = null)
        viewModelScope.launch {
            try {
                val previous = local.read("out:${key.slot}")?.let(PendingText::decode)
                if (_state.value.session !== account) return@launch
                if (previous != null && previous.id != command.id) {
                    _state.value = _state.value.copy(pendingTexts = _state.value.pendingTexts + (key.slot to previous))
                    return@launch
                }
                _state.value = _state.value.copy(pendingTexts = _state.value.pendingTexts + (key.slot to command))
                local.write("out:${key.slot}", command.encode(), 86400)
                if (_state.value.session !== account) return@launch
                val sent = command.send(api)
                if (_state.value.session !== account) return@launch
                _state.value = _state.value.copy(pendingTexts = _state.value.pendingTexts - key.slot)
                runCatching { local.write("out:${key.slot}", null) }
                if (_state.value.session !== account) return@launch
                mergeMessages(chat.id, chat.group, listOf(sent))
                if (!key.matches(_state.value) || _state.value.timelineVisit != visit ||
                    draftRevision != preferences.revision(key) || _state.value.selectedChat?.draft?.trim() != clean) return@launch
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
                    preferences.edit(key, "", immediate = true)
                }
            } catch (failure: Exception) { if (_state.value.session === account) showFailure(failure) }
            finally {
                if (_state.value.session === account) _state.value = _state.value.copy(messageSending = false)
            }
        }
    }

    fun replyToMessage(messageId: String) {
        if (_state.value.messages.any { it.id == messageId && it.recalledAt == null }) {
            _state.value = _state.value.copy(replyingToMessageId = messageId)
        }
    }

    fun cancelMessageReply() { _state.value = _state.value.copy(replyingToMessageId = null) }

    fun toggleComposeImportant() {
        val chat = _state.value.selectedChat
        val role = _state.value.groups.firstOrNull { it.id == chat?.id }?.role
        if (chat?.group != true || !canSendControlledImportant(role, _state.value.session?.role)) {
            updateError("受控重要通知仅允许群主、群管理员或企业管理员发起")
            return
        }
        _state.value = _state.value.copy(composeImportant = !_state.value.composeImportant)
    }

    internal fun applyMentions(selection: MentionSelection, groupId: String, visit: Long): Boolean {
        val now = _state.value
        val issue = now.mentionIssue(selection, groupId, visit)
        if (issue != null) {
            updateError(issue)
            return false
        }
        _state.value = now.copy(mentionedUserIds = selection.people, mentionAll = selection.everyone)
        return true
    }

    internal fun mentionFromGroupInfo(member: GroupMember, groupId: String, visit: Long) {
        val snapshot = groupManagement.state.value.takeIf { it.ready }?.snapshot ?: return
        if (snapshot.group.id != groupId || member !in snapshot.members) return
        val selection = _state.value.addMention(member, groupId, visit)
            ?: return updateError("当前成员不可提及，请在输入区重新选择")
        if (applyMentions(selection, groupId, visit)) closeGroupInfo()
    }

    fun clearMentions() { _state.value = _state.value.copy(
        mentionedUserIds = emptySet(), mentionAll = false,
    ) }

    fun openGroupInfo() {
        if (_state.value.selectedChat?.group != true) return
        groupMemberRequest++
        _state.value = _state.value.copy(groupInfoOpen = true)
        groupManagement.enter()
    }

    fun closeGroupInfo() {
        groupCandidatesController.close()
        groupManagement.close()
        _state.value = _state.value.copy(groupInfoOpen = false)
    }

    private var groupMemberRequest = 0L
    internal val groupManagement = GroupManagementController(viewModelScope, {
        val current = _state.value
        val account = current.session
        val chat = current.selectedChat?.takeIf { it.group && current.groupInfoOpen }
        if (account != null && chat != null) GroupManagementContext(account, chat.id) else null
    }, { groupId ->
        val group = api.groups().firstOrNull { it.id == groupId }
            ?: throw ApiException(404, null, "Group unavailable")
        GroupManagementSnapshot(group, api.groupMembers(groupId))
    }, { snapshot ->
        val current = _state.value
        _state.value = current.copy(
            groups = current.groups.map {
                if (it.id == snapshot.group.id) snapshot.group.copy(
                    draft = it.draft, pinned = it.pinned, muted = it.muted,
                    lastSequence = it.lastSequence, unreadCount = it.unreadCount,
                    latestContent = it.latestContent, latestCreatedAt = it.latestCreatedAt,
                ) else it
            },
            groupMembers = snapshot.members,
            selectedChat = current.selectedChat?.copy(title = snapshot.group.title),
        )
    }, { _state.value = _state.value.copy(groupMembers = emptyList()) }, { groupId ->
        closeConversation()
        _state.value = _state.value.copy(groups = _state.value.groups.filterNot { it.id == groupId },
            notice = "已离开该群聊", error = null)
    }, ::showFailure)

    internal val groupSummary = GroupSummaryController(viewModelScope, {
        val current = _state.value
        val account = current.session
        val group = current.selectedChat?.takeIf { it.group }
        if (account != null && group != null) GroupSummaryContext(account, group.id) else null
    }, api::groupWorkspaceSummary, ::showFailure)

    internal val pollWorkspace = GroupWorkspaceController(GroupWorkspaceKind.POLL, viewModelScope, _state,
        api::groupPolls, { copy(groupPolls = it) }, { updated ->
            copy(groupPolls = (groupPolls.filterNot { it.id == updated.id } + updated)
                .sortedWith(compareBy<GroupPoll> { it.status != "OPEN" }.thenByDescending { it.closesAt }))
        }, ::showFailure)
    internal val checkInWorkspace = GroupWorkspaceController(GroupWorkspaceKind.CHECK_IN, viewModelScope, _state,
        api::groupCheckIns, { copy(groupCheckIns = it) }, { updated ->
            copy(groupCheckIns = (groupCheckIns.filterNot { it.id == updated.id } + updated)
                .sortedWith(compareBy<GroupCheckIn> { it.status !in setOf("OPEN", "PENDING") }.thenByDescending { it.endsAt }))
        }, ::showFailure)
    internal val collectionWorkspace = GroupWorkspaceController(GroupWorkspaceKind.COLLECTION, viewModelScope, _state,
        api::collectionTasks, { copy(collectionTasks = it) }, { updated ->
            copy(collectionTasks = (collectionTasks.filterNot { it.id == updated.id } + updated)
                .sortedWith(compareBy<CollectionTask> { it.status != "OPEN" }.thenByDescending { it.dueAt }))
        }, ::showFailure)

    private fun resetGroupWorkspaces() {
        groupCandidatesController.close()
        groupMemberRequest++
        closeGroupInfo()
        groupSummary.close()
        pollWorkspace.close()
        checkInWorkspace.close()
        collectionWorkspace.close()
    }

    private fun canManageCurrentGroup() = _state.value.groups.firstOrNull { it.id == _state.value.selectedChat?.id }
        ?.role in setOf("OWNER", "ADMIN")

    internal fun openGroupTask(snapshot: com.haochat.mobile.group.GroupSummaryState,
        shortcut: com.haochat.mobile.group.GroupTaskShortcut) {
        val current = _state.value
        if (current.groupPollsOpen || current.groupCheckInsOpen || current.collectionTasksOpen || current.groupInfoOpen) return
        if (!groupSummary.resolve(snapshot, shortcut, java.time.Instant.now())) {
            if (current.selectedChat?.id == snapshot.groupId) groupSummary.refresh()
            return
        }
        when (shortcut.kind) {
            GroupWorkspaceKind.POLL -> pollWorkspace.enter(shortcut.link.id)
            GroupWorkspaceKind.CHECK_IN -> checkInWorkspace.enter(shortcut.link.id)
            GroupWorkspaceKind.COLLECTION -> collectionWorkspace.enter(shortcut.link.id)
        }
    }

    fun openGroupPolls() = pollWorkspace.enter()
    fun closeGroupPolls() = pollWorkspace.close()

    fun createGroupPoll(
        title: String, description: String, multiple: Boolean, anonymous: Boolean,
        closesAt: String, options: List<String>,
        resultVisibility: String = "ALWAYS", maxChoices: Int? = null,
    ) {
        if (!canManageCurrentGroup()) return
        val chat = _state.value.selectedChat?.takeIf { it.group } ?: return
        mutateGroupPoll("投票已创建") {
            api.createGroupPoll(chat.id, title.trim(), description.trim(), if (multiple) "MULTIPLE" else "SINGLE",
                if (multiple) maxChoices ?: options.size else 1, anonymous, closesAt, options.map(String::trim), resultVisibility)
        }
    }

    fun voteGroupPoll(snapshot: GroupPoll, optionIds: List<String>) {
        val pollId = snapshot.id
        val chat = _state.value.selectedChat?.takeIf { it.group } ?: return
        val poll = _state.value.groupPolls.firstOrNull { it.id == pollId && it.status == "OPEN" } ?: return
        if (poll.taskView(java.time.Instant.now()).phase != GroupTaskPhase.ACTIVE) {
            return pollWorkspace.requireRefresh("该投票当前不可提交，请刷新核对截止时间。")
        }
        if (poll !== snapshot || chat.id != poll.groupId ||
            poll.voteSelection(optionIds.toSet(), java.time.Instant.now()) != optionIds) return
        mutateGroupPoll("投票已提交") { api.voteGroupPoll(chat.id, pollId, optionIds) }
    }

    fun closeGroupPoll(pollId: String) {
        val chat = _state.value.selectedChat?.takeIf { it.group } ?: return
        if (_state.value.groupPolls.none { it.id == pollId && it.canManage && it.status == "OPEN" }) return
        mutateGroupPoll("投票已关闭") { api.closeGroupPoll(chat.id, pollId) }
    }

    private fun mutateGroupPoll(notice: String, action: suspend () -> GroupPoll) = pollWorkspace.submit(notice, action)

    fun openGroupCheckIns() = checkInWorkspace.enter()
    fun closeGroupCheckIns() = checkInWorkspace.close()

    internal fun createGroupCheckIn(draft: CheckInDraft, location: com.haochat.mobile.location.LocationSample): String? {
        if (!canManageCurrentGroup()) return "当前没有创建权限，请返回群聊核对。"
        val now = java.time.Instant.now()
        draft.problem(now)?.let { return it }
        val chat = _state.value.selectedChat?.takeIf { it.group } ?: return "请返回群聊后重试。"
        mutateGroupCheckIn("群签到已创建") {
            api.createGroupCheckIn(chat.id, draft.title.trim(), draft.purpose.trim(), location.latitude, location.longitude,
                draft.radius.toInt(), draft.effectiveStart(now).toString(), draft.endsAt.toString())
        }
        return null
    }

    fun submitGroupCheckIn(checkInId: String, latitude: Double, longitude: Double, accuracyMeters: Double) {
        val chat = _state.value.selectedChat?.takeIf { it.group } ?: return
        val checkIn = _state.value.groupCheckIns.firstOrNull { it.id == checkInId && !it.signedByMe } ?: return
        if (checkIn.taskView(java.time.Instant.now()).phase != GroupTaskPhase.ACTIVE) {
            return checkInWorkspace.requireRefresh("本次定位返回时签到已不在有效时间内，请刷新核对。")
        }
        mutateGroupCheckIn("签到成功") {
            api.submitGroupCheckIn(chat.id, checkInId, latitude, longitude, accuracyMeters)
        }
    }

    fun requestGroupCheckInMakeup(checkInId: String, reason: String) {
        val chat = _state.value.selectedChat?.takeIf { it.group } ?: return
        if (_state.value.groupCheckIns.none { it.id == checkInId && it.canRequestMakeup() } || reason.isBlank() || reason.length > 500) return
        mutateGroupCheckIn("补签申请已提交") { api.requestGroupCheckInMakeup(chat.id, checkInId, reason.trim()) }
    }

    fun decideGroupCheckInMakeup(checkInId: String, requestId: String, approve: Boolean, note: String) {
        val chat = _state.value.selectedChat?.takeIf { it.group } ?: return
        if (!canDecideMakeup(_state.value.groupCheckIns.firstOrNull { it.id == checkInId }, requestId) || note.length > 500) return
        mutateGroupCheckIn(if (approve) "补签已批准" else "补签已拒绝") {
            api.decideGroupCheckInMakeup(chat.id, checkInId, requestId, approve, note.trim())
        }
    }

    fun closeGroupCheckIn(checkInId: String) {
        val chat = _state.value.selectedChat?.takeIf { it.group } ?: return
        if (_state.value.groupCheckIns.none { it.id == checkInId && it.canManage && it.status in setOf("OPEN", "PENDING") }) return
        mutateGroupCheckIn("签到已关闭") { api.closeGroupCheckIn(chat.id, checkInId) }
    }

    private fun mutateGroupCheckIn(notice: String, action: suspend () -> GroupCheckIn) = checkInWorkspace.submit(notice, action)

    fun openCollectionTasks() = collectionWorkspace.enter()
    fun closeCollectionTasks() = collectionWorkspace.close()

    internal fun createCollectionTask(draft: CollectionDraft) {
        if (!canManageCurrentGroup() || draft.problem() != null) return
        val chat = _state.value.selectedChat?.takeIf { it.group } ?: return
        mutateCollectionTask("资料收集已发布") {
            api.createCollectionTask(chat.id, draft.title.trim(), draft.description.trim(), draft.dueAt.toString(), draft.fields)
        }
    }

    fun submitCollectionTask(snapshot: CollectionTask, values: Map<String, String>) {
        val taskId = snapshot.id
        val user = _state.value.session?.userId ?: return
        val chat = _state.value.selectedChat?.takeIf { it.group } ?: return
        val task = _state.value.collectionTasks.firstOrNull { it.id == taskId } ?: return
        if (task.taskView(java.time.Instant.now()).phase != GroupTaskPhase.ACTIVE) {
            return collectionWorkspace.requireRefresh("资料收集当前不可提交，请刷新核对截止时间。")
        }
        if (task.groupId != chat.id || !task.matchesDraft(snapshot, user) || task.reviewAnswers(values, user) != values) {
            return collectionWorkspace.requireRefresh("资料已变化，请刷新核对本人提交内容。")
        }
        mutateCollectionTask("资料已提交") { api.submitCollectionTask(chat.id, taskId, values) }
    }

    fun closeCollectionTask(taskId: String) {
        val chat = _state.value.selectedChat?.takeIf { it.group } ?: return
        if (_state.value.collectionTasks.none { it.id == taskId && it.canManage && it.status == "OPEN" }) return
        mutateCollectionTask("资料收集已关闭") { api.closeCollectionTask(chat.id, taskId) }
    }

    private fun mutateCollectionTask(notice: String, action: suspend () -> CollectionTask) = collectionWorkspace.submit(notice, action)

    private fun currentManagedGroup() = groupManagement.state.value.takeIf { it.ready }?.snapshot?.group
        ?.takeIf { it.role in setOf("OWNER", "ADMIN") }

    fun updateGroupProfile(name: String, description: String) {
        if (currentManagedGroup() == null || name.isBlank() || name.trim().length > 80 || description.length > 500) return
        groupManagement.submit("群资料已更新") { groupId ->
            api.updateGroupProfile(groupId, name.trim(), description.trim())
        }
    }

    fun updateGroupPolicy(muteAll: Boolean, memberListVisibility: String) {
        if (currentManagedGroup() == null || memberListVisibility !in setOf("ALL_MEMBERS", "MANAGERS_ONLY")) return
        groupManagement.submit("群治理策略已更新") { groupId ->
            api.updateGroupPolicy(groupId, muteAll, memberListVisibility)
        }
    }

    fun inviteGroupMembers(userIds: List<String>) {
        if (currentManagedGroup() == null || !groupCandidatesController.ready) return
        val existing = groupManagement.state.value.snapshot?.members.orEmpty().mapTo(mutableSetOf()) { it.userId }
        val invited = userIds.filterNot { it in existing }.distinct()
        if (invited.isEmpty()) return
        groupManagement.submit("成员已加入群聊") { groupId -> api.inviteGroupMembers(groupId, invited) }
    }

    fun removeGroupMember(userId: String) = mutateGroupMembership("成员已移出群聊", userId) { groupId ->
        api.removeGroupMember(groupId, userId)
    }

    fun changeGroupMemberRole(userId: String, role: String) {
        if (role !in setOf("ADMIN", "MEMBER") || currentManagedGroup()?.role != "OWNER") return
        mutateGroupMembership(if (role == "ADMIN") "已设为管理员" else "已取消管理员", userId) { groupId ->
            api.changeGroupMemberRole(groupId, userId, role)
        }
    }

    fun transferGroupOwner(userId: String) {
        if (currentManagedGroup()?.role != "OWNER") return
        mutateGroupMembership("群主已转让", userId) { groupId -> api.transferGroupOwner(groupId, userId) }
    }

    fun updateGroupMemberMute(userId: String, mutedUntil: String?) = mutateGroupMembership(
        if (mutedUntil == null) "成员禁言已解除" else "成员已禁言 24 小时", userId,
    ) { groupId -> api.updateGroupMemberMute(groupId, userId, mutedUntil) }

    fun leaveCurrentGroup() {
        val group = groupManagement.state.value.takeIf { it.ready }?.snapshot?.group ?: return
        if (group.role == "OWNER") return
        groupManagement.submit("已退出群聊", exit = true) { api.leaveGroup(it) }
    }

    fun dissolveCurrentGroup() {
        if (currentManagedGroup()?.role != "OWNER") return
        groupManagement.submit("群聊已解散", exit = true) { api.dissolveGroup(it) }
    }

    private fun mutateGroupMembership(success: String, userId: String, action: suspend (String) -> Unit) {
        val group = currentManagedGroup() ?: return
        val member = groupManagement.state.value.snapshot?.members?.firstOrNull { it.userId == userId } ?: return
        if (!canManageMember(group.role, member.role, member.userId == _state.value.session?.userId)) return
        groupManagement.submit(success, action = action)
    }

    fun publishGroupAnnouncement(content: String) {
        val group = currentManagedGroup() ?: return
        val clean = content.trim()
        if (clean.isEmpty() || clean.length > 2000) return
        groupManagement.submit("群公告已发布") { groupId -> api.publishAnnouncement(groupId, group.title, clean) }
    }

    fun editMessage(messageId: String, content: String) {
        val clean = content.trim()
        if (clean.isEmpty()) return updateError("消息内容不能为空")
        reviseMessage(messageId) { chat -> api.editMessage(chat.id, messageId, clean, chat.group) }
    }

    fun recallMessage(messageId: String) {
        reviseMessage(messageId) { chat -> api.recallMessage(chat.id, messageId, chat.group) }
    }

    private fun reviseMessage(messageId: String, request: suspend (SelectedChat) -> ChatMessage) {
        val account = _state.value.session ?: return
        val chat = _state.value.selectedChat ?: return
        val key = ChatKey(chat.id, chat.group)
        val original = _state.value.messages.find { it.id == messageId && it.recalledAt == null } ?: return
        val revision = revisions.version(key)
        viewModelScope.launch {
            try {
                val updated = request(chat)
                if (_state.value.session !== account) return@launch
                check(updated.conversationId == chat.id && updated.id == messageId && updated.sequence == original.sequence)
                val unchanged = revision == revisions.version(key)
                invalidateTimeline(key, original.sequence)
                if (updated.recalledAt != null) {
                    _state.value = _state.value.copy(favoriteMessageIds = _state.value.favoriteMessageIds - messageId)
                }
                if (key.matches(_state.value)) {
                    if (unchanged || updated.recalledAt != null) mergeMessages(chat.id, chat.group, listOf(updated))
                    syncChat(chat.id, chat.group)
                }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                if (_state.value.session === account) showFailure(failure)
            }
        }
    }

    internal val forwarding = com.haochat.mobile.messaging.MessageForwarding(
        _state, viewModelScope,
        send = { request ->
            api.forwardMessages(request.source.id, request.source.group, request.items.map(ChatMessage::id),
                request.target.key.id, request.target.key.group, request.items.size > 1, request.clientId)
        },
        refresh = { target, same ->
            if (same) syncChat(target.id, target.group) else loadHome()
        },
        failure = ::showFailure,
    )

    internal val chatMediaSender = com.haochat.mobile.messaging.ChatMediaSender(
        _state, viewModelScope, { name, type, bytes -> api.uploadFile(name, type, bytes) },
        api::sendFileMessage, ::mergeMessages, ::showFailure,
    )

    fun startVoiceRecording() {
        val current = _state.value
        if (!appInForeground || current.session == null || current.selectedChat?.peerBlocked != false ||
            current.voiceRecording || current.voiceSending || current.voiceDraft != null || current.rtcCall != null ||
            current.rtcMeeting != null || current.rtcPreflight != null) return
        stopVoicePlayback()
        discardVoiceDraft()
        try {
            voiceMedia.startRecording()
            _state.value = _state.value.copy(
                voiceRecording = true,
                voiceRecordingSeconds = 0,
                error = null,
                notice = null,
            )
            voiceRecordingTicker?.cancel()
            voiceRecordingTicker = viewModelScope.launch {
                while (_state.value.voiceRecording) {
                    delay(1000)
                    val next = (_state.value.voiceRecordingSeconds + 1).coerceAtMost(60)
                    _state.value = _state.value.copy(voiceRecordingSeconds = next)
                    if (next >= 60) {
                        stopVoiceRecording()
                        break
                    }
                }
            }
        } catch (failure: Exception) {
            showFailure(failure)
        }
    }

    fun stopVoiceRecording() {
        if (!_state.value.voiceRecording) return
        voiceRecordingTicker?.cancel()
        voiceRecordingTicker = null
        try {
            val result = voiceMedia.stopRecording()
            if (result.durationMillis < 1000L) {
                result.file.delete()
                _state.value = _state.value.copy(
                    voiceRecording = false,
                    voiceRecordingSeconds = 0,
                    error = "语音不足 1 秒，请重新录制",
                )
                return
            }
            _state.value = _state.value.copy(
                voiceRecording = false,
                voiceRecordingSeconds = 0,
                voiceDraft = result.toDraft(),
                error = null,
            )
        } catch (failure: Exception) {
            voiceMedia.cancelRecording()
            _state.value = _state.value.copy(voiceRecording = false, voiceRecordingSeconds = 0)
            showFailure(failure)
        }
    }

    fun cancelVoiceRecording() {
        voiceRecordingTicker?.cancel()
        voiceRecordingTicker = null
        voiceMedia.cancelRecording()
        _state.value = _state.value.copy(voiceRecording = false, voiceRecordingSeconds = 0, error = null)
    }

    fun discardVoiceDraft() {
        _state.value.voiceDraft?.filePath?.let { File(it).delete() }
        stopVoicePlayback()
        _state.value = _state.value.copy(voiceDraft = null)
    }

    fun previewVoiceDraft() {
        val draft = _state.value.voiceDraft ?: return
        val visit = TimelineVisit.capture(_state.value) ?: return
        voicePlayback.toggle("draft", {
            val state = _state.value
            visit.current(state) && appInForeground && state.voiceDraft === draft && !state.voiceSending &&
                state.rtcCall == null && state.rtcMeeting == null && state.rtcPreflight == null
        }, { File(draft.filePath) }, {}, { _, _ -> updateError("试听失败，请检查录音或重新录制") })
    }

    fun stopVoicePlayback() = voicePlayback.stop()

    fun sendVoiceDraft() {
        val account = _state.value.session ?: return
        val chat = _state.value.selectedChat ?: return
        val draft = _state.value.voiceDraft ?: return
        if (_state.value.voiceSending || chat.peerBlocked) return
        val key = ChatKey(chat.id, chat.group)
        fun current() = _state.value.session === account && key.matches(_state.value) &&
            _state.value.voiceDraft?.clientMessageId == draft.clientMessageId
        stopVoicePlayback()
        _state.value = _state.value.copy(voiceSending = true, error = null, notice = null)
        viewModelScope.launch {
            try {
                val file = File(draft.filePath)
                val fileId = draft.uploadedFileId ?: run {
                    val bytes = withContext(Dispatchers.IO) {
                        require(file.isFile && file.length() in 1L..MAX_VOICE_BYTES)
                        file.readBytes()
                    }
                    if (!current()) return@launch
                    val uploaded = api.uploadFile(file.name, "audio/mp4", bytes)
                    if (!current()) return@launch
                    _state.value = _state.value.copy(voiceDraft = draft.copy(uploadedFileId = uploaded.id))
                    uploaded.id
                }
                val sent = api.sendVoiceMessage(chat.id, chat.group, fileId, draft.durationSeconds, draft.clientMessageId)
                if (!current()) return@launch
                mergeMessages(chat.id, chat.group, listOf(sent))
                file.delete()
                _state.value = _state.value.copy(voiceDraft = null, notice = "语音已发送", error = null)
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                if (!current()) return@launch
                when {
                    failure is ApiException && failure.status == 401 -> showFailure(failure)
                    failure is IllegalArgumentException -> updateError("录音草稿已失效或过大，请重新录制")
                    else -> updateError("语音发送失败，录音已保留，可重试")
                }
            } finally {
                if (_state.value.session === account) _state.value = _state.value.copy(voiceSending = false)
            }
        }
    }

    fun playVoiceMessage(message: ChatMessage) {
        val account = _state.value.session ?: return
        val chat = _state.value.selectedChat ?: return
        val fileId = message.fileId ?: return
        val visit = TimelineVisit.capture(_state.value) ?: return
        if (message.messageType != "VOICE" || message.conversationId != chat.id || message.recalledAt != null) return
        fun current(): Boolean {
            val state = _state.value
            return appInForeground && visit.current(state) && !state.voiceRecording && state.voiceDraft == null &&
                state.rtcCall == null && state.rtcPreflight == null && state.rtcMeeting == null &&
                state.messages.any { it.id == message.id && it.fileId == fileId && it.recalledAt == null }
        }
        voicePlayback.toggle(message.id, ::current, {
            voiceMedia.cleanupCache()
            val cacheKey = java.util.UUID.nameUUIDFromBytes(
                "${account.tenantId}:${account.userId}:${message.id}:$fileId".toByteArray()).toString()
            val cached = voiceMedia.cacheFile(cacheKey)
            if (cached.isFile && cached.length() in 1L..MAX_VOICE_BYTES) {
                val access = api.fileMetadata(fileId)
                if (access.id != fileId || "PREVIEW" !in access.permissions) {
                    cached.delete()
                    throw ApiException(403, null, "当前不可播放此录音")
                }
            } else {
                val temporary = voiceMedia.temporaryCacheFile(cacheKey)
                try {
                    temporary.outputStream().use { api.writeFileContent(fileId, "PREVIEW", it, MAX_VOICE_BYTES) }
                    currentCoroutineContext().ensureActive()
                    if (!current()) throw CancellationException()
                    if (cached.exists()) cached.delete()
                    require(temporary.renameTo(cached)) { "语音缓存写入失败" }
                } finally { temporary.delete() }
            }
            cached
        }, {
            if (!message.heardByMe) markVoiceHeard(chat.id, chat.group, message.id)
        }, { failure, cached ->
            cached?.delete()
            if (failure is ApiException && failure.status == 401) showFailure(failure)
            else updateError("无法播放此语音，请检查网络和访问权限")
        })
    }

    private fun <T> messageAction(
        key: ChatKey, messageId: String, operation: String, send: suspend () -> T,
        merge: MainUiState.(T) -> MainUiState,
    ) {
        val account = _state.value.session ?: return
        val visit = TimelineVisit.capture(_state.value) ?: return
        val action = Triple(key, messageId, operation)
        fun active() = visit.key == key && visit.current(_state.value) &&
            _state.value.messages.any { it.id == messageId && it.recalledAt == null }
        if (!active() || !messageActions.add(action)) return
        viewModelScope.launch {
            try {
                val result = send()
                if (!active()) return@launch
                _state.value = _state.value.merge(result)
                if (_state.value.messageDiscoveryOpen && operation == "favorite") refreshDiscovery()
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                if (active()) showFailure(failure)
            } finally {
                if (_state.value.session === account) messageActions.remove(action)
            }
        }
    }

    private fun markVoiceHeard(targetId: String, group: Boolean, messageId: String) {
        messageAction(ChatKey(targetId, group), messageId, "heard", { api.markVoiceHeard(targetId, group, messageId) }) {
            copy(messages = messages.map { if (it.id == messageId) it.copy(heardByMe = true) else it })
        }
    }

    fun toggleMessageFavorite(messageId: String) {
        val chat = _state.value.selectedChat ?: return
        val wasFavorite = messageId in _state.value.favoriteMessageIds
        messageAction(ChatKey(chat.id, chat.group), messageId, "favorite", {
            if (wasFavorite) api.unfavoriteMessage(chat.id, messageId, chat.group)
            else api.favoriteMessage(chat.id, messageId, chat.group)
        }) {
            val ids = if (wasFavorite) favoriteMessageIds - messageId else favoriteMessageIds + messageId
            copy(favoriteMessageIds = ids, error = null)
        }
    }

    internal val importantReceipts = ImportantReceipts(_state, api::messageConfirmation, revisions::version, ::showFailure)

    fun confirmImportantMessage(messageId: String) {
        if (!_state.value.needsConfirmation(messageId)) return
        val chat = _state.value.selectedChat ?: return
        messageAction(ChatKey(chat.id, chat.group), messageId, "confirm", {
            api.confirmImportant(chat.id, messageId, chat.group).also {
                check(it.matches(messageId) && it.confirmedByMe)
            }
        }) { confirmation ->
            copy(messageConfirmations = messageConfirmations + (messageId to confirmation), error = null)
        }
    }

    fun loadFile(fileId: String) {
        val account = _state.value.session ?: return
        if (fileId in _state.value.files || fileRequests[fileId]?.isActive == true) return
        fileRequests[fileId] = viewModelScope.launch {
            try {
                val metadata = filePermits.withPermit {
                    if (_state.value.session !== account) return@launch
                    api.fileMetadata(fileId)
                }
                if (_state.value.session === account && metadata.id == fileId) {
                    _state.value = _state.value.copy(files = _state.value.files + (fileId to metadata))
                }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                if (_state.value.session === account) showFailure(failure)
            } finally {
                if (_state.value.session === account) fileRequests.remove(fileId)
            }
        }
    }

    suspend fun writeFileContent(
        fileId: String,
        action: String,
        output: OutputStream,
        maximumBytes: Long,
    ): FileTransfer = api.writeFileContent(fileId, action, output, maximumBytes)

    internal suspend fun previewContent(file: SecureFile): ByteArray {
        val account = _state.value.session ?: error("登录不可用")
        check(file.canPreviewInternally() && file == _state.value.selectedLibraryFile)
        try {
            PreviewBuffer(file.sizeBytes).use { bytes ->
                val result = api.writeFileContent(file.id, "PREVIEW", bytes, file.sizeBytes)
                check(_state.value.session === account && file == _state.value.selectedLibraryFile)
                check(file.matchesPreview(result.mediaType, result.sizeBytes))
                return bytes.take()
            }
        } catch (e: ApiException) {
            if (e.status == 401 && _state.value.session === account) showFailure(e)
            throw e
        }
    }

    suspend fun writeExternalFileContent(fileId: String, output: OutputStream, maximumBytes: Long): FileTransfer =
        api.writeExternalFileContent(fileId, output, maximumBytes)

    suspend fun readImagePreview(fileId: String, maximumBytes: Long = 10_000_000L): Pair<ByteArray, String> {
        val output = java.io.ByteArrayOutputStream()
        val transfer = api.writeFileContent(fileId, "PREVIEW", output, maximumBytes)
        require(transfer.mediaType.startsWith("image/")) { "该文件不是可预览图片" }
        return output.toByteArray() to transfer.mediaType
    }

    fun loadNotifications() = inbox.refresh()
    fun openNotifications() = inbox.open()
    fun closeNotifications() = inbox.close()
    fun markAllNotificationsRead(revision: Long) = inbox.readAll(revision)
    fun openNotification(notification: AppNotification) = inbox.select(notification)

    fun requestNotificationCenter(target: String? = null) {
        pendingNotificationId = target
        openNotificationsWhenReady = true
        consumePendingNotificationCenter()
    }

    private fun consumePendingNotificationCenter() {
        if (openNotificationsWhenReady && _state.value.session != null) {
            openNotificationsWhenReady = false
            inbox.open(pendingNotificationId)
            pendingNotificationId = null
        }
    }

    private suspend fun routeNotification(current: AppNotification, active: () -> Boolean) {
        when (notificationDestination(current.resourceType)) {
            NotificationDestination.APPROVAL -> {
                closeNotifications()
                openApprovals()
                approvalOffice.select({
                    val detail = api.approvalInstance(current.resourceId)
                    check(detail.id == current.resourceId)
                    val tasks = section { api.approvalTasks() }.getOrNull().orEmpty()
                    detail to tasks.firstOrNull { candidate ->
                        candidate.instanceId == detail.id && candidate.status == "PENDING" &&
                            detail.tasks.any { it.id == candidate.id && it.status == "PENDING" }
                    }?.id
                }) { (detail, task) -> copy(selectedApproval = detail, selectedApprovalTaskId = task) }
            }
            NotificationDestination.GROUP -> {
                val groups = api.groups()
                if (!active()) return
                val group = groups.firstOrNull { it.id == current.resourceId }
                    ?: throw IllegalStateException("该群聊已不可访问")
                closeNotifications()
                _state.value = _state.value.copy(groups = groups)
                openGroup(group)
            }
            NotificationDestination.ANNOUNCEMENT -> {
                closeNotifications()
                openAnnouncements()
            }
            NotificationDestination.FILE -> {
                closeNotifications()
                openFileLibrary()
                openLibraryFile(current.resourceId)
            }
            NotificationDestination.MESSAGE -> {
                closeNotifications()
                val location = current.historyTarget(_state.value.groups)
                if (location != null) historyController.show(location)
                else {
                    discovery.open()
                    _state.value = _state.value.copy(notice = "没有可用的会话定位信息，请在已授权消息中查找")
                }
            }
            NotificationDestination.NONE -> {
                _state.value = _state.value.copy(notice = "通知已标记为已读", error = null)
            }
        }
    }

    fun openApprovals() {
        approvalOffice.leaveSelection()
        _state.value = _state.value.copy(approvalsOpen = true, selectedApproval = null, selectedApprovalTaskId = null)
        loadNotificationPreference()
        loadApprovals()
    }

    fun closeApprovals() {
        if (_state.value.selectedApproval != null) {
            approvalOffice.leaveSelection()
            _state.value = _state.value.copy(selectedApproval = null, selectedApprovalTaskId = null)
        } else {
            approvalOffice.close()
            _state.value = _state.value.copy(approvalsOpen = false, selectedApprovalDefinition = null,
                approvalDraftAttachments = emptyList())
        }
    }

    fun selectApprovalView(view: ApprovalView) {
        approvalOffice.leaveSelection()
        _state.value = _state.value.copy(approvalView = view, selectedApproval = null, selectedApprovalTaskId = null)
    }

    fun loadApprovals() = approvalOffice.refresh()

    fun loadWorkbench() {
        val account = _state.value.session ?: return
        if (workbenchJob?.isActive == true) return
        val approvalEpoch = approvalOffice.generation
        val attendanceEpoch = attendanceOffice.generation
        val acceptBulletin = announcementCenter.homeGuard()
        _state.value = _state.value.copy(workbenchLoading = true)
        workbenchJob = viewModelScope.launch {
            busy(true)
            try {
                coroutineScope {
                    val tasks = async { section { api.approvalTasks() } }
                    val mine = async { section { api.approvalInstances() } }
                    val definitions = async { section { api.approvalDefinitions() } }
                    val attendance = async { section { api.attendanceToday() } }
                    val files = async { section { api.fileLibrary() } }
                    val bulletin = async { announcements.load(_state.value.groups) }
                    val problems = mutableListOf<String>()
                    fun <T> Result<T>.valueFor(label: String): T? = onFailure { problems.add(label) }.getOrNull()
                    val pending = tasks.await().valueFor("审批待办")
                    val submitted = mine.await().valueFor("我的申请")
                    val forms = definitions.await().valueFor("审批模板")
                    val today = attendance.await().valueFor("考勤")
                    val library = files.await().valueFor("文件")
                    if (_state.value.session !== account) return@coroutineScope
                    val current = _state.value
                    val acceptApproval = !current.approvalsOpen && approvalEpoch == approvalOffice.generation
                    val acceptAttendance = !current.attendanceOpen && attendanceEpoch == attendanceOffice.generation
                    _state.value = current.copy(
                        approvalTasks = if (acceptApproval) pending.orEmpty() else current.approvalTasks,
                        approvalInstances = if (acceptApproval) submitted.orEmpty() else current.approvalInstances,
                        approvalDefinitions = if (acceptApproval && acceptAttendance)
                            forms.orEmpty().filter { it.status == "PUBLISHED" } else current.approvalDefinitions,
                        attendanceToday = if (acceptAttendance) today else current.attendanceToday,
                        fileLibrary = if (current.fileLibraryOpen) current.fileLibrary else library.orEmpty(), workbenchWarning = null)
                    val batch = bulletin.await()
                    if (_state.value.session !== account) return@coroutineScope
                    if (acceptBulletin()) {
                        if (batch.failed > 0) problems.add("${batch.failed} 个群的公告")
                        val currentGroups = _state.value.groups.map { it.id }.toSet()
                        _state.value = _state.value.copy(announcements = batch.items.filter { it.groupId in currentGroups })
                    }
                    _state.value = _state.value.copy(workbenchLoaded = true, workbenchWarning = if (problems.isEmpty()) null else
                        "${problems.joinToString("、")}暂时无法加载")
                }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                if (_state.value.session === account) {
                    _state.value = _state.value.copy(workbenchWarning = "工作台加载失败")
                    showFailure(failure)
                }
            } finally {
                if (_state.value.session === account) {
                    _state.value = _state.value.copy(workbenchLoading = false)
                    busy(false)
                }
            }
        }
    }

    fun openApproval(instanceId: String, taskId: String? = null) {
        approvalOffice.select({ api.approvalInstance(instanceId).also { check(it.id == instanceId) } }) { detail ->
            val actionable = taskId?.takeIf { id -> detail.tasks.any { it.id == id && it.status == "PENDING" } }
            copy(selectedApproval = detail, selectedApprovalTaskId = actionable, error = null)
        }
    }

    fun openAttendanceApproval(instanceId: String) {
        closeAttendance()
        openApprovals()
        openApproval(instanceId)
    }

    fun loadApprovalDefinition(definitionId: String) {
        approvalOffice.select({ api.approvalDefinition(definitionId).also { check(it.id == definitionId) } }) {
            copy(selectedApprovalDefinition = it, approvalDraftAttachments = emptyList(), error = null)
        }
    }

    fun closeApprovalDefinition() {
        approvalOffice.leaveSelection()
        _state.value = _state.value.copy(selectedApprovalDefinition = null, approvalDraftAttachments = emptyList())
    }

    fun uploadApprovalAttachment(account: Session, definition: ApprovalDefinition,
        name: String, mediaType: String, bytes: ByteArray) {
        if (!_state.value.acceptsApprovalDraft(account, definition)) return
        if (_state.value.approvalDraftAttachments.size >= 10) {
            updateError("审批附件不能超过 10 个")
            return
        }
        approvalOffice.submit("附件已安全上传", { api.uploadFile(name, mediaType, bytes) }, reload = false) { file ->
            if (selectedApprovalDefinition !== definition) this else copy(
                approvalDraftAttachments = (approvalDraftAttachments + file).distinctBy { it.id }.take(10))
        }
    }

    fun removeApprovalDraftAttachment(fileId: String) {
        _state.value = _state.value.copy(
            approvalDraftAttachments = _state.value.approvalDraftAttachments.filterNot { it.id == fileId },
            notice = "已从本次申请移除；安全文件库中的原文件仍保留",
        )
    }

    fun submitApproval(account: Session, definition: ApprovalDefinition, title: String, values: Map<String, String>,
        attachmentIds: List<String>) {
        if (!_state.value.acceptsApprovalDraft(account, definition)) return
        if (attachmentIds != _state.value.approvalDraftAttachments.map { it.id }) {
            return updateError("附件已变化，请重新确认")
        }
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
        val fileIds = _state.value.approvalDraftAttachments.map { it.id }
        val form = values.mapValues { it.value.trim() }
        approvalOffice.submit("申请已提交", { api.submitApproval(definition.id, cleanTitle, form, fileIds) }) { submitted ->
            copy(selectedApprovalDefinition = null, approvalDraftAttachments = emptyList(),
                selectedApproval = submitted, selectedApprovalTaskId = null)
        }
    }

    fun openApprovalAttachment(attachment: ApprovalAttachment) {
        if (_state.value.session == null) return
        val owner = _state.value.selectedApproval ?: return
        if (attachment !in owner.attachments) return
        fileLibraryController.attachment(SecureFile(
            attachment.fileId, attachment.displayName, attachment.mediaType, attachment.sizeBytes,
            attachment.previewSupported, attachment.permissions,
        ))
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
        val instance = _state.value.selectedApproval ?: return
        approvalOffice.submit(success, action) { updated ->
            if (selectedApproval?.id == instance.id && instance.id == updated.id) {
                copy(selectedApproval = updated, selectedApprovalTaskId = null)
            } else this
        }
    }

    fun openAttendance() {
        _state.value = _state.value.copy(attendanceOpen = true)
        loadAttendance()
    }

    fun closeAttendance() {
        attendanceOffice.close()
        _state.value = _state.value.copy(attendanceOpen = false)
    }

    fun loadAttendance() = attendanceOffice.refresh()

    fun changeAttendanceMonth(offset: Long) {
        val currentMonth = YearMonth.now()
        val selected = runCatching { YearMonth.parse(_state.value.attendanceMonth) }.getOrDefault(currentMonth)
        val target = selected.plusMonths(offset).coerceAtMost(currentMonth)
        if (target == selected) return
        _state.value = _state.value.copy(attendanceMonth = target.toString(), attendanceResults = emptyList(),
            attendanceSummary = null)
        attendanceOffice.refresh(periodOnly = true)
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
        val receipt = if (clockType == "IN") "上班打卡成功" else "下班打卡成功"
        attendanceOffice.submit(receipt, {
            api.clockAttendance(clockType, method, wifiIdentifier?.trim(), latitude, longitude,
                locationLabel?.trim(), note.trim(), privacyAcknowledged)
        }) { copy(attendanceToday = it) }
    }

    fun cancelApprovedLeave(leaveRequestId: String, reason: String) {
        val clean = reason.trim()
        if (clean.isEmpty()) {
            updateError("请填写销假原因")
            return
        }
        attendanceOffice.submit("销假成功，余额已由服务端恢复", { api.cancelApprovedLeave(leaveRequestId, clean) })
    }

    private fun mutateAttendance(success: String, action: suspend () -> Any) {
        attendanceOffice.submit(success, action)
    }

    fun openDevices() {
        _state.value = _state.value.copy(devicesOpen = true)
        loadDevices()
    }

    fun loadIdentity() {
        val account = _state.value.session ?: return
        val request = ++profileRequest
        val deviceEpoch = deviceRequest
        viewModelScope.launch {
            busy(true)
            try {
                val (identity, devices) = coroutineScope {
                    val identity = async { api.identity() }
                    val devices = async { section { api.devices() } }
                    identity.await() to devices.await()
                }
                if (_state.value.session !== account || request != profileRequest) return@launch
                val current = _state.value
                val acceptDevices = deviceEpoch == deviceRequest && !current.devicesOpen && !current.deviceWriting
                _state.value = current.copy(identity = identity,
                    devices = if (acceptDevices) devices.getOrNull().orEmpty() else current.devices,
                    deviceError = if (!acceptDevices) current.deviceError else if (devices.isFailure) "设备摘要暂不可用" else null)
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                if (_state.value.session === account && request == profileRequest) showFailure(failure)
            } finally {
                if (_state.value.session === account) busy(false)
            }
        }
    }

    fun closeDevices() {
        deviceRequest++
        _state.value = _state.value.copy(devicesOpen = false, deviceLoading = false, deviceReceipt = null)
    }

    fun loadDevices() {
        val account = _state.value.session ?: return
        if (!_state.value.devicesOpen || _state.value.deviceWriting) return
        val request = ++deviceRequest
        fun active() = request == deviceRequest && _state.value.session === account && _state.value.devicesOpen
        _state.value = _state.value.copy(deviceLoading = true, deviceError = null)
        viewModelScope.launch {
            try {
                val devices = api.devices()
                if (active()) _state.value = _state.value.copy(devices = devices)
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                if (!active()) return@launch
                if (failure is ApiException && failure.status == 401) return@launch showFailure(failure)
                val message = if (failure is ApiException && failure.status == 403) "当前账号无权查看设备"
                    else "设备列表暂不可用，请刷新重试"
                _state.value = _state.value.copy(devices = emptyList(), deviceError = message)
            } finally {
                if (active()) _state.value = _state.value.copy(deviceLoading = false)
            }
        }
    }

    fun remoteLogoutDevice(deviceId: String) {
        mutateDevice(deviceId, "REMOTE_LOGOUT", "已远程退出该设备") { api.remoteLogoutDevice(deviceId) }
    }

    fun changeDeviceStatus(deviceId: String, disabled: Boolean) {
        mutateDevice(deviceId, if (disabled) "DISABLE" else "RESTORE", if (disabled) "设备已禁用" else "设备已恢复") {
            api.changeDeviceStatus(deviceId, disabled)
        }
    }

    private fun mutateDevice(deviceId: String, operation: String, success: String, action: suspend () -> Unit) {
        val current = _state.value
        val account = current.session ?: return
        if (!current.devicesOpen || current.deviceWriting || current.deviceLoading || current.deviceError != null) return
        if (current.devices.singleOrNull { it.id == deviceId }?.canPerform(operation) != true) return
        val request = ++deviceRequest
        _state.value = current.copy(deviceWriting = true, deviceReceipt = null)
        viewModelScope.launch {
            try {
                action()
                if (_state.value.session === account && request == deviceRequest) {
                    _state.value = _state.value.copy(notice = success, deviceReceipt = success)
                }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                if (_state.value.session !== account) return@launch
                if (failure is ApiException && failure.status == 401) return@launch showFailure(failure)
                if (request == deviceRequest) {
                    _state.value = _state.value.copy(deviceReceipt = if (failure is java.io.IOException)
                        "未收到操作回执，请核对设备状态后再操作" else "设备操作未完成，请核对权限和设备状态")
                }
            } finally {
                if (_state.value.session === account) {
                    _state.value = _state.value.copy(deviceWriting = false, devices = emptyList())
                    if (_state.value.devicesOpen) loadDevices() else loadIdentity()
                }
            }
        }
    }

    fun openFileLibrary() {
        fileLibraryController.enter()
        loadNotificationPreference()
    }

    internal val documentCenter = com.haochat.mobile.document.DocumentCenterController(
        api, viewModelScope, _state, ::showFailure, { editorController.open(it) },
        { id -> openFileLibrary(); openLibraryFile(id) }, { editorController.close() },
    )

    internal val editorController: com.haochat.mobile.document.DocumentEditorController =
        com.haochat.mobile.document.DocumentEditorController(api, viewModelScope, _state, workspace::forDocument, ::showFailure,
            documentCenter::reload)

    fun openDocumentCenter() = documentCenter.enter()

    fun openDocumentCenterFromFile() {
        if (fileLibraryController.leaveForDocumentCenter()) documentCenter.enter()
    }

    fun closeDocumentCenter() {
        if (_state.value.documentEditor?.savingVersion == true) return
        editorController.close()
        if (_state.value.documentEditor != null) {
            _state.value = _state.value.copy(documentEditor = null, documentVersions = emptyList(), documentError = null)
            documentCenter.reload()
        } else documentCenter.exit()
    }

    internal val fileLibraryController = com.haochat.mobile.files.FileLibraryController(
        api, viewModelScope, _state, ::showFailure, ::loadHome,
    )

    fun closeFileLibrary() = fileLibraryController.back()
    fun loadFileLibrary() = fileLibraryController.refresh()
    fun searchFileLibrary(query: String) = fileLibraryController.query(query)
    fun openLibraryFile(fileId: String) = fileLibraryController.open(fileId)
    fun selectFileLibraryStatus(status: String) = fileLibraryController.status(status)

    fun selectFileLibraryLocation(location: String) {
        if (location !in setOf("ALL", "PERSONAL", "TEAM", "CHAT") || _state.value.fileWorkspace.writing) return
        _state.value = _state.value.copy(fileLibraryLocation = location)
    }

    fun uploadLibraryFile(name: String, mediaType: String, bytes: ByteArray) = fileLibraryController.upload(name, mediaType, bytes)
    fun renameLibraryFile(fileId: String, displayName: String) = fileLibraryController.rename(fileId, displayName)
    fun moveLibraryFile(fileId: String, locationCode: String) = fileLibraryController.move(fileId, locationCode)
    fun copyLibraryFile(fileId: String, displayName: String, locationCode: String) = fileLibraryController.copy(fileId, displayName, locationCode)
    fun deleteLibraryFile(fileId: String) = fileLibraryController.delete(fileId)
    fun restoreLibraryFile(fileId: String) = fileLibraryController.restore(fileId)
    fun uploadLibraryFileVersion(fileId: String, name: String, mediaType: String, bytes: ByteArray) =
        fileLibraryController.uploadVersion(fileId, name, mediaType, bytes)
    fun restoreLibraryFileVersion(fileId: String, versionNo: Int) = fileLibraryController.restoreVersion(fileId, versionNo)

    fun openAnnouncements() = announcementCenter.open()
    fun closeAnnouncements() = announcementCenter.close()
    fun loadAnnouncements() = announcementCenter.refresh()
    fun confirmAnnouncement(announcement: GroupAnnouncement) = announcementCenter.confirm(announcement)

    internal fun openWorkbenchTask(task: ApprovalTask) {
        if (task.status != "PENDING" || task !in _state.value.approvalTasks) return
        selectApprovalView(ApprovalView.TASKS)
        openApprovals()
        openApproval(task.instanceId, task.id)
    }

    internal val discoveryNavigation = com.haochat.mobile.messaging.DiscoveryNavigation(
        _state, { api.directory(it) }, api::groups,
        { query, visible, member ->
            discovery.close()
            if (_state.value.selectedChat != null) closeConversation()
            selectSection(HomeSection.DIRECTORY)
            directoryController.fromSearch(query, visible, member)
        },
        { group -> discovery.close(); openGroup(group) },
        { file -> discovery.close(); openFileLibrary(); openLibraryFile(file) },
        ::showFailure,
    )

    fun openMessageDiscovery() = discovery.open()

    fun openCurrentChatMessageDiscovery() {
        _state.value.selectedChat?.let(discovery::open)
    }

    fun clearMessageDiscoveryScope() = discovery.clearScope()
    fun closeMessageDiscovery() = discovery.close()
    fun selectMessageDiscoveryView(view: MessageDiscoveryView) = discovery.select(view)
    fun searchMessages(query: String) = discovery.search(query)
    fun refreshDiscovery() = discovery.refresh()

    fun openDiscoveredMessage(item: MessageDiscoveryItem) {
        val screen = _state.value
        val items = if (screen.messageDiscoveryView == MessageDiscoveryView.FAVORITES) screen.favoriteMessages
            else screen.messageSearchResults
        if (!screen.messageDiscoveryOpen || screen.messageDiscoverySearching || item !in items) return
        when (val target = resolveDiscoveryTarget(item, _state.value.conversations, _state.value.groups)) {
            is DiscoveryTarget.Direct -> historyController.show(MessageHistory(item.conversationId, false,
                item.messageId, target.conversation.title))
            is DiscoveryTarget.Group -> historyController.show(MessageHistory(item.conversationId, true,
                item.messageId, target.group.title))
            null -> updateError("原会话当前不可见，无法安全打开；请刷新会话列表后重试")
        }
    }

    fun locateReply(messageId: String) {
        val chat = _state.value.selectedChat ?: return
        if (_state.value.messages.none { it.replyToMessageId == messageId }) return
        historyController.show(MessageHistory(chat.id, chat.group, messageId, chat.title))
    }

    fun historyToLatest() {
        val current = _state.value
        val window = current.history ?: return
        if (current.voiceRecording || current.voiceSending || current.voiceDraft != null ||
            current.messageSending || current.mediaSending) {
            updateError("请先返回并完成发送或处理语音草稿")
            return
        }
        val available = if (window.group) current.groups.any { it.id == window.chatId }
            else current.conversations.any { it.id == window.chatId }
        if (!available) {
            updateError("此会话已不可用，请刷新列表")
            return
        }
        historyController.close()
        closeMessageDiscovery()
        if (window.group) _state.value.groups.find { it.id == window.chatId }?.let { openGroup(it); return }
        else _state.value.conversations.find { it.id == window.chatId }?.let { openConversation(it); return }
        updateError("此会话已不可用，请刷新列表")
    }

    fun dismissError() { _state.value = _state.value.copy(error = null) }
    fun dismissNotice() { _state.value = _state.value.copy(notice = null) }
    fun showError(message: String) { updateError(message) }
    fun clearFeedback() { _state.value = _state.value.copy(error = null, notice = null) }

    fun onAppForeground() {
        val wasForeground = appInForeground
        appInForeground = true
        if (!wasForeground && _state.value.session != null) loadHome()
    }

    fun onAppBackground() {
        appInForeground = false
        realtime.stop()
        if (_state.value.voiceRecording) cancelVoiceRecording()
        stopVoicePlayback()
    }

    fun logout() {
        val account = _state.value.session
        stopSessionWork()
        editorController.close()
        viewModelScope.launch {
            realtime.stop()
            voiceMedia.release()
            api.logout()
            if (_state.value.session !== account) return@launch
            runCatching { workspace.erase() }
            NotificationSyncWorker.cancel(getApplication())
            messageEngines.clear()
            messageSyncLocks.clear()
            directoryController.reset()
            documentCenter.reset()
            busyCounter.clear()
            _state.value = MainUiState(restoringSession = false)
        }
    }

    private suspend fun handleRealtime(event: RealtimeEvent) {
        // A callback may already be queued when onStop closes the socket.
        if (!appInForeground) return
        if (event.type == "connection.recovered") {
            _state.value = _state.value.copy(notifications = _state.value.notifications.invalidateMentions(null, true))
            loadNotifications()
            discovery.refresh()
            _state.value.history?.let(historyController::show)
            _state.value.selectedChat?.let { syncChat(it.id, it.group, reload = true) }
            if (homeJob?.isActive != true) loadHome()
            return
        }
        val key = event.messageKey()
        if (key != null) {
            val revised = event.type.endsWith(".recalled") || event.type.endsWith(".updated")
            if (revised) invalidateTimeline(key, event.sequence)
            val history = _state.value.history
            if (history != null && history.chatId == key.id && history.group == key.group) {
                if (event.type.endsWith(".created")) {
                    _state.value = _state.value.copy(history = history.copy(hasNewMessages = true))
                } else historyController.show(history)
            }
            if (key.matches(_state.value)) syncChat(key.id, key.group, event)
            else loadHome()
            return
        }
        when {
            event.type.startsWith("rtc.call.") && event.callId != null -> refreshRtcCall(event.callId)
            event.type == "notification.created" -> loadNotifications()
            event.type == "group.membership.changed" -> {
                _state.value = _state.value.copy(notifications = _state.value.notifications.invalidateMentions(event.targetId, true))
                _state.value.history?.takeIf { it.group && (event.targetId == null || it.chatId == event.targetId) }
                    ?.let(historyController::show)
                loadNotifications()
                discovery.refresh(debounce = true)
                loadHome()
            }
            event.type.startsWith("message.") || event.type.startsWith("group.") -> loadHome()
        }
    }

    private fun invalidateTimeline(key: ChatKey, sequence: Long?) {
        val account = _state.value.session ?: return
        if (key.group) {
            inbox.invalidate()
            _state.value = _state.value.copy(notifications = _state.value.notifications.invalidateMentions(key.id, false))
            if (_state.value.notificationsOpen) loadNotifications()
        }
        revisions.invalidate(key, sequence)
        if (sequence == null) messageEngines.remove(key) else messageEngines[key]?.remove(sequence)
        val current = _state.value
        if (key.matches(current)) {
            val affected = current.messages.filter { sequence == null || it.sequence == sequence }
            val hidden = affected.mapTo(mutableSetOf()) { it.id }
            if (current.voicePlayingMessageId in hidden || current.voiceLoadingMessageId in hidden) stopVoicePlayback()
            _state.value = _state.value.copy(
                messages = current.messages.filterNot { it.id in hidden },
                replyingToMessageId = current.replyingToMessageId?.takeUnless { it in hidden },
                messageConfirmations = current.messageConfirmations - hidden,
            )
        }
        discovery.refresh(debounce = true)
        val local = workspace.bind(account)
        viewModelScope.launch {
            messageSyncLocks.getOrPut(key) { Mutex() }.withLock {
                if (_state.value.session === account) runCatching { local.write(key.slot, null) }
            }
        }
    }

    private fun stopSessionWork() {
        callHistory.close()
        meetings.close()
        notificationSettings.reset()
        preferences.reset()
        directoryController.reset()
        viewportReceipts.clear()
        resetGroupWorkspaces()
        fileLibraryController.reset()
        approvalOffice.close()
        attendanceOffice.close()
        stopVoicePlayback()
        if (_state.value.voiceRecording) cancelVoiceRecording()
        if (_state.value.voiceDraft != null) discardVoiceDraft()
        revisions.clear()
        messageActions.clear()
        fileRequests.values.toList().forEach(Job::cancel)
        fileRequests.clear()
        discovery.close()
        historyController.close()
        adminRequest++
        homeJob?.cancel()
        workbenchJob?.cancel()
        announcementCenter.reset()
        refreshAgain = false
        pendingNotificationId = null
        openNotificationsWhenReady = false
        inbox.reset()
        rtcOperations.invalidate()
        rtcMediaEngine.stop("SESSION_ENDED")
    }

    private suspend fun refreshRtcCall(callId: String) {
        val account = _state.value.session ?: return
        runCatching { api.rtcCall(callId) }.onSuccess { call ->
            if (_state.value.session !== account || call.id != callId) return@onSuccess
            val sessionUserId = account.userId
            if (sessionUserId != call.initiatorUserId && sessionUserId != call.calleeUserId) return@onSuccess
            val previous = _state.value.rtcCall
            if (previous != null && previous.call.id != callId && previous.phase !in setOf(RtcCallPhase.ERROR, RtcCallPhase.ENDED)) return@onSuccess
            val current = previous?.takeIf { it.call.id == callId }
            if (current != null && (current.call.version > call.version || current.phase == RtcCallPhase.ENDED)) return@onSuccess
            val phase = when (call.state) {
                "INVITING" -> if (call.calleeUserId == sessionUserId) RtcCallPhase.INCOMING else RtcCallPhase.OUTGOING
                "RINGING" -> if (call.calleeUserId == sessionUserId) RtcCallPhase.INCOMING else RtcCallPhase.RINGING
                "CONNECTING" -> RtcCallPhase.CONNECTING
                "CONNECTED" -> if (rtcMediaEngine.availability().available && rtcMediaEngine.connected(call.id))
                    RtcCallPhase.CONNECTED else RtcCallPhase.ERROR
                "RECONNECTING" -> RtcCallPhase.RECONNECTING
                "REJECTED", "CANCELLED", "BUSY", "TIMED_OUT", "ENDED", "FAILED" -> RtcCallPhase.ENDED
                else -> RtcCallPhase.ERROR
            }
            val peerName = current?.peerName ?: _state.value.conversations.find { it.id == call.conversationId }?.title ?: "企业成员"
            if (phase == RtcCallPhase.INCOMING && !appInForeground) {
                RtcIncomingCallNotification.show(getApplication(), call.id)
            } else if (phase in setOf(RtcCallPhase.ENDED, RtcCallPhase.ERROR)) {
                rtcOperations.invalidate()
                rtcMediaEngine.stop("CALL_TERMINAL")
                RtcIncomingCallNotification.cancel(getApplication(), call.id)
            }
            val diagnostic = when {
                call.state == "CONNECTED" && phase == RtcCallPhase.ERROR ->
                    "媒体连接未建立，通话不可用"
                call.endReason != null -> rtcEndReasonMessage(call.endReason)
                else -> null
            }
            _state.value = _state.value.copy(rtcCall = RtcCallUiState(call, phase, peerName,
                muted = current?.muted ?: false, speaker = current?.speaker ?: false,
                bluetooth = current?.bluetooth ?: false, cameraEnabled = current?.cameraEnabled ?: false,
                audioRoute = current?.audioRoute ?: RtcAudioRoute.EARPIECE,
                frontCamera = current?.frontCamera ?: true, degradationMessage = current?.degradationMessage,
                quality = current?.quality ?: RtcQualityLevel.UNKNOWN,
                message = diagnostic))
        }
    }

    internal suspend fun acknowledgeVisible(target: ViewportRead, visible: () -> Boolean): Boolean {
        fun active() = appInForeground && visible() && target.current(_state.value) &&
            messageEngines[target.chat]?.state?.cursor == target.sequence
        return try {
            viewportReceipts.send(target, ::active) { key, sequence ->
                if (key.group) api.markGroupRead(key.id, sequence) else api.markRead(key.id, sequence)
            }
        } catch (failure: Exception) {
            if (failure is CancellationException) throw failure
            if (!target.current(_state.value)) return false
            if (failure is ApiException) when (failure.status) {
                401 -> showFailure(failure)
                403, 404 -> {
                    invalidateTimeline(target.chat, null)
                    updateError("会话已不可访问，请返回会话列表核对")
                }
            }
            false
        }
    }

    fun loadEarlierMessages() {
        val state = _state.value
        val visit = TimelineVisit.capture(state) ?: return
        val chat = state.selectedChat ?: return
        if (state.historyBefore <= 0 || state.historyLoading || state.offlineMessages || state.catchUpRunning) return
        val key = visit.key
        _state.value = state.copy(historyLoading = true)
        fun active() = visit.current(_state.value)
        viewModelScope.launch {
            try {
                messageSyncLocks.getOrPut(key) { Mutex() }.withLock {
                    if (!active()) return@withLock
                    val before = _state.value.historyBefore
                    val revision = revisions.version(key)
                    val after = (before - 100).coerceAtLeast(0)
                    val page = if (chat.group) api.groupMessages(chat.id, after) else api.messages(chat.id, after)
                    if (!active() || revisions.version(key) != revision) return@withLock
                    mergeMessages(chat.id, chat.group, page.filter { it.sequence in (after + 1)..before })
                    _state.value = _state.value.copy(historyBefore = after)
                }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                if (active()) showFailure(failure)
            } finally { if (active()) _state.value = _state.value.copy(historyLoading = false) }
        }
    }

    fun continueMessageSync() {
        val visit = TimelineVisit.recovery(_state.value) ?: return
        _state.value = _state.value.copy(catchUpRunning = true)
        viewModelScope.launch {
            try {
                if (visit.current(_state.value)) syncChat(visit.key.id, visit.key.group)
            } finally {
                if (visit.current(_state.value)) _state.value = _state.value.copy(catchUpRunning = false)
            }
        }
    }

    private suspend fun syncChat(id: String, group: Boolean, event: RealtimeEvent? = null, reload: Boolean = false) {
        val account = _state.value.session ?: return
        val local = workspace.bind(account)
        val key = ChatKey(id, group)
        val visit = TimelineVisit.capture(_state.value)?.takeIf { it.key == key } ?: return
        messageSyncLocks.getOrPut(key) { Mutex() }.withLock {
            if (!visit.current(_state.value)) return
            val revision = revisions.version(key)
            fun active() = visit.current(_state.value) && revisions.version(key) == revision
            try {
                val revised = event?.type?.let { it.endsWith(".updated") || it.endsWith(".recalled") } == true
                if (event == null) {
                    val pending = runCatching { local.read("out:${key.slot}")?.let(PendingText::decode) }.getOrNull()
                    if (!active()) return
                    if (pending != null && !_state.value.messageSending) {
                        _state.value = _state.value.copy(pendingTexts = _state.value.pendingTexts + (key.slot to pending))
                    }
                }
                if (!active()) return
                val existing = messageEngines[key]
                val summary = if (group) _state.value.groups.find { it.id == id }?.let { it.lastSequence to it.unreadCount }
                    else _state.value.conversations.find { it.id == id }?.let { it.lastSequence to it.unreadCount }
                val start = summary?.let { historyStart(it.first, it.second, focused = false) } ?: 0L
                val changes = revisions.pending(key)
                val reset = reload || existing == null || (revised && event?.sequence == null) || revisions.needsFullSync(key)
                val engine = if (reset) CursorSyncEngine<ChatMessage>(SyncState(cursor = start))
                    else CursorSyncEngine(requireNotNull(existing).state)
                if (!reset) for (sequence in changes) {
                    val after = sequence - 1
                    val page = if (group) api.groupMessages(id, after, 1) else api.messages(id, after, 1)
                    if (!active()) return
                    val replacement = page.filter { it.sequence == sequence && it.conversationId == id }
                    if (replacement.isEmpty()) engine.remove(sequence)
                    else engine.deliver(replacement.map { SequencedItem(it.sequence, it.redactedIfRecalled()) })
                }
                val result = engine.compensate { cursor, limit ->
                    if (!active()) throw CancellationException()
                    val incoming = if (group) api.groupMessages(id, cursor, limit) else api.messages(id, cursor, limit)
                    check(incoming.all { it.conversationId == id && it.sequence > cursor })
                    incoming.map { SequencedItem(it.sequence, it.redactedIfRecalled()) }
                }
                if (!active()) return
                val receipts = messageEngines[key]?.state?.items.orEmpty().filter {
                    it.sequence > engine.state.cursor && it.sequence !in changes && !reset
                }
                engine.deliver(receipts)
                messageEngines[key] = engine
                _state.value = _state.value.copy(offlineMessages = false, catchUpPending = !result.caughtUp,
                    historyBefore = if (reset) start else _state.value.historyBefore)
                publishMessages(key, engine)
                runCatching { local.write(key.slot, cachedMessages(engine.state.items.map { it.value }), 900) }
                    .onSuccess { if (active()) revisions.snapshotSaved(key, revision) }
                if (!active()) return
                importantReceipts.missing(ChatKey(id, group), _state.value.messages)
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                if (!active()) return
                if (failure is ApiException && failure.status in setOf(403, 404)) {
                    revisions.invalidate(key)
                    if (_state.value.session !== account) return
                    messageEngines.remove(key)
                    if (visit.current(_state.value)) _state.value = _state.value.copy(
                        messages = emptyList(), historyBefore = 0, syncedSequence = 0,
                        catchUpPending = false, offlineMessages = false,
                    )
                    runCatching { local.write(key.slot, null) }
                }
                if (failure is java.io.IOException) {
                    val cached = if (revisions.mayRestore(key, revision)) runCatching {
                        local.read(key.slot)?.let(api::decodeMessages)?.filter { it.conversationId == id }
                    }.getOrNull() else null
                    if (active()) {
                        _state.value = _state.value.copy(offlineMessages = true,
                            messages = _state.value.messages.ifEmpty { cached.orEmpty() })
                    }
                }
                if (visit.current(_state.value)) showFailure(failure)
            }
        }
    }

    private fun mergeMessages(id: String, group: Boolean, messages: List<ChatMessage>) {
        val key = ChatKey(id, group)
        val engine = messageEngines.getOrPut(key) { CursorSyncEngine() }
        engine.deliver(messages.filter { it.conversationId == id }.map { SequencedItem(it.sequence, it.redactedIfRecalled()) })
        publishMessages(key, engine)
    }

    private fun publishMessages(key: ChatKey, engine: CursorSyncEngine<ChatMessage>) {
        val selected = _state.value.selectedChat
        if (selected?.id == key.id && selected.group == key.group) {
            _state.value = _state.value.copy(messages = engine.state.items.map { it.value },
                syncedSequence = engine.state.cursor)
        }
    }

    private fun busy(value: Boolean) {
        val loading = if (value) busyCounter.begin() else busyCounter.end()
        _state.value = _state.value.copy(loading = loading)
    }
    private fun updateError(message: String) { _state.value = _state.value.copy(error = message) }
    private fun showFailure(failure: Throwable) {
        if (failure is CancellationException) return
        if (failure is ApiException && SessionLifecyclePolicy.shouldReturnToLogin(
                failure.status,
                refreshSucceeded = false,
            )
        ) {
            realtime.stop()
            stopSessionWork()
            sessions.clear()
            editorController.close()
            documentCenter.reset()
            viewModelScope.launch { runCatching { workspace.erase() } }
            NotificationSyncWorker.cancel(getApplication())
            messageEngines.clear()
            messageSyncLocks.clear()
            directoryController.reset()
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

    override fun onCleared() {
        api.cancelAuthentication()
        stopSessionWork()
        realtime.stop()
        voiceRecordingTicker?.cancel()
        voiceMedia.release()
        super.onCleared()
    }
}

private fun VoiceRecordingResult.toDraft(): VoiceDraft = VoiceDraft(
    filePath = file.absolutePath,
    durationSeconds = durationSeconds,
)

internal fun notificationDestination(resourceType: String): NotificationDestination = when (resourceType) {
    "APPROVAL" -> NotificationDestination.APPROVAL
    "GROUP" -> NotificationDestination.GROUP
    "ANNOUNCEMENT" -> NotificationDestination.ANNOUNCEMENT
    "FILE" -> NotificationDestination.FILE
    "MESSAGE" -> NotificationDestination.MESSAGE
    else -> NotificationDestination.NONE
}

internal fun MainUiState.adminWindow(): Pair<Int, Boolean> = when (adminDomain) {
    AdminWorkspaceDomain.PLATFORM -> mobilePlatformSummary?.let { it.page to it.hasNext }
    AdminWorkspaceDomain.OPERATIONS, AdminWorkspaceDomain.SECURITY -> mobileOperationsSummary?.let { it.page to it.hasNext }
    else -> null
} ?: (0 to false)

internal fun adminDomainVisible(access: AdminAccess?, domain: AdminWorkspaceDomain): Boolean = when (domain) {
    AdminWorkspaceDomain.ENTERPRISE -> access?.enterpriseAdmin == true
    AdminWorkspaceDomain.PLATFORM -> access?.platformOperator == true && access.trustedDevice
    AdminWorkspaceDomain.OPERATIONS -> access?.operations == true && access.trustedDevice
    AdminWorkspaceDomain.SECURITY -> access?.securityAuditor == true && access.trustedDevice
}

internal fun lifecycleConfirmation(action: String): String? = when (action.uppercase()) {
    "FREEZE" -> "FREEZE_ACCOUNT"
    "DEACTIVATE" -> "DEACTIVATE_ACCOUNT"
    "RESTORE" -> "RESTORE_ACCOUNT"
    "TERMINATE" -> "TERMINATE_ACCOUNT"
    else -> null
}

internal fun rtcEndReasonMessage(reason: String?): String? = when (reason?.uppercase()) {
    null -> null
    "USER_REJECTED", "REJECTED" -> "对方已拒绝通话"
    "USER_HANGUP", "REMOTE_HANGUP" -> "通话已结束"
    "BUSY", "CALL_BUSY" -> "对方正在通话中"
    "TIMED_OUT", "NO_ANSWER" -> "对方未接听"
    "MEDIA_UNAVAILABLE", "RTC_MEDIA_ENGINE_UNAVAILABLE" -> "媒体服务未配置，通话没有建立"
    "NETWORK_LOST" -> "网络中断，通话已安全结束"
    else -> "通话已结束（$reason）"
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
