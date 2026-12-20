package com.haochat.mobile.model

data class Session(
    val tenantId: String,
    val userId: String,
    val displayName: String,
    val role: String,
    val accessToken: String,
    val refreshToken: String,
    val accessExpiresAt: String,
    val refreshExpiresAt: String,
)

data class AccountIdentity(
    val id: String,
    val tenantId: String,
    val username: String,
    val displayName: String,
    val status: String,
    val role: String,
    val tenantCode: String,
    val tenantName: String,
    val deviceName: String?,
    val devicePlatform: String?,
)

data class DeviceChallenge(
    val id: String,
    val channelHint: String?,
    val delivered: Boolean,
    val reviewCode: String? = null,
)

data class LoginPolicy(
    val tenantCode: String,
    val tenantName: String,
    val passwordEnabled: Boolean,
    val emailCodeEnabled: Boolean,
    val phoneCodeEnabled: Boolean,
    val invitationRegistrationEnabled: Boolean,
    val openRegistrationEnabled: Boolean,
)

data class VerificationLoginChallenge(
    val id: String,
    val channel: String,
    val channelHint: String?,
    val delivered: Boolean,
    val reviewCode: String? = null,
)

data class InvitationPreview(
    val invitationId: String,
    val tenantCode: String,
    val tenantName: String,
    val username: String?,
    val displayName: String?,
    val email: String?,
    val phone: String?,
    val remainingUses: Int,
    val expiresAt: String,
)

data class Conversation(
    val id: String,
    val peerUserId: String,
    val title: String,
    val lastSequence: Long,
    val unreadCount: Long,
    val latestContent: String?,
    val latestCreatedAt: String?,
    val pinned: Boolean,
    val muted: Boolean,
    val draft: String,
    val peerMemberType: String = "INTERNAL",
    val peerExternalOrganization: String? = null,
    val peerBlocked: Boolean = false,
)

data class RtcCall(
    val id: String,
    val conversationId: String,
    val initiatorUserId: String,
    val calleeUserId: String,
    val state: String,
    val endReason: String?,
    val version: Long,
    val sequence: Long,
    val expiresAt: String,
    val mediaKind: String = "AUDIO",
)

data class RtcCallHistory(
    val id: String,
    val conversationId: String,
    val initiatorUserId: String,
    val calleeUserId: String,
    val state: String,
    val endReason: String?,
    val createdAt: String,
    val connectedAt: String?,
    val endedAt: String?,
)

// Intentionally not data classes. Generated toString would expose temporary media credentials.
class RtcIceServer(
    val urls: List<String>,
    val username: String?,
    val credential: String?,
    val expiresAt: java.time.Instant,
)

class RtcMediaSession(
    val callId: String,
    val participantUserId: String,
    val kind: String,
    val adapterName: String,
    val connectionReference: String,
    val iceServers: List<RtcIceServer>,
    val expiresAt: java.time.Instant,
)

data class RtcMeetingParticipant(
    val userId: String, val displayName: String, val role: String, val status: String,
    val activeDeviceId: String?, val microphoneMuted: Boolean, val speakingAllowed: Boolean,
    val cameraEnabled: Boolean, val screenSharing: Boolean,
)

data class RtcMeeting(
    val id: String, val groupId: String, val title: String, val state: String, val locked: Boolean,
    val version: Long, val sequence: Long, val recordingState: String,
    val participants: List<RtcMeetingParticipant>,
)

data class DocumentSummary(
    val id: String, val displayName: String, val kind: String, val status: String,
    val currentVersion: Int, val sensitivity: String, val spaceType: String,
    val spaceId: String?, val folderId: String?, val favorite: Boolean, val permissions: Set<String>,
)

data class DocumentFolder(
    val id: String, val parentId: String?, val spaceType: String, val spaceId: String?,
    val name: String, val status: String,
)

data class DocumentTemplate(
    val id: String, val name: String, val kind: String, val content: Map<String, Any?>,
    val active: Boolean,
)

data class DocumentContent(
    val fileId: String, val version: Int, val kind: String, val content: Map<String, Any?>,
    val etag: String, val savedAt: String,
)

