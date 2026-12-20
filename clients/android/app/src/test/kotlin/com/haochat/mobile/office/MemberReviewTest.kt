package com.haochat.mobile.office

import com.haochat.mobile.MainUiState
import com.haochat.mobile.AdminWorkspaceDomain
import com.haochat.mobile.model.*
import org.junit.Test
import kotlin.test.*

class MemberReviewTest {
    private val member = LifecycleUser("p", "peer", "周明", "LOCKED", "MEMBER", "")
    private val state = MainUiState(
        session = Session("tenant", "me", "", "TENANT_ADMIN", "", "", "", ""),
        adminAccess = AdminAccess(true, false, false, false, false), adminWorkspaceOpen = true,
        adminLifecycleUsers = listOf(member),
        adminDepartments = listOf(OrganizationDepartment("unit", null, "工程部", 0, "ACTIVE")),
        adminRoles = listOf(OrganizationRole("r", "巡检员", "", emptyList())),
        adminRoleAssignments = listOf(
            OrganizationRoleAssignment("a", "r", "p", "DEPARTMENT", "unit"),
            OrganizationRoleAssignment("b", "r", "another", "TENANT", null)),
    )

    @Test fun criteriaCombineRatherThanReplace() {
        val conditions = MemberCriteria(" PEER ", "LOCKED", "MEMBER")
        assertTrue(conditions.matches(member))
        assertFalse(conditions.matches(member.copy(status = "FROZEN")))
        assertFalse(conditions.matches(member.copy(role = "TENANT_ADMIN")))
        assertTrue(MemberCriteria("周").matches(member))
    }

    @Test fun reviewOnlyResolvesLoadedVisibleAssignments() {
        val review = assertNotNull(state.reviewMember(member))
        assertTrue(review.mayChange)
        assertEquals(listOf(RoleScopeSummary("巡检员", "部门 · 工程部")), review.scopes)
        val missing = state.copy(adminUnavailable = setOf(EnterpriseSection.ORGANIZATION)).reviewMember(member)
        assertEquals("部门范围暂不可见", missing?.scopes?.single()?.scope)
        val unavailable = state.copy(adminUnavailable = setOf(EnterpriseSection.ROLES)).reviewMember(member)
        assertNull(unavailable?.scopes)
    }

    @Test fun staleDataAndWrongDomainFailClosed() {
        assertNull(state.reviewMember(member.copy(username = "stale")))
        assertNull(state.copy(adminAccess = null).reviewMember(member))
        assertNull(state.copy(adminDomain = AdminWorkspaceDomain.OPERATIONS).reviewMember(member))
        assertNull(state.copy(adminWriting = true).reviewMember(member))
        assertNull(state.copy(adminLoading = true).reviewMember(member))
        assertNull(state.copy(session = null).reviewMember(member))
        assertNull(state.copy(adminUnavailable = setOf(EnterpriseSection.MEMBERS)).reviewMember(member))
    }

    @Test fun selfRemainsReadOnly() {
        val self = member.copy(id = "me")
        val review = assertNotNull(state.copy(adminLifecycleUsers = listOf(self)).reviewMember(self))
        assertTrue(review.self)
        assertFalse(review.mayChange)
    }
}
