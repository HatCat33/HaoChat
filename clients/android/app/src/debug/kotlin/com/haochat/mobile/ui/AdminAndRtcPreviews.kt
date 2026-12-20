package com.haochat.mobile.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.haochat.mobile.AdminWorkspaceDomain
import com.haochat.mobile.MainUiState
import com.haochat.mobile.RtcCallPhase
import com.haochat.mobile.RtcCallUiState
import com.haochat.mobile.media.RtcAudioRoute
import com.haochat.mobile.model.*
import com.haochat.mobile.office.EnterpriseSection

private val previewDashboard = AdminDashboard(
    domain = "ENTERPRISE", tenantCount = 1, activeUsers = 326, messages = 8452,
    files = 632, approvals = 18, clockRecords = 301, openAlerts = 2,
    generatedAt = "2026-12-17T00:30:00Z",
)

private val previewAccess = AdminAccess(true, true, true, true, true)

private fun enterprisePreviewState() = MainUiState(
    restoringSession = false,
    adminAccess = previewAccess,
    adminWorkspaceOpen = true,
    adminDomain = AdminWorkspaceDomain.ENTERPRISE,
    enterpriseAdminDashboard = previewDashboard,
    adminDepartments = listOf(
        OrganizationDepartment("d1", null, "华东研发中心", 1, "ACTIVE"),
        OrganizationDepartment("d2", "d1", "移动产品部", 2, "ACTIVE"),
    ),
    adminPositions = listOf(OrganizationPosition("p1", "移动产品负责人", "负责移动产品交付", "ACTIVE")),
    adminLifecycleUsers = listOf(
        LifecycleUser("u1", "zhangsan", "张珊", "ACTIVE", "MEMBER", "2026-12-16T12:00:00Z"),
        LifecycleUser("u2", "lixiao", "李晓", "FROZEN", "MEMBER", "2026-12-16T13:00:00Z"),
    ),
    adminRoles = listOf(OrganizationRole("r1", "部门审批管理员", "仅管理本部门审批", listOf("APPROVAL_MANAGE"))),
    adminRoleAssignments = listOf(OrganizationRoleAssignment("a1", "r1", "u1", "DEPARTMENT", "d2")),
    adminLoginPolicy = LoginPolicy("demo", "演示企业", true, true, false, true, false),
    adminRtcPolicy = RtcTenantPolicy(true, false, true, true, true, true, "INTERNAL", 20, 5, 30, 20),
    adminMeetingPolicy = RtcMeetingPolicy(true, 50, true, true, false),
)

private fun operationsPreviewState(domain: AdminWorkspaceDomain) = MainUiState(
    restoringSession = false,
    adminAccess = previewAccess,
    adminWorkspaceOpen = true,
    adminDomain = domain,
    mobileOperationsSummary = MobileOperationsSummary(
        previewDashboard.copy(domain = "OPERATIONS"),
        OperationsReadiness(
            "UP", "UP", "FRESH", 120, 3, 1, 2, 1, 0,
            listOf(
                CapabilityReadiness("RTC_CALL", "BLOCKED", "BLOCKED_EXTERNAL_RTC_MEDIA_E2E", "需媒体引擎和 TURN/TLS"),
                CapabilityReadiness("OFFICE", "BLOCKED", "BLOCKED_EXTERNAL_OFFICE_INTEGRATION", "需外部 Office 资源"),
            ), "2026-12-17T00:30:00Z",
        ),
        OpenPlatformOperationsSummary(4, 3, 6, 4, 2, 2, 2, 1),
        listOf(RiskAlert("alert-1", "tenant-1", "ABNORMAL_LOGIN", "HIGH", "异常登录尝试",
            "同一账号短时间内多次失败", "OPEN", 6, "2026-12-17T00:20:00Z")),
        listOf(AdminAuditEvent("audit-1", "tenant-1", "user-1", "DEVICE_STATUS_CHANGED", "DEVICE",
            "device-1", "req-123", "2026-12-17T00:15:00Z")),
    ),
)

@Composable
private fun AdminPreview(state: MainUiState, section: EnterpriseSection? = null, dark: Boolean = false) {
    PreviewTheme(dark = dark) {
        AdminWorkspaceSurface(state, {}, {}, {}, { _, _, _, _ -> },
            { _, _, _, _, _, _ -> }, { _, _, _, _ -> }, initialSection = section)
    }
}

@Preview(name = "27 企业管理·手机", group = "管理", showBackground = true, widthDp = 393, heightDp = 852)
@Composable private fun EnterpriseAdminPhonePreview() = AdminPreview(enterprisePreviewState())

