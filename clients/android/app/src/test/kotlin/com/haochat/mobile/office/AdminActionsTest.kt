package com.haochat.mobile.office

import com.haochat.mobile.AdminWorkspaceDomain
import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.AccountDevice
import com.haochat.mobile.model.AdminAccess
import com.haochat.mobile.model.LifecycleUser
import com.haochat.mobile.model.RiskAlert
import com.haochat.mobile.model.Session
import com.haochat.mobile.ui.filterDevices
import com.haochat.mobile.ui.lifecycleActions
import org.junit.Assert.*
import org.junit.Test

class AdminActionsTest {
    private val actor = Session("tenant", "me", "测试", "MEMBER", "", "", "", "")
    private val access = AdminAccess(true, false, false, true, true)
    private val member = LifecycleUser("other", "member", "成员", "ACTIVE", "MEMBER", "now")
    private val state = MainUiState(session = actor, adminWorkspaceOpen = true, adminAccess = access,
        adminLifecycleUsers = listOf(member), adminReceipt = "receipt")
    private val alert = RiskAlert("event", "tenant", "DEVICE", "CRITICAL", "设备", "summary", "OPEN", 1, "now")

    @Test fun adminActionsRequireTheActualDomainAndNoOtherPendingWork() {
        val enterprise = AdminWorkspaceDomain.ENTERPRISE
        val security = AdminWorkspaceDomain.SECURITY
        assertTrue(state.canStartAdminChange(enterprise))
        assertFalse(state.canStartAdminChange(security))
        listOf(state.copy(adminLoading = true), state.copy(adminWriting = true), state.copy(adminAccess = null),
            state.copy(adminWorkspaceOpen = false), state.copy(adminError = "expired"), state.copy(session = null))
            .forEach { assertFalse(it.canStartAdminChange(enterprise)) }
        assertTrue(state.copy(adminDomain = security).canStartAdminChange(security))
        assertFalse(state.copy(adminDomain = security, adminAccess = access.copy(trustedDevice = false))
            .canStartAdminChange(security))
    }

    @Test fun leavingDomainClearsRestrictedObjectsWithoutLoggingOut() {
        val cleaned = state.withoutAdminData()
        assertTrue(cleaned.adminLifecycleUsers.isEmpty())
        assertNull(cleaned.adminReceipt)
        assertSame(actor, cleaned.session)
        assertSame(access, cleaned.adminAccess)
    }

    @Test fun actionsNeverTargetSelfOrAnUnknownState() {
        assertTrue(member.allowedActions(null).isEmpty())
        assertTrue(member.allowedActions(member.id).isEmpty())
        listOf("ACTIVE", "FROZEN", "LOCKED", "DEACTIVATED", "TERMINATED", "UNKNOWN").forEach { status ->
            assertEquals(lifecycleActions(status).map { it.first }.toSet(), member.copy(status = status).allowedActions("me"))
        }
    }

    @Test fun alertFilteringDoesNotSearchDetailsAndClosedItemsStayReadOnly() {
        val closed = alert.copy(id = "second", severity = "LOW", status = "FALSE_POSITIVE")
        val page = listOf(alert, closed)
        assertEquals(listOf(alert), filterAlertPage(page, AlertFilter.ACTIVE, " device "))
        assertEquals(listOf(alert), filterAlertPage(page, AlertFilter.CRITICAL, "设备"))
        assertEquals(listOf(closed), filterAlertPage(page, AlertFilter.CLOSED, ""))
        assertTrue(filterAlertPage(page, AlertFilter.ALL, "summary").isEmpty())
        assertTrue(alert.canTransitionTo("INVESTIGATING"))
        assertFalse(closed.canTransitionTo("RESOLVED"))
        assertFalse(alert.copy(status = "RESOLVED").canTransitionTo("INVESTIGATING"))
        assertFalse(alert.copy(status = "INVESTIGATING").canTransitionTo("INVESTIGATING"))
        assertFalse(alert.canTransitionTo("UNKNOWN"))
    }

    @Test fun deviceFilterIntersectsCategoryAndCannotTargetCurrentDevice() {
        val current = AccountDevice("this", "办公手机", "ANDROID", "TRUSTED", "LOW", "", "", true, 1)
        val old = current.copy(id = "old", name = "备用机", trustStatus = "DISABLED", current = false)
        val all = listOf(current, old)
        assertEquals(listOf(old), filterDevices(all, "DISABLED", "android"))
        assertTrue(filterDevices(all, "DISABLED", "办公").isEmpty())
        assertFalse(current.canPerform("DISABLE"))
        assertFalse(current.canPerform("REMOTE_LOGOUT"))
        assertFalse(old.canPerform("DISABLE"))
        assertFalse(old.canPerform("REMOTE_LOGOUT"))
        assertTrue(old.canPerform("RESTORE"))
    }
}
