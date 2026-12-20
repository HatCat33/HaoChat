package com.haochat.mobile.notification

import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.AppNotification
import com.haochat.mobile.model.Session
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.time.Instant

internal class NotificationInbox(
    private val state: MutableStateFlow<MainUiState>,
    private val scope: CoroutineScope,
    private val fetch: suspend () -> List<AppNotification>,
    private val mark: suspend (String?) -> Unit,
    private val withdraw: (Session, String?) -> Unit,
    private val route: suspend (AppNotification, () -> Boolean) -> Unit,
    private val failure: (Throwable) -> Unit,
) {
    private var request = 0L
    private var visit = 0L
    private var pending: String? = null

    fun open(target: String? = null) {
        if (state.value.session == null) return
        visit++
        pending = target
        state.value = state.value.copy(notificationsOpen = true, notifications = emptyList())
        refresh()
    }

    fun close() {
        visit++
        pending = null
        state.value = state.value.copy(notificationsOpen = false)
    }

    fun invalidate() {
        request++
        state.value = state.value.copy(inboxLoading = false)
    }

    fun reset() {
        visit++
        pending = null
        invalidate()
    }

    fun refresh() {
        val account = state.value.session ?: return
        val token = ++request
        fun current() = token == request && state.value.session === account
        state.value = state.value.copy(inboxLoading = true, inboxFailed = false, inboxRevision = token)
        scope.launch {
            try {
                val items = fetch()
                if (!current()) return@launch
                state.value = state.value.copy(notifications = items, inboxLoading = false)
                consumeTarget()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (current()) {
                    state.value = state.value.copy(notifications = emptyList(), inboxLoading = false, inboxFailed = true)
                    failure(e)
                }
            }
        }
    }

    private fun consumeTarget() {
        val id = pending ?: return
        if (!ready()) return
        pending = null
        val item = state.value.notifications.singleOrNull { it.id == id }
        if (item != null) select(item)
        else state.value = state.value.copy(notice = "该通知不在最近 100 条内或已不可见")
    }

    private fun ready() = with(state.value) {
        notificationsOpen && !inboxLoading && !inboxFailed && !inboxWriting
    }

    fun select(item: AppNotification) {
        if (!ready() || state.value.notifications.singleOrNull { it.id == item.id } != item) return
        submit(item)
    }

    fun readAll(revision: Long) {
        if (!ready() || revision != state.value.inboxRevision || state.value.notifications.none { it.readAt == null }) return
        submit(null)
    }

    private fun submit(item: AppNotification?) {
        val account = state.value.session ?: return
        val ticket = visit
        fun active() = state.value.session === account && visit == ticket && state.value.notificationsOpen
        state.value = state.value.copy(inboxWriting = true)
        scope.launch {
            try {
                if (item?.readAt == null) {
                    mark(item?.id)
                    if (state.value.session !== account) return@launch
                    val time = Instant.now().toString()
                    val updated = state.value.notifications.map {
                        if ((item == null || it.id == item.id) && it.readAt == null) it.copy(readAt = time) else it
                    }
                    state.value = state.value.copy(notifications = updated)
                    val refreshNeeded = item == null || state.value.inboxLoading || visit != ticket
                    if (refreshNeeded) refresh()
                    try {
                        withdraw(account, item?.id)
                    } catch (_: RuntimeException) {
                        state.value = state.value.copy(notice = "已标记，系统提醒将在下次同步时更新")
                    }
                }
                if (!active() || item == null || state.value.inboxFailed) return@launch
                val latest = state.value.notifications.singleOrNull { it.id == item.id } ?: return@launch
                if (latest.resourceType == item.resourceType && latest.resourceId == item.resourceId) {
                    route(latest, ::active)
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (active()) failure(e)
            } finally {
                if (state.value.session === account) {
                    state.value = state.value.copy(inboxWriting = false)
                    consumeTarget()
                }
            }
        }
    }
}
