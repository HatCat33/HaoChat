package com.haochat.mobile.group

import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.ApiException
import com.haochat.mobile.model.DirectoryMember
import com.haochat.mobile.model.GroupTemplate
import com.haochat.mobile.model.Session
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

internal data class GroupCandidates(val members: List<DirectoryMember>, val templates: List<GroupTemplate>)

/** Candidate queries belong to one create/invite dialog, not just its selected department. */
internal class GroupCandidatesController(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<MainUiState>,
    private val read: suspend (departmentId: String?, creating: Boolean) -> GroupCandidates,
    private val onExpired: (Throwable) -> Unit,
) {
    private class Owner(val account: Session, val groupId: String?)
    private var owner: Owner? = null
    private val known = mutableMapOf<String, DirectoryMember>()
    private val byDepartment = mutableMapOf<String?, Set<String>>()

    fun accepts(draft: GroupCreation): Boolean {
        val start = owner ?: return false
        return start.groupId == null && ready && draft.valid(start.account.userId, state.value.groupTemplates, known)
    }
    private var request = 0L
    private var reader: Job? = null

    private fun current(start: Owner): Boolean {
        val value = state.value
        return value.session === start.account && if (start.groupId == null) value.selectedChat == null
        else value.groupInfoOpen && value.selectedChat?.let { it.group && it.id == start.groupId } == true
    }

    fun callbackGuard(): () -> Boolean {
        val start = owner
        return { start != null && owner === start && current(start) }
    }

    val ready: Boolean get() = callbackGuard()() && !state.value.groupCandidatesLoading && state.value.groupCandidatesError == null

    fun close() {
        owner = null
        known.clear()
        byDepartment.clear()
        request++
        reader?.cancel()
        state.value = state.value.copy(groupCandidates = emptyList(), groupTemplates = emptyList(),
            groupCandidateDepartmentId = null, groupCandidatesLoading = false, groupCandidatesError = null, groupCreateIssue = null)
    }

    fun enter() {
        close()
        val value = state.value
        val account = value.session ?: return
        val groupId = if (value.selectedChat == null) null else value.selectedChat.takeIf { it.group && value.groupInfoOpen }?.id ?: return
        owner = Owner(account, groupId)
        selectDepartment(null)
    }

    fun selectDepartment(departmentId: String?) {
        val start = owner ?: return
        if (!current(start)) return close()
        val active = callbackGuard()
        val ticket = ++request
        reader?.cancel()
        state.value = state.value.copy(groupCandidateDepartmentId = departmentId, groupCandidates = emptyList(),
            groupTemplates = emptyList(), groupCandidatesLoading = true, groupCandidatesError = null)
        reader = scope.launch {
            try {
                if (!active() || ticket != request) return@launch
                val result = read(departmentId, start.groupId == null)
                if (!active() || ticket != request) return@launch
                val members = result.members.filter { it.status == "ACTIVE" }
                if (start.groupId == null) {
                    val ids = members.mapTo(mutableSetOf()) { it.id }
                    byDepartment.put(departmentId, ids)?.minus(ids)?.forEach { known.remove(it) }
                    result.members.filter { it.status != "ACTIVE" }.forEach { known.remove(it.id) }
                    members.associateByTo(known) { it.id }
                }
                state.value = state.value.copy(groupCandidates = members,
                    groupTemplates = if (start.groupId == null) result.templates else emptyList())
            } catch (failure: Exception) {
                if (!active() || ticket != request) return@launch
                if (failure is ApiException && failure.status == 401) onExpired(failure)
                else state.value = state.value.copy(groupCandidatesError = when {
                    failure is CancellationException -> "候选列表请求已取消，请重新加载。"
                    failure is ApiException && failure.status in setOf(403, 404) -> "当前没有权限读取该候选列表，请返回核对。"
                    else -> "候选列表暂时无法加载，请重试。"
                })
                if (failure is CancellationException) throw failure
            } finally {
                if (active() && ticket == request) state.value = state.value.copy(groupCandidatesLoading = false)
            }
        }
    }
}
