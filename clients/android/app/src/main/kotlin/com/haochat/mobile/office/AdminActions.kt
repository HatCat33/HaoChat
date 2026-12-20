package com.haochat.mobile.office

import com.haochat.mobile.AdminWorkspaceDomain
import com.haochat.mobile.MainUiState
import com.haochat.mobile.adminDomainVisible
import com.haochat.mobile.model.AccountDevice
import com.haochat.mobile.model.LifecycleUser
import com.haochat.mobile.model.RiskAlert

internal fun MainUiState.canStartAdminChange(domain: AdminWorkspaceDomain): Boolean =
    session != null && adminWorkspaceOpen && !adminLoading && !adminWriting && adminError == null &&
        adminDomain == domain && adminDomainVisible(adminAccess, domain)

internal fun MainUiState.withoutAdminData() = copy(
    adminUnavailable = emptySet(), adminDepartments = emptyList(),
    enterpriseAdminDashboard = null, adminPositions = emptyList(), adminRoles = emptyList(),
    adminRoleAssignments = emptyList(), adminInvitations = emptyList(), adminLifecycleUsers = emptyList(),
    adminLoginPolicy = null, adminRtcPolicy = null, adminMeetingPolicy = null, adminRtcQualitySummary = emptyList(),
    mobilePlatformSummary = null, mobileOperationsSummary = null, adminReceipt = null,
)

internal fun LifecycleUser.allowedActions(currentUserId: String?): Set<String> {
    if (currentUserId == null || id == currentUserId) return emptySet()
    return when (status) {
        "ACTIVE" -> setOf("FREEZE", "DEACTIVATE", "TERMINATE")
        "LOCKED", "FROZEN", "DEACTIVATED" -> setOf("RESTORE", "TERMINATE")
        else -> emptySet()
    }
}

internal fun RiskAlert.canTransitionTo(next: String): Boolean = when (status) {
    "OPEN" -> next == "INVESTIGATING" || next == "RESOLVED"
    "INVESTIGATING" -> next == "RESOLVED"
    else -> false
}

internal fun AccountDevice.canPerform(action: String): Boolean = !current && when (action) {
    "REMOTE_LOGOUT" -> activeSessionCount > 0 && trustStatus != "DISABLED"
    "DISABLE" -> trustStatus != "DISABLED"
    "RESTORE" -> trustStatus == "DISABLED"
    else -> false
}

internal enum class AlertFilter(val label: String) {
    ALL("全部"), ACTIVE("待跟进"), CRITICAL("严重"), CLOSED("已结案");

    fun accepts(alert: RiskAlert) = when (this) {
        ALL -> true
        ACTIVE -> alert.status == "OPEN" || alert.status == "INVESTIGATING"
        CRITICAL -> alert.severity == "CRITICAL"
        CLOSED -> alert.status == "RESOLVED" || alert.status == "FALSE_POSITIVE"
    }
}

internal fun filterAlertPage(alerts: List<RiskAlert>, filter: AlertFilter, query: String): List<RiskAlert> {
    val term = query.trim()
    return alerts.filter { alert -> filter.accepts(alert) &&
        (term.isEmpty() || alert.title.contains(term, true) || alert.type.contains(term, true)) }
}
