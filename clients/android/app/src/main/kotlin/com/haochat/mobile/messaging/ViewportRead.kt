package com.haochat.mobile.messaging

import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.ChatMessage
import com.haochat.mobile.model.Session
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Coordinates use the list's pixel space, including its leading content padding. */
internal data class TimelineEdge(
    val messageId: String,
    val offset: Int,
    val size: Int,
    val start: Int,
    val end: Int,
    val away: Boolean,
    val moving: Boolean,
) {
    fun readable(): Boolean {
        if (away || moving || size <= 0 || end <= start) return false
        val visible = minOf(offset.toLong() + size, end.toLong()) - maxOf(offset, start)
        // A long message may be larger than the window. Do not acknowledge a one-pixel sliver.
        return visible >= minOf(size, 48) && visible * 2 >= minOf(size.toLong(), end.toLong() - start)
    }
}

/** Scoped to one screen visit. No content, account identifier or credential in toString. */
internal class ViewportRead(
    private val account: Session, private val visit: Long,
    val chat: ChatKey, val sequence: Long, private val id: String,
) {
    fun current(state: MainUiState) = state.session === account && state.timelineVisit == visit &&
        chat.readable(state) && state.syncedSequence == sequence && state.messages.lastOrNull()?.let {
            it.id == id && it.sequence == sequence && it.conversationId == chat.id
        } == true

    fun covers(next: ViewportRead) = account === next.account && visit == next.visit &&
        chat == next.chat && sequence >= next.sequence
}

internal fun MainUiState.readTarget(edge: TimelineEdge?): ViewportRead? {
    val account = session ?: return null
    val selected = selectedChat ?: return null
    val last = messages.lastOrNull() ?: return null
    if (edge == null || !edge.readable() || last.id != edge.messageId || syncedSequence <= 0) return null
    return ViewportRead(account, timelineVisit, ChatKey(selected.id, selected.group), syncedSequence, last.id)
        .takeIf { it.current(this) }
}

/** A receipt never participates in offline snapshot recovery or message delivery retries. */
internal class ViewportReceipts {
    private val mutex = Mutex()
    private var acknowledged: ViewportRead? = null

    fun clear() { acknowledged = null }

    suspend fun send(target: ViewportRead, active: () -> Boolean, mark: suspend (ChatKey, Long) -> Unit): Boolean =
        mutex.withLock {
            if (!active()) return@withLock false
            if (acknowledged?.covers(target) == true) return@withLock true
            mark(target.chat, target.sequence)
            if (!active()) return@withLock false
            acknowledged = target
            true
        }
}

internal fun newIncomingCount(messages: List<ChatMessage>, userId: String?, seenThrough: Long?): Int {
    if (seenThrough == null || userId == null) return 0
    return messages.asReversed().asSequence().takeWhile { it.sequence > seenThrough }
        .count { it.senderUserId != userId && it.recalledAt == null }
}
