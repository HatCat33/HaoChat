package com.haochat.mobile.group

import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.ApiException
import com.haochat.mobile.model.DirectoryMember
import com.haochat.mobile.model.GroupConversation
import com.haochat.mobile.model.GroupTemplate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

internal const val GROUP_INVITEE_LIMIT = 499

internal data class GroupCreation(
    val name: String,
    val members: List<DirectoryMember>,
    val type: String,
    val template: GroupTemplate?,
) {
    fun valid(self: String, templates: List<GroupTemplate>, known: Map<String, DirectoryMember>): Boolean {
        if (name.trim().length !in 1..120 || members.size !in 1..GROUP_INVITEE_LIMIT) return false
        if (type !in setOf("STANDARD", "DEPARTMENT", "PROJECT", "BUSINESS_SPACE")) return false
        if (template != null && (template.groupType != type ||
                templates.singleOrNull { it.templateKey == template.templateKey } != template)) return false
        return members.distinctBy { it.id }.size == members.size && members.all {
            it.id.isNotBlank() && it.id != self && it.status == "ACTIVE" && known[it.id] == it
        }
    }
}

internal class GroupCreator(
    private val state: MutableStateFlow<MainUiState>,
    private val scope: CoroutineScope,
    private val candidates: GroupCandidatesController,
    private val submit: suspend (GroupCreation) -> GroupConversation,
    private val open: (GroupConversation) -> Unit,
    private val expired: (Throwable) -> Unit,
) {
    fun review() {
        if (candidates.ready && !state.value.groupCreating) state.value = state.value.copy(groupCreateIssue = null)
    }

    fun create(draft: GroupCreation) {
        val value = state.value
        val account = value.session ?: return
        if (!candidates.ready || value.selectedChat != null || value.groupCreating || value.groupCreateIssue != null) return
        if (!candidates.accepts(draft)) {
            state.value = value.copy(groupCreateIssue = "候选人或模板已变化，请返回更新选择")
            return
        }
        val active = candidates.callbackGuard()
        state.value = value.copy(groupCreating = true, groupCreateIssue = null)
        scope.launch {
            try {
                val created = submit(draft)
                if (state.value.session !== account) return@launch
                check(created.id.isNotBlank() && created.role == "OWNER")
                val current = active()
                state.value = state.value.copy(groupCreating = false,
                    groups = (state.value.groups + created).distinctBy { it.id },
                    notice = "群聊已创建", error = null)
                if (current) {
                    candidates.close()
                    open(created)
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (state.value.session !== account) return@launch
                state.value = state.value.copy(groupCreating = false)
                if (e is ApiException && e.status == 401) return@launch expired(e)
                if (active()) {
                    val issue = if (e is ApiException && e.status in setOf(400, 403, 404, 409, 422))
                        "无法创建，请返回核对成员、模板与权限"
                    else "未确认建群结果，请先核对会话列表，避免重复建群"
                    state.value = state.value.copy(groupCreateIssue = issue)
                }
            }
        }
    }
}
