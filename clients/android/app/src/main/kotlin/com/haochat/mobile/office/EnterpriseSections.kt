package com.haochat.mobile.office

import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.AdminDashboard
import com.haochat.mobile.model.ApiException
import com.haochat.mobile.network.HaoChatApi
import java.io.IOException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

enum class EnterpriseSection(val title: String) {
    ORGANIZATION("组织岗位"), MEMBERS("成员"), ROLES("角色授权"), LOGIN("登录邀请"), MEDIA("通话会议")
}

internal typealias AdminPatch = MainUiState.() -> MainUiState

/** Apply only freshly authorized fields. A failed section never inherits the previous visit's data. */
internal class EnterpriseSections(private val dashboard: AdminDashboard,
    private val patches: Map<EnterpriseSection, AdminPatch?>) {
    fun merge(state: MainUiState): MainUiState {
        val unavailable = EnterpriseSection.entries.filterTo(mutableSetOf()) { patches[it] == null }
        val clean = state.withoutAdminData().copy(enterpriseAdminDashboard = dashboard, adminUnavailable = unavailable)
        return patches.values.filterNotNull().fold(clean) { current, patch -> patch(current) }
    }
}

internal suspend fun readEnterpriseSections(
    authorize: suspend () -> AdminDashboard,
    read: suspend (EnterpriseSection) -> AdminPatch,
): EnterpriseSections = coroutineScope {
    val dashboard = authorize()
    val permits = Semaphore(4)
    val patches = EnterpriseSection.entries.map { section ->
        async {
            val patch = try {
                permits.withPermit { read(section) }
            } catch (_: IOException) {
                null
            } catch (failure: ApiException) {
                if (failure.status !in 500..599) throw failure
                null
            }
            section to patch
        }
    }.awaitAll()
    EnterpriseSections(dashboard, patches.toMap())
}

internal suspend fun loadEnterpriseSections(api: HaoChatApi) =
    readEnterpriseSections(api::enterpriseAdminDashboard) { part ->
        when (part) {
            EnterpriseSection.ORGANIZATION -> {
                val departments = api.departments()
                val positions = api.organizationPositions()
                fun MainUiState.() = copy(adminDepartments = departments, adminPositions = positions)
            }
            EnterpriseSection.MEMBERS -> {
                val members = api.lifecycleUsers()
                fun MainUiState.() = copy(adminLifecycleUsers = members)
            }
            EnterpriseSection.ROLES -> {
                val roles = api.organizationRoles()
                val grants = api.organizationRoleAssignments()
                fun MainUiState.() = copy(adminRoles = roles, adminRoleAssignments = grants)
            }
            EnterpriseSection.LOGIN -> {
                val policy = api.adminLoginPolicy()
                val invitations = api.adminInvitations()
                fun MainUiState.() = copy(adminLoginPolicy = policy, adminInvitations = invitations)
            }
            EnterpriseSection.MEDIA -> {
                val rtc = api.rtcTenantPolicy()
                val meetings = api.rtcMeetingPolicy()
                val quality = api.rtcTenantQualitySummary()
                fun MainUiState.() = copy(adminRtcPolicy = rtc, adminMeetingPolicy = meetings, adminRtcQualitySummary = quality)
            }
        }
    }
