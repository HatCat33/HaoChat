package com.haochat.mobile.messaging

import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.ChatMessage
import com.haochat.mobile.model.Conversation
import com.haochat.mobile.model.GroupConversation
import com.haochat.mobile.model.MessageForwardResult
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

internal data class ForwardRecipient(
    val key: ChatKey,
    val title: String,
    val kind: String,
    val peer: String? = null,
    val organization: String? = null,
    val members: Int? = null,
    val blocked: Boolean = false,
) {
    val external get() = kind == "EXTERNAL" || kind == "VISITOR"
    val available get() = !blocked && if (key.group) kind == "GROUP" else kind == "INTERNAL" || external
}

internal fun Conversation.recipient() = ForwardRecipient(
    ChatKey(id, false), title, peerMemberType, peerUserId, peerExternalOrganization, blocked = peerBlocked,
)

internal fun GroupConversation.recipient() = ForwardRecipient(ChatKey(id, true), title, "GROUP", members = memberCount)

/** Confirmation is bound to an immutable source set, account, visit and destination. */
internal class ForwardRequest(owner: MainUiState, messages: List<ChatMessage>, val target: ForwardRecipient) {
    private val account = owner.session
    private val visit = owner.timelineVisit
    val source = requireNotNull(owner.selectedChat).let { ChatKey(it.id, it.group) }
    val items = messages.sortedBy { it.sequence }
    val clientId = UUID.randomUUID().toString()
    val mode get() = if (items.size == 1) "SINGLE" else "MERGED"
    var sent = false
        private set

    fun belongsTo(state: MainUiState) = account != null && state.session === account &&
        visit == state.timelineVisit && source.matches(state)

    fun valid(state: MainUiState): Boolean {
        if (sent || !belongsTo(state) || !target.available || items.size !in 1..50) return false
        if (items.distinctBy { it.id }.size != items.size) return false
        val current = state.messages.associateBy { it.id }
        if (items.any { it.recalledAt != null || it.conversationId != source.id || current[it.id] != it }) return false
        return if (target.key.group) state.groups.any { it.id == target.key.id && it.recipient() == target }
        else state.conversations.any { it.id == target.key.id && it.recipient() == target }
    }

    fun accept(result: MessageForwardResult) {
        check(result.messageId.isNotBlank() && result.sourceCount == items.size && result.mode == mode) {
            "未能确认转发结果，请先核对目标会话"
        }
        sent = true
    }
}

internal class MessageForwarding(
    private val state: MutableStateFlow<MainUiState>,
    private val scope: CoroutineScope,
    private val send: suspend (ForwardRequest) -> MessageForwardResult,
    private val refresh: suspend (ChatKey, Boolean) -> Unit,
    private val failure: (Throwable) -> Unit,
) {
    fun submit(request: ForwardRequest, done: () -> Unit) {
        if (state.value.forwardSending || !request.belongsTo(state.value)) return
        if (!request.valid(state.value)) {
            state.value = state.value.copy(error = "消息或目标已变化，请重新选择")
            return
        }
        val account = state.value.session
        state.value = state.value.copy(forwardSending = true, error = null)
        scope.launch {
            try {
                if (!request.valid(state.value)) return@launch
                val result = send(request)
                if (!request.belongsTo(state.value)) return@launch
                request.accept(result)
                state.value = state.value.copy(notice = if (request.items.size == 1) "消息已转发"
                    else "已合并转发 ${request.items.size} 条消息")
                done()
                refresh(request.target.key, request.source == request.target.key)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (request.belongsTo(state.value)) failure(e)
            } finally {
                if (state.value.session === account) state.value = state.value.copy(forwardSending = false)
            }
        }
    }
}
