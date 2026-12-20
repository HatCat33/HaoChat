package com.haochat.mobile.media

import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.ApiException
import com.haochat.mobile.model.Conversation
import com.haochat.mobile.model.RtcCallHistory
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

internal enum class CallFilter(val label: String) { ALL("全部"), MISSED("未接"), IN("呼入"), OUT("呼出") }

internal fun RtcCallHistory.peer(self: String): String? = when {
    self.isBlank() || initiatorUserId == calleeUserId -> null
    initiatorUserId == self -> calleeUserId.takeIf { it.isNotBlank() }
    calleeUserId == self -> initiatorUserId.takeIf { it.isNotBlank() }
    else -> null
}

internal fun RtcCallHistory.missed(self: String) =
    calleeUserId == self && state == "TIMED_OUT" && connectedAt == null

internal fun RtcCallHistory.durationLabel(): String? {
    val start = connectedAt ?: return null
    val end = endedAt ?: return null
    val duration = runCatching { Duration.between(Instant.parse(start), Instant.parse(end)) }.getOrNull() ?: return null
    if (duration.isNegative) return null
    return "${duration.toMinutes()} 分 ${duration.seconds % 60} 秒"
}

internal fun MainUiState.historyChat(record: RtcCallHistory): Conversation? {
    val other = record.peer(session?.userId ?: return null) ?: return null
    return conversations.singleOrNull { it.id == record.conversationId && it.peerUserId == other }
}

internal fun MainUiState.callRecords(filter: CallFilter, query: String): List<RtcCallHistory> {
    val user = session?.userId ?: return emptyList()
    val term = query.trim()
    return rtcHistory.filter { record ->
        record.peer(user) != null && (term.isEmpty() || historyChat(record)?.title?.contains(term, true) == true) &&
            when (filter) {
                CallFilter.ALL -> true
                CallFilter.IN -> record.calleeUserId == user
                CallFilter.OUT -> record.initiatorUserId == user
                CallFilter.MISSED -> record.missed(user)
            }
    }
}

internal class CallHistoryController(
    private val state: MutableStateFlow<MainUiState>,
    private val scope: CoroutineScope,
    private val read: suspend () -> List<RtcCallHistory>,
    private val expired: (Throwable) -> Unit,
) {
    private var ticket = 0L
    private var reader: Job? = null

    fun close() {
        ticket++
        reader?.cancel()
        state.value = state.value.copy(rtcHistoryOpen = false, rtcHistoryError = null,
            rtcHistory = emptyList(), rtcHistoryLoading = false)
    }

    fun open() {
        if (state.value.session == null) return
        state.value = state.value.copy(rtcHistoryOpen = true)
        refresh()
    }

    fun refresh() {
        if (!state.value.rtcHistoryOpen) return
        val account = state.value.session ?: return
        val request = ++ticket
        fun current() = ticket == request && state.value.rtcHistoryOpen && state.value.session === account
        reader?.cancel()
        state.value = state.value.copy(rtcHistoryLoading = true, rtcHistoryError = null, rtcHistory = emptyList())
        reader = scope.launch {
            try {
                val items = read().filter { it.id.isNotBlank() && it.peer(account.userId) != null }.distinctBy { it.id }
                if (current()) state.value = state.value.copy(rtcHistory = items)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                if (!current()) return@launch
                if (error is ApiException && error.status == 401) return@launch expired(error)
                state.value = state.value.copy(rtcHistoryError = if (error is java.io.IOException)
                    "离线时无法更新通话记录" else "通话记录读取失败，请核对权限或重试")
            } finally {
                if (current()) state.value = state.value.copy(rtcHistoryLoading = false)
            }
        }
    }
}