data class DocumentVersion(
    val versionNo: Int, val baseVersion: Int, val saveSource: String, val sizeBytes: Long,
    val createdAt: String,
)

data class GroupConversation(
    val id: String,
    val title: String,
    val role: String,
    val memberCount: Int,
    val lastSequence: Long,
    val unreadCount: Long,
    val latestContent: String?,
    val latestCreatedAt: String?,
    val pinned: Boolean,
    val muted: Boolean,
    val draft: String,
    val description: String = "",
    val muteAll: Boolean = false,
    val memberListVisibility: String = "ALL_MEMBERS",
    val groupType: String = "STANDARD",
    val templateKey: String? = null,
)

data class GroupTemplate(
    val templateKey: String,
    val name: String,
    val groupType: String,
    val description: String,
    val muteAll: Boolean,
    val memberListVisibility: String,
)

data class GroupMember(
    val userId: String,
    val username: String,
    val displayName: String,
    val role: String,
    val mutedUntil: String? = null,
)

data class GroupPollOption(
    val id: String,
    val label: String,
    val sortOrder: Int,
    val voteCount: Int?,
    val selectedByMe: Boolean,
)

data class GroupPoll(
    val id: String,
    val groupId: String,
    val createdBy: String,
    val createdByDisplayName: String,
    val title: String,
    val description: String,
    val pollType: String,
    val maxChoices: Int,
    val anonymous: Boolean,
    val status: String,
    val closesAt: String,
    val closedAt: String?,
    val participantCount: Int,
    val canManage: Boolean,
    val options: List<GroupPollOption>,
    val resultVisibility: String = "ALWAYS",
    val resultsVisible: Boolean = true,
)

data class GroupCheckInRecord(
    val userId: String,
    val displayName: String,
    val method: String,
    val signedAt: String,
    val distanceMeters: Double?,
)

data class GroupCheckInMakeupRequest(
    val id: String,
    val requesterUserId: String,
    val requesterDisplayName: String,
    val reason: String,
    val status: String,
    val decisionNote: String?,
    val createdAt: String,
    val decidedAt: String?,
)

data class GroupCheckIn(
    val id: String,
    val groupId: String,
    val createdBy: String,
    val createdByDisplayName: String,
    val title: String,
    val purposeNotice: String,
    val latitude: Double?,
    val longitude: Double?,
    val radiusMeters: Int,
    val status: String,
    val startsAt: String,
    val endsAt: String,
    val closedAt: String?,
    val signedCount: Int,
    val memberCount: Int,
    val signedByMe: Boolean,
    val myMethod: String?,
    val mySignedAt: String?,
    val myMakeupStatus: String?,
    val canManage: Boolean,
    val records: List<GroupCheckInRecord>,
    val makeupRequests: List<GroupCheckInMakeupRequest>,
)

data class CollectionFieldDefinition(
    val fieldKey: String,
    val label: String,
    val fieldType: String,
    val required: Boolean,
)

data class CollectionField(
    val id: String,
    val fieldKey: String,
    val label: String,
    val fieldType: String,
    val required: Boolean,
    val sortOrder: Int,
)

data class CollectionSubmission(
    val id: String,
    val submitterUserId: String,
    val submitterDisplayName: String,
    val values: Map<String, String>,
    val submittedAt: String,
    val updatedAt: String,
)

data class CollectionTask(
    val id: String,
    val groupId: String,
    val createdBy: String,
    val createdByDisplayName: String,
    val title: String,
    val description: String,
    val status: String,
    val dueAt: String,
    val closedAt: String?,
    val submittedCount: Int,
    val memberCount: Int,
    val canManage: Boolean,
    val mySubmission: CollectionSubmission?,
    val fields: List<CollectionField>,
    val submissions: List<CollectionSubmission>,
)

data class DirectoryMember(
    val id: String,
    val username: String,
    val displayName: String,
    val employeeNo: String?,
    val status: String,
    val primaryDepartmentId: String? = null,
    val managerUserId: String? = null,
    val memberType: String = "INTERNAL",
    val externalOrganization: String? = null,
    val favorite: Boolean = false,
    val blocked: Boolean = false,
)

data class OrganizationDepartment(
    val id: String,
    val parentId: String?,
    val name: String,
    val sortOrder: Int,
    val status: String,
)

