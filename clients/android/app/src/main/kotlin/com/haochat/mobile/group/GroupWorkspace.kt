package com.haochat.mobile.group

import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.ApiException
import com.haochat.mobile.model.Session
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

enum class GroupWorkspaceKind { POLL, CHECK_IN, COLLECTION }

data class GroupWorkspaceState(
    val loading: Boolean = false,
    val writing: Boolean = false,
    val error: String? = null,
    val receipt: String? = null,
    val blocked: Boolean = false,
    val accessDenied: Boolean = false,
    val targetId: String? = null,
) {
    val ready: Boolean get() = !loading && !writing && !blocked
}

fun MainUiState.groupStatus(kind: GroupWorkspaceKind) = groupWorkspaces[kind] ?: GroupWorkspaceState()

private fun MainUiState.isOpen(kind: GroupWorkspaceKind) = when (kind) {
    GroupWorkspaceKind.POLL -> groupPollsOpen
    GroupWorkspaceKind.CHECK_IN -> groupCheckInsOpen
    GroupWorkspaceKind.COLLECTION -> collectionTasksOpen
}

private fun MainUiState.withOpen(kind: GroupWorkspaceKind, open: Boolean): MainUiState = when (kind) {
    GroupWorkspaceKind.POLL -> copy(groupPollsOpen = open)
    GroupWorkspaceKind.CHECK_IN -> copy(groupCheckInsOpen = open)
    GroupWorkspaceKind.COLLECTION -> copy(collectionTasksOpen = open)
}

/** Owns request lifetime only; server membership and action permissions remain authoritative. */
internal class GroupWorkspaceController<T>(
    private val kind: GroupWorkspaceKind,
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<MainUiState>,
    private val read: suspend (String) -> List<T>,
    private val replace: MainUiState.(List<T>) -> MainUiState,
    private val merge: MainUiState.(T) -> MainUiState,
    private val onExpired: (Throwable) -> Unit,
) {
    private var visit = 0L
    private var request = 0L
    private var reader: Job? = null
    private class WriteOwner(val account: Session, val groupId: String)
    private val pending = mutableListOf<WriteOwner>()

    private fun feedback(update: GroupWorkspaceState.() -> GroupWorkspaceState) {
        val current = state.value
        state.value = current.copy(groupWorkspaces = current.groupWorkspaces + (kind to current.groupStatus(kind).update()))
    }

    private fun writing() = pending.any { it.account === state.value.session && it.groupId == groupId() }
    private fun groupId() = state.value.selectedChat?.takeIf { it.group }?.id

    fun reset() { visit++; request++; reader?.cancel() }

    fun showAll() {
        if (state.value.isOpen(kind) && !writing()) feedback { copy(targetId = null) }
    }

    fun enter(targetId: String? = null) {
        if (groupId() == null || state.value.session == null) return
        reset()
        state.value = state.value.replace(emptyList()).withOpen(kind, true)
        feedback { GroupWorkspaceState(writing = writing(), targetId = targetId) }
        refresh()
    }

    fun close() {
        reset()
        state.value = state.value.replace(emptyList()).withOpen(kind, false)
        feedback { GroupWorkspaceState() }
    }

    fun callbackGuard(): () -> Boolean {
        val account = state.value.session
        val group = groupId()
        val epoch = visit
        return { account != null && group != null && state.value.session === account &&
            groupId() == group && visit == epoch && state.value.isOpen(kind) }
    }

    fun requireRefresh(message: String) {
        if (state.value.isOpen(kind) && !writing()) feedback { copy(blocked = true, error = message, receipt = null) }
    }

    fun refresh() {
        val group = groupId() ?: return
        if (!state.value.isOpen(kind) || state.value.session == null || writing()) return
        val active = callbackGuard()
        val ticket = ++request
        reader?.cancel()
        state.value = state.value.replace(emptyList())
        feedback { copy(loading = true, error = null, blocked = false, accessDenied = false) }
        reader = scope.launch {
            try {
                if (!active() || request != ticket) return@launch
                val items = read(group)
                if (active() && request == ticket) state.value = state.value.replace(items)
            } catch (failure: Exception) {
                if (failure is CancellationException) {
                    if (active() && request == ticket) feedback { copy(blocked = true, error = "读取已中断，请重新加载。") }
                    throw failure
                }
                if (!active() || request != ticket) return@launch
                fail(failure, writing = false)
            } finally {
                if (active() && request == ticket) feedback { copy(loading = false) }
            }
        }
    }

    fun submit(receipt: String, action: suspend () -> T) {
        val account = state.value.session ?: return
        val group = groupId() ?: return
        if (!state.value.isOpen(kind) || !state.value.groupStatus(kind).ready || writing()) return
        val active = callbackGuard()
        val owner = WriteOwner(account, group)
        pending.add(owner)
        request++
        reader?.cancel()
        feedback { copy(writing = true, loading = false, error = null, receipt = null) }
        scope.launch {
            try {
                if (!active()) return@launch
                val updated = action()
                if (!active()) return@launch
                state.value = state.value.merge(updated)
                feedback { copy(receipt = receipt) }
            } catch (failure: Exception) {
                if (failure is CancellationException) {
                    if (active()) feedback { copy(blocked = true, error = "操作回执尚未确认，请刷新核对。") }
                    throw failure
                }
                if (active()) fail(failure, writing = true)
            } finally {
                pending.remove(owner)
                if (state.value.session === account && groupId() == group && state.value.isOpen(kind)) {
                    feedback { copy(writing = writing()) }
                    // A newly opened visit needs an authoritative read, never this visit's returned object.
                    if (!active() && !writing()) refresh()
                }
            }
        }
    }

    private fun fail(failure: Exception, writing: Boolean) {
        if (failure is ApiException && failure.status == 401) return onExpired(failure)
        val denied = failure is ApiException && failure.status in setOf(403, 404)
        if (denied) {
            state.value = state.value.replace(emptyList())
            feedback { copy(targetId = null) }
        }
        feedback { copy(accessDenied = denied, blocked = !writing || failure !is ApiException || failure.status != 400, error = when {
            denied -> "当前群协作内容已不可访问，请返回群聊核对。"
            failure is ApiException && failure.status == 409 -> "状态已经变化，请刷新后核对。"
            failure is ApiException && failure.status == 400 -> "提交内容不符合要求，请检查后重试。"
            writing -> "未能确认提交结果，请刷新核对后再决定是否重试。"
            else -> "暂时无法加载，请重试。"
        }) }
    }
}