@Preview(name = "28 企业管理·宽屏", group = "管理", showBackground = true, widthDp = 900, heightDp = 700)
@Composable private fun EnterpriseAdminWidePreview() = AdminPreview(enterprisePreviewState())

@Preview(name = "成员状态 · 窄屏", group = "管理", showBackground = true, widthDp = 360, heightDp = 740)
@Composable private fun EnterpriseMembersPreview() = AdminPreview(enterprisePreviewState(), EnterpriseSection.MEMBERS)

@Preview(name = "组织与岗位", group = "管理", showBackground = true, widthDp = 393, heightDp = 852)
@Composable private fun EnterpriseOrganizationPreview() = AdminPreview(enterprisePreviewState(), EnterpriseSection.ORGANIZATION)

@Preview(name = "角色与范围", group = "管理", showBackground = true, widthDp = 393, heightDp = 852)
@Composable private fun EnterpriseRolesPreview() = AdminPreview(enterprisePreviewState(), EnterpriseSection.ROLES)

@Preview(name = "登录与邀请", group = "管理", showBackground = true, widthDp = 393, heightDp = 852)
@Composable private fun EnterpriseLoginPreview() = AdminPreview(enterprisePreviewState(), EnterpriseSection.LOGIN)

@Preview(name = "通话与会议 · 暗色", group = "管理", showBackground = true, widthDp = 393, heightDp = 852)
@Composable private fun EnterpriseMediaPreview() = AdminPreview(enterprisePreviewState(), EnterpriseSection.MEDIA, dark = true)

@Preview(name = "分区待刷新 · 大字号", group = "管理", showBackground = true, widthDp = 360, heightDp = 740, fontScale = 1.3f)
@Composable private fun EnterpriseUnavailablePreview() = AdminPreview(
    enterprisePreviewState().copy(adminUnavailable = setOf(EnterpriseSection.MEDIA), adminRtcPolicy = null,
        adminMeetingPolicy = null, adminRtcQualitySummary = emptyList()), EnterpriseSection.MEDIA,
)

@Preview(name = "29 运维管理", group = "管理", showBackground = true, widthDp = 393, heightDp = 852)
@Composable private fun OperationsAdminPreview() = AdminPreview(operationsPreviewState(AdminWorkspaceDomain.OPERATIONS))

@Preview(name = "30 安全审计·暗色", group = "管理", showBackground = true, widthDp = 393, heightDp = 852)
@Composable private fun SecurityAdminPreview() {
    PreviewTheme(dark = true) {
        AdminWorkspaceSurface(operationsPreviewState(AdminWorkspaceDomain.SECURITY), {}, {}, {},
            { _, _, _, _ -> }, { _, _, _, _, _, _ -> }, { _, _, _, _ -> })
    }
}

@Preview(name = "31 群会议", group = "RTC", showBackground = true, widthDp = 393, heightDp = 852)
@Composable private fun RtcMeetingPreview() {
    PreviewTheme {
        RtcMeetingScreen(
            meeting = RtcMeetingUiState("meeting-1", "移动产品周会", "LOBBY", false, "HOST", listOf(
                RtcMeetingParticipantUi("u1", "张珊", "HOST", true, false, true, true, false, true),
                RtcMeetingParticipantUi("u2", "李晓", "MEMBER", true, true, true, false, false),
                RtcMeetingParticipantUi("u3", "王明", "MEMBER", false, true, true, false, false),
            ), screenShareAvailable = false, inLobby = true, message = "媒体引擎未配置；当前仅预览控制面。"),
            onJoin = {}, onLeave = {}, onToggleMute = {}, onToggleVideo = {}, onScreenShare = {},
            onManage = { _, _ -> },
        )
    }
}

@Preview(name = "32 一对一通话·安全停止", group = "RTC", showBackground = true, widthDp = 393, heightDp = 852)
@Composable private fun RtcCallFailClosedPreview() {
    PreviewTheme {
        RtcCallSurface(
            call = RtcCallUiState(
                call = RtcCall("call-1", "conversation-1", "u1", "u2", "CONNECTING", null,
                    2, 2, "2026-12-17T01:00:00Z", "VIDEO"),
                phase = RtcCallPhase.ERROR,
                peerName = "李晓",
                message = "媒体适配器未配置；控制面状态不会被当作可听见或可看见的成功",
            ),
            availableRoutes = setOf(RtcAudioRoute.EARPIECE, RtcAudioRoute.SPEAKER),
            onReject = {}, onAccept = {}, onMute = {}, onRoute = {}, onToggleCamera = {},
            onSwitchCamera = {}, onHangup = {}, onRetry = {}, onDismiss = {}, onCancel = {},
        )
    }
}