data class ChatMessage(
    val id: String,
    val conversationId: String,
    val senderUserId: String,
    val sequence: Long,
    val content: String,
    val messageType: String,
    val createdAt: String,
    val recalledAt: String?,
    val fileId: String? = null,
    val senderDisplayName: String? = null,
    val replyToMessageId: String? = null,
    val important: Boolean = false,
    val editedAt: String? = null,
    val mentionedUserIds: List<String> = emptyList(),
    val mentionAll: Boolean = false,
    val voiceDurationSeconds: Int? = null,
    val heardByMe: Boolean = true,
)

data class MessageConfirmation(
    val messageId: String,
    val confirmedCount: Int,
    val requiredCount: Int,
    val confirmedByMe: Boolean,
)

data class MessageForwardResult(
    val messageId: String,
    val sourceCount: Int,
    val mode: String,
)

data class SecureFile(
    val id: String,
    val displayName: String,
    val mediaType: String,
    val sizeBytes: Long,
    val previewSupported: Boolean,
    val permissions: Set<String>,
    val currentVersion: Int = 1,
    val locationCode: String = "",
)

data class FileTransfer(val displayName: String, val mediaType: String, val sizeBytes: Long)

data class AppNotification(
    val id: String,
    val type: String,
    val actorDisplayName: String?,
    val resourceType: String,
    val resourceId: String,
    val bodyPreview: String?,
    val readAt: String?,
    val createdAt: String,
    val groupId: String? = null,
)

data class NotificationPreference(
    val quietHoursEnabled: Boolean,
    val quietStart: String?,
    val quietEnd: String?,
    val requestedPreviewEnabled: Boolean,
    val effectivePreviewEnabled: Boolean,
    val mutedCategories: List<String>,
    val enterprisePreviewEnabled: Boolean,
    val sensitiveScreenCaptureBlocked: Boolean,
    val dynamicWatermarkEnabled: Boolean,
)

data class ApprovalTask(
    val id: String,
    val instanceId: String,
    val title: String,
    val applicantName: String,
    val stepName: String,
    val mode: String,
    val status: String,
    val createdAt: String,
)

data class ApprovalDefinitionSummary(
    val id: String,
    val name: String,
    val description: String,
    val status: String,
    val currentVersion: Int,
    val templateCode: String? = null,
)

data class ApprovalFormField(
    val key: String,
    val label: String,
    val type: String,
    val required: Boolean,
    val options: List<String>,
)

data class ApprovalDefinition(
    val id: String,
    val name: String,
    val description: String,
    val status: String,
    val fields: List<ApprovalFormField>,
)

data class ApprovalSummary(
    val id: String,
    val title: String,
    val definitionName: String,
    val applicantName: String,
    val status: String,
    val currentStep: Int,
    val submittedAt: String,
)

data class ApprovalTrace(
    val action: String,
    val actorName: String,
    val opinion: String?,
    val createdAt: String,
)

data class ApprovalTaskDetail(
    val id: String,
    val stepIndex: Int,
    val stepName: String,
    val mode: String,
    val roundNo: Int,
    val assigneeName: String,
    val status: String,
    val decision: String?,
    val opinion: String?,
    val createdAt: String,
    val decidedAt: String?,
)

data class ApprovalAttachment(
    val fileId: String,
    val displayName: String,
    val mediaType: String,
    val sizeBytes: Long,
    val previewSupported: Boolean,
    val permissions: Set<String>,
)

data class ApprovalInstance(
    val id: String,
    val applicantUserId: String,
    val title: String,
    val definitionName: String,
    val applicantName: String,
    val status: String,
    val currentStep: Int,
    val submittedAt: String,
    val completedAt: String?,
    val formFields: List<Pair<String, String>>,
    val traces: List<ApprovalTrace>,
    val attachments: List<ApprovalAttachment>,
    val tasks: List<ApprovalTaskDetail>,
)

data class AttendanceClockRecord(
    val id: String,
    val clockType: String,
    val method: String,
    val clockedAt: String,
)

