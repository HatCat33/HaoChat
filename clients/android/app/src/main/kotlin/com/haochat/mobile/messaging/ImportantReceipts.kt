package com.haochat.mobile.messaging

import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.ApiException
import com.haochat.mobile.model.ChatMessage
import com.haochat.mobile.model.MessageConfirmation
import com.haochat.mobile.network.section
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow

internal fun MessageConfirmation.matches(id: String) =
    messageId == id && requiredCount >= 0 && confirmedCount in 0..requiredCount

internal fun MainUiState.needsConfirmation(id: String): Boolean {
    val user = session?.userId ?: return false
    val chat = selectedChat ?: return false
    return messageConfirmations[id]?.confirmedByMe != true && messages.any {
        it.id == id && it.conversationId == chat.id && it.important && it.recalledAt == null && it.senderUserId != user
    }
}

internal class ImportantReceipts(
    private val state: MutableStateFlow<MainUiState>,
    private val read: suspend (String, String, Boolean) -> MessageConfirmation,
    private val revision: (ChatKey) -> Long,
    private val expired: (Throwable) -> Unit,
) {
    private var manual = 0L

    suspend fun refresh(message: ChatMessage): Boolean {
        val visit = TimelineVisit.capture(state.value) ?: return false
        val key = visit.key
        val version = revision(key)
        fun current() = visit.current(state.value) && version == revision(key) &&
            message.important && message.recalledAt == null && message.conversationId == key.id &&
            state.value.messages.any { it == message }
        if (!current()) return false
        val ticket = ++manual
        return try {
            val reply = read(key.id, message.id, key.group)
            if (ticket != manual || !current() || !reply.matches(message.id)) return false
            val previous = state.value.messageConfirmations
            if (previous[message.id]?.confirmedByMe == true && !reply.confirmedByMe) return false
            state.value = state.value.copy(messageConfirmations = previous + (message.id to reply))
            true
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (e is ApiException && e.status == 401 && current() && ticket == manual) expired(e)
            false
        }
    }

    suspend fun missing(key: ChatKey, messages: List<ChatMessage>) {
        val visit = TimelineVisit.capture(state.value)?.takeIf { it.key == key } ?: return
        val version = revision(key)
        fun current() = visit.current(state.value) && revision(key) == version
        val known = state.value.messageConfirmations
        val ids = messages.asSequence().filter {
            it.important && it.recalledAt == null && it.conversationId == key.id && it.id !in known
        }.map { it.id }.distinct().toList()
        for (batch in ids.chunked(4)) {
            if (!current()) return
            val results = coroutineScope {
                batch.map { id ->
                    async { section { read(key.id, id, key.group) }.getOrNull()?.takeIf { it.matches(id) } }
                }.awaitAll().filterNotNull()
            }
            if (!current()) return
            val now = state.value
            val updates = results.filter { row ->
                row.messageId !in now.messageConfirmations && now.messages.any {
                    it.id == row.messageId && it.important && it.recalledAt == null && it.conversationId == key.id
                }
            }
            if (updates.isNotEmpty()) state.value = now.copy(
                messageConfirmations = now.messageConfirmations + updates.associateBy { it.messageId })
        }
    }
}
