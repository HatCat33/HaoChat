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
)

data class GroupMember(
    val userId: String,
    val username: String,
    val displayName: String,
    val role: String,
    val mutedUntil: String? = null,
)

data class DirectoryMember(
    val id: String,
    val username: String,
    val displayName: String,
    val employeeNo: String?,
    val status: String,
    val primaryDepartmentId: String? = null,
    val managerUserId: String? = null,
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

data class RealtimeEvent(val type: String, val targetId: String?)

class ApiException(val status: Int, val code: String?, override val message: String) : Exception(message)
