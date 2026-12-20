package com.haochat.mobile.group

import com.haochat.mobile.model.ApiException
import com.haochat.mobile.model.GroupConversation
import com.haochat.mobile.model.GroupMember
import com.haochat.mobile.model.Session
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

internal data class GroupManagementContext(val account: Session, val groupId: String)
internal data class GroupManagementSnapshot(val group: GroupConversation, val members: List<GroupMember>)
internal data class GroupManagementState(
    val snapshot: GroupManagementSnapshot? = null,
    val loading: Boolean = false,
    val writing: Boolean = false,
    val blocked: Boolean = false,
    val error: String? = null,
    val receipt: String? = null,
) {
    val ready: Boolean get() = snapshot != null && !loading && !writing && !blocked
}

/** Coordinates existing group commands; each command still passes server-side authorization. */
internal class GroupManagementController(
    private val scope: CoroutineScope,
    private val context: () -> GroupManagementContext?,
    private val load: suspend (String) -> GroupManagementSnapshot,
    private val onSnapshot: (GroupManagementSnapshot) -> Unit,
    private val onUnavailable: () -> Unit,
    private val onExit: (String) -> Unit,
    private val onExpired: (Throwable) -> Unit,
) {
    private val mutable = MutableStateFlow(GroupManagementState())
    val state: StateFlow<GroupManagementState> = mutable
    private var owner: GroupManagementContext? = null
    private var visit = 0L
    private var request = 0L
    private var reader: Job? = null
    private val pending = mutableListOf<GroupManagementContext>()

    private fun GroupManagementContext.same(other: GroupManagementContext?): Boolean =
        other != null && account === other.account && groupId == other.groupId

    private fun writing(current: GroupManagementContext) = pending.any { it.same(current) }

    fun close() {
        visit++
        request++
        reader?.cancel()
        owner = null
        mutable.value = GroupManagementState()
    }

    fun enter() {
        close()
        val current = context() ?: return
        owner = current
        mutable.value = GroupManagementState(writing = writing(current))
        refresh()
    }

    fun callbackGuard(): () -> Boolean {
        val start = owner
        val epoch = visit
        return { start != null && epoch == visit && start.same(owner) && start.same(context()) }
    }

    fun refresh() {
        val start = owner ?: return
        if (!start.same(context()) || writing(start)) return
        val active = callbackGuard()
        val ticket = ++request
        reader?.cancel()
        mutable.value = mutable.value.copy(snapshot = null, loading = true, error = null, blocked = false)
        onUnavailable()
        reader = scope.launch {
            try {
                if (!active() || ticket != request) return@launch
                val snapshot = load(start.groupId)
                if (!active() || ticket != request) return@launch
                check(snapshot.group.id == start.groupId) { "Mismatched group management snapshot" }
                onSnapshot(snapshot)
                mutable.value = mutable.value.copy(snapshot = snapshot, loading = false)
            } catch (failure: Exception) {
                if (failure is CancellationException) {
                    if (active() && ticket == request) mutable.value = mutable.value.copy(blocked = true,
                        error = "群详情读取已中断，请刷新核对。")
                    throw failure
                }
                if (active() && ticket == request) fail(failure, read = true)
            } finally {
                if (active() && ticket == request) mutable.value = mutable.value.copy(loading = false)
            }
        }
    }

    fun submit(receipt: String, exit: Boolean = false, action: suspend (String) -> Unit) {
        val start = owner ?: return
        if (!start.same(context()) || !mutable.value.ready || writing(start)) return
        val active = callbackGuard()
        pending.add(start)
        request++
        reader?.cancel()
        mutable.value = mutable.value.copy(writing = true, error = null, receipt = null)
        scope.launch {
            var succeeded = false
            try {
                if (!active()) return@launch
                action(start.groupId)
                succeeded = true
                if (!active()) return@launch
                mutable.value = mutable.value.copy(receipt = receipt)
                if (exit) {
                    close()
                    onExit(start.groupId)
                }
            } catch (failure: Exception) {
                if (failure is CancellationException) {
                    if (active()) mutable.value = mutable.value.copy(blocked = true, error = "操作回执尚未确认，请刷新核对。")
                    throw failure
                }
                if (active()) fail(failure, read = false)
            } finally {
                pending.removeAll { it === start }
                if (start.same(owner) && start.same(context())) {
                    mutable.value = mutable.value.copy(writing = writing(start))
                    // A re-opened visit reads current state; it never inherits an old write receipt.
                    if ((!active() || succeeded) && !writing(start)) refresh()
                }
            }
        }
    }

    private fun fail(failure: Exception, read: Boolean) {
        if (failure is ApiException && failure.status == 401) {
            close()
            onExpired(failure)
            return
        }
        val denied = failure is ApiException && failure.status in setOf(403, 404)
        val invalid = failure is ApiException && failure.status == 400
        if (denied || read) onUnavailable()
        mutable.value = mutable.value.copy(
            snapshot = if (denied || read) null else mutable.value.snapshot,
            blocked = read || !invalid,
            error = when {
                denied -> "当前群详情或操作已不可访问，请刷新核对权限。"
                read && mutable.value.receipt != null -> "操作已成功，但最新群状态暂未读到；请刷新，勿重复提交。"
                read -> "群详情暂时无法加载，请重试。"
                invalid -> "提交内容不符合要求，请检查后重试。"
                failure is ApiException && failure.status == 409 -> "群状态已变化，请刷新后核对。"
                else -> "未能确认操作结果，请刷新核对后再决定是否重试。"
            },
        )
    }
}
