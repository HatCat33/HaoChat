package com.haochat.mobile.office

import com.haochat.mobile.AdminWorkspaceDomain
import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.LifecycleUser

internal data class MemberCriteria(val query: String = "", val status: String? = null, val role: String? = null) {
    fun matches(member: LifecycleUser): Boolean {
        val term = query.trim()
        return (status == null || status == member.status) && (role == null || role == member.role) &&
            (member.displayName.contains(term, true) || member.username.contains(term, true))
    }
}

internal data class RoleScopeSummary(val role: String, val scope: String)

internal data class MemberReview(
    val member: LifecycleUser,
    val scopes: List<RoleScopeSummary>?,
    val self: Boolean,
    val mayChange: Boolean,
)

internal fun MainUiState.reviewMember(member: LifecycleUser): MemberReview? {
    val account = session ?: return null
    if (!canStartAdminChange(AdminWorkspaceDomain.ENTERPRISE) || EnterpriseSection.MEMBERS in adminUnavailable ||
        adminLifecycleUsers.singleOrNull { it.id == member.id } != member) return null
    val roles = adminRoles.associateBy { it.id }
    val units = if (EnterpriseSection.ORGANIZATION in adminUnavailable) emptyMap()
        else adminDepartments.filter { it.status == "ACTIVE" }.associateBy { it.id }
    val scopes = if (EnterpriseSection.ROLES in adminUnavailable) null else adminRoleAssignments
        .filter { it.userId == member.id }.map {
            val label = when (it.scopeType) {
                "TENANT" -> "本企业"
                "DEPARTMENT" -> units[it.scopeDepartmentId]?.name?.let { name -> "部门 · $name" } ?: "部门范围暂不可见"
                else -> "指定范围"
            }
            RoleScopeSummary(roles[it.roleId]?.name ?: "角色资料暂不可见", label)
        }.sortedBy { it.role }
    return MemberReview(member, scopes, member.id == account.userId, member.allowedActions(account.userId).isNotEmpty())
}