data class AttendanceToday(
    val date: String,
    val calendarName: String?,
    val dayType: String?,
    val nonWorking: Boolean,
    val assignmentReason: String?,
    val groupName: String?,
    val shiftName: String?,
    val startTime: String?,
    val endTime: String?,
    val records: List<AttendanceClockRecord>,
)

data class AttendanceDailyResult(
    val date: String,
    val statusCode: String,
    val statusDescription: String,
    val shiftName: String?,
    val clockCount: Int,
    val corrected: Boolean,
)

data class AttendanceResultSummary(
    val from: String,
    val to: String,
    val totalDays: Int,
    val workingDays: Int,
    val normalDays: Int,
    val abnormalDays: Int,
    val leaveDays: Int,
    val nonWorkingDays: Int,
    val unassignedDays: Int,
    val correctedDays: Int,
)

data class LeaveBalance(
    val leaveTypeId: String,
    val name: String,
    val year: Int,
    val allocatedMinutes: Int,
    val usedMinutes: Int,
    val remainingMinutes: Int,
    val allowOverdraft: Boolean,
)

data class LeaveType(
    val id: String,
    val code: String,
    val name: String,
    val minimumUnitMinutes: Int,
    val proofRequired: Boolean,
    val status: String,
)

data class LeaveRequestSummary(
    val id: String,
    val leaveTypeName: String,
    val startDate: String,
    val endDate: String,
    val requestedMinutes: Int,
    val reason: String,
    val status: String,
    val appliedAt: String,
    val approvalInstanceId: String,
)

data class AttendanceCorrectionRequest(
    val id: String,
    val date: String,
    val requestType: String,
    val originalStatusCode: String,
    val requestedStatusCode: String,
    val reason: String,
    val status: String,
    val appliedAt: String,
    val approvalInstanceId: String,
)

data class AttendanceRequestPolicy(val windowDays: Int, val monthlyLimit: Int)

data class AccountDevice(
    val id: String,
    val name: String,
    val platform: String,
    val trustStatus: String,
    val riskStatus: String,
    val firstSeenAt: String,
    val lastActiveAt: String,
    val current: Boolean,
    val activeSessionCount: Int,
)

data class FileLibraryItem(
    val id: String,
    val displayName: String,
    val mediaType: String,
    val sizeBytes: Long,
    val status: String,
    val currentVersion: Int,
    val locationCode: String,
    val createdAt: String,
    val canRestore: Boolean,
)

data class FileVersion(
    val versionNo: Int,
    val mediaType: String,
    val sizeBytes: Long,
    val sha256: String,
    val createdBy: String,
    val sourceVersion: Int?,
    val createdAt: String,
)

data class GroupAnnouncement(
    val id: String,
    val groupId: String,
    val groupName: String,
    val content: String,
    val publishedByDisplayName: String,
    val publishedAt: String,
    val confirmedCount: Int,
    val confirmedByMe: Boolean,
)

data class MessageDiscoveryItem(
    val messageId: String,
    val conversationId: String,
    val group: Boolean,
    val senderUserId: String,
    val content: String,
    val messageType: String,
    val fileId: String?,
    val recalled: Boolean,
    val timestamp: String,
)

data class UnifiedSearchResults(
    val contacts: List<DirectoryMember>,
    val groups: List<GroupConversation>,
    val messages: List<MessageDiscoveryItem>,
    val files: List<FileLibraryItem>,
)

data class BusinessSpaceRegion(val id: String, val name: String, val sortOrder: Int)

data class BusinessSpaceJoinRequest(
    val id: String,
    val requesterUserId: String,
    val requesterDisplayName: String,
    val status: String,
    val reason: String?,
    val createdAt: String,
)

data class BusinessSpace(
    val id: String,
    val name: String,
    val description: String,
    val visibility: String,
    val visibilityDepartmentId: String?,
    val joinRule: String,
    val status: String,
    val membershipStatus: String,
    val memberRole: String?,
    val regions: List<BusinessSpaceRegion>,
    val pendingRequests: List<BusinessSpaceJoinRequest>,
)

data class AdminAccess(
    val enterpriseAdmin: Boolean,
    val platformOperator: Boolean,
    val operations: Boolean,
    val securityAuditor: Boolean,
    val trustedDevice: Boolean,
)

