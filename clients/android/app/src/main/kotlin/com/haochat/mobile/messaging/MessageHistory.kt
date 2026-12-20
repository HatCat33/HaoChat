package com.haochat.mobile.messaging

import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.ApiException
import com.haochat.mobile.model.ChatMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** A read-only window must never share the inbox cursor, read acknowledgement or offline cache. */
data class MessageHistory(
    val chatId: String,
    val group: Boolean,
    val anchor: String,
    val title: String,
    val items: List<ChatMessage> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
    val hasNewMessages: Boolean = false,
    val origin: String = anchor,
    // Keep only source IDs. Returning must recheck access and recall state on the server.
    internal val referenceSources: List<String> = emptyList(),
) {
    fun accepts(page: List<ChatMessage>): Boolean = page.size in 1..61 &&
        page.all { it.conversationId == chatId && it.sequence > 0 } &&
        page.count { it.id == anchor } == 1 && page.distinctBy { it.id }.size == page.size &&
        page.zipWithNext().all { (a, b) -> a.sequence < b.sequence }

    internal fun reference(source: ChatMessage): MessageHistory? {
        if (loading || error != null || source.recalledAt != null || source.conversationId != chatId ||
            items.singleOrNull { it.id == source.id } !== source) return null
        val target = source.replyToMessageId?.takeIf { it.isNotBlank() && it != source.id && it != anchor }
            ?: return null
        return copy(anchor = target, items = emptyList(), loading = true, error = null,
            referenceSources = (referenceSources + source.id).takeLast(16))
    }

    internal fun adjacent(direction: HistoryStep): MessageHistory? {
        if (loading) return null
        val next = when (direction) {
            HistoryStep.SOURCE -> referenceSources.lastOrNull()
            HistoryStep.ORIGIN -> origin
            HistoryStep.EARLIER -> items.firstOrNull()?.takeIf {
                it.sequence > 1 && items.indexOfFirst { row -> row.id == anchor } >= 30
            }?.id
            HistoryStep.LATER -> items.lastOrNull()?.takeIf { items.size == 61 }?.id
        } ?: return null
        if (next == anchor && direction != HistoryStep.SOURCE) return null
        val sources = when (direction) {
            HistoryStep.SOURCE -> referenceSources.dropLast(1)
            HistoryStep.ORIGIN -> emptyList()
            else -> referenceSources
        }
        return copy(anchor = next, items = emptyList(), loading = true, error = null, referenceSources = sources)
    }
}

internal enum class HistoryStep { EARLIER, ORIGIN, LATER, SOURCE }

internal class HistoryController(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<MainUiState>,
    private val fetch: suspend (String, Boolean, String) -> List<ChatMessage>,
    private val expired: (Throwable) -> Unit,
) {
    private var request = 0L
    private var pending: Job? = null

    fun reference(source: ChatMessage) {
        state.value.history?.reference(source)?.let(::show)
    }

    fun step(direction: HistoryStep) {
        state.value.history?.adjacent(direction)?.let(::show)
    }

    fun show(target: MessageHistory) {
        val account = state.value.session ?: return
        val ticket = ++request
        pending?.cancel()
        state.value = state.value.copy(history = target.copy(items = emptyList(), loading = true, error = null))
        fun active() = request == ticket && state.value.session === account
        pending = scope.launch {
            try {
                val items = fetch(target.chatId, target.group, target.anchor)
                if (!active()) return@launch
                check(target.accepts(items))
                val current = state.value.history ?: return@launch
                state.value = state.value.copy(history = current.copy(items = items.map { it.redactedIfRecalled() }, loading = false))
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                if (!active()) return@launch
                if (failure is ApiException && failure.status == 401) return@launch expired(failure)
                val message = when {
                    failure is ApiException && failure.status in setOf(403, 404) -> "原消息已清理或当前不可见"
                    failure is java.io.IOException -> "网络不可用，请恢复连接后重试"
                    else -> "暂时无法定位原消息"
                }
                val current = state.value.history ?: return@launch
                state.value = state.value.copy(history = current.copy(items = emptyList(), loading = false, error = message))
            }
        }
    }

    fun close() {
        request++
        pending?.cancel()
        pending = null
        state.value = state.value.copy(history = null)
    }
}
