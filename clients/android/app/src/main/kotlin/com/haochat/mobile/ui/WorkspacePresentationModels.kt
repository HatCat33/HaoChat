package com.haochat.mobile.ui

import com.haochat.mobile.model.AccountDevice
import com.haochat.mobile.model.AppNotification
import com.haochat.mobile.model.ApprovalTask
import com.haochat.mobile.model.GroupAnnouncement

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