data class AdminDashboard(
    val domain: String,
    val tenantCount: Long,
    val activeUsers: Long,
    val messages: Long,
    val files: Long,
    val approvals: Long,
    val clockRecords: Long,
    val openAlerts: Long,
    val generatedAt: String,
)

data class OrganizationPosition(val id: String, val name: String, val description: String, val status: String)
data class OrganizationRole(val id: String, val name: String, val description: String, val permissions: List<String>)
data class OrganizationRoleAssignment(
    val id: String,
    val roleId: String,
    val userId: String,
    val scopeType: String,
    val scopeDepartmentId: String?,
)

data class AdminInvitation(
    val id: String,
    val username: String?,
    val displayName: String?,
    val email: String?,
    val phone: String?,
    val maxUses: Int,
    val usedCount: Int,
    val expiresAt: String,
    val revokedAt: String?,
)

data class LifecycleUser(
    val id: String,
    val username: String,
    val displayName: String,
    val status: String,
    val role: String,
    val updatedAt: String,
)

data class RtcTenantPolicy(
    val enabled: Boolean,
    val mediaEnabled: Boolean,
    val audioEnabled: Boolean,
    val videoEnabled: Boolean,
    val qualityTelemetryEnabled: Boolean,
    val weakNetworkAudioFirst: Boolean,
    val allowedMemberType: String,
    val maxConcurrentCalls: Int,
    val maxConcurrentVideoCalls: Int,
    val ringTimeoutSeconds: Int,
    val reconnectTimeoutSeconds: Int,
)

/** Tenant-admin projection deliberately omits actor/call identifiers and raw network measurements. */
data class RtcQualitySummarySample(
    val qualityLevel: String,
    val networkType: String,
    val phase: String,
    val degradationReason: String?,
    val failureCode: String?,
    val sampledAt: String,
)

data class RtcMeetingPolicy(
    val enabled: Boolean,
    val maxParticipants: Int,
    val memberVideoEnabled: Boolean,
    val screenShareEnabled: Boolean,
    val recordingEnabled: Boolean,
)

data class PlatformTenant(
    val id: String,
    val code: String,
    val name: String,
    val status: String,
    val userCount: Int,
    val createdAt: String,
)

data class RiskAlert(
    val id: String,
    val tenantId: String,
    val type: String,
    val severity: String,
    val title: String,
    val summary: String,
    val status: String,
    val occurrenceCount: Int,
    val lastSeenAt: String,
)

data class AdminAuditEvent(
    val id: String,
    val tenantId: String,
    val actorUserId: String?,
    val eventType: String,
    val targetType: String,
    val targetId: String,
    val requestId: String?,
    val createdAt: String,
)

data class CapabilityReadiness(val name: String, val status: String, val code: String, val detail: String)

data class OperationsReadiness(
    val runtimeStatus: String,
    val storageStatus: String,
    val backupStatus: String,
    val backupAgeSeconds: Long?,
    val realtimeOutboxPending: Long?,
    val realtimeOutboxRetrying: Long?,
    val webhookRetryPending: Long?,
    val webhookDeadLetters: Long?,
    val rtcControlFailures: Long?,
    val capabilities: List<CapabilityReadiness>,
    val generatedAt: String,
)

data class OpenPlatformOperationsSummary(
    val applications: Long,
    val activeApplications: Long,
    val webhooks: Long,
    val activeWebhooks: Long,
    val bots: Long,
    val activeBotInstallations: Long,
    val retryingDeliveries: Long,
    val deadLetters: Long,
)

data class MobileOperationsSummary(
    val dashboard: AdminDashboard,
    val readiness: OperationsReadiness,
    val openPlatform: OpenPlatformOperationsSummary,
    val riskAlerts: List<RiskAlert>,
    val auditEvents: List<AdminAuditEvent>,
    val page: Int = 0,
    val hasNext: Boolean = false,
)

data class MobilePlatformSummary(val dashboard: AdminDashboard, val tenants: List<PlatformTenant>,
    val page: Int = 0, val hasNext: Boolean = false)

data class RealtimeEvent(
    val type: String, val targetId: String?, val callId: String? = null, val sequence: Long? = null,
)

class ApiException(val status: Int, val code: String?, override val message: String) : Exception(message)
