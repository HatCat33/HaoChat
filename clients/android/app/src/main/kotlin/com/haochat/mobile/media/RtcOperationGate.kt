package com.haochat.mobile.media

import com.haochat.mobile.RtcCallPhase
import com.haochat.mobile.RtcCallUiState
import com.haochat.mobile.model.RtcCall
import com.haochat.mobile.model.Session

/** Main-thread ownership for asynchronous signaling. A hangup supersedes a pending accept. */
internal class RtcOperationGate {
    private var pending: Operation? = null

    inner class Operation(val account: Session, val id: String?, val ending: Boolean) {
        fun owns(session: Session?, current: RtcCallUiState?): Boolean =
            pending === this && account === session && current?.call?.id == id &&
                current?.phase != RtcCallPhase.ENDED && current?.phase != RtcCallPhase.ERROR

        fun accepts(session: Session?, current: RtcCallUiState?, reply: RtcCall): Boolean =
            owns(session, current) && current != null && reply.id == id &&
                reply.conversationId == current.call.conversationId && reply.version >= current.call.version &&
                reply.initiatorUserId == current.call.initiatorUserId && reply.calleeUserId == current.call.calleeUserId &&
                reply.mediaKind == current.call.mediaKind

        fun finish() {
            if (pending === this) pending = null
        }
    }

    fun begin(session: Session?, id: String?, ending: Boolean = false): Operation? {
        if (session == null) return null
        val previous = pending
        if (previous != null && previous.account === session && previous.id == id &&
            (!ending || previous.ending)) return null
        return Operation(session, id, ending).also { pending = it }
    }

    fun invalidate() { pending = null }
}
