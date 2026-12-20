package com.haochat.mobile.messaging

import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.Session

internal class TimelineVisit private constructor(
    private val account: Session,
    val key: ChatKey,
    private val visit: Long,
) {
    fun current(state: MainUiState) = state.session === account && state.timelineVisit == visit && key.matches(state)

    companion object {
        fun capture(state: MainUiState): TimelineVisit? {
            val account = state.session ?: return null
            val chat = state.selectedChat ?: return null
            return TimelineVisit(account, ChatKey(chat.id, chat.group), state.timelineVisit)
        }

        fun recovery(state: MainUiState): TimelineVisit? {
            if (state.restoringSession || state.catchUpRunning || state.historyLoading ||
                !(state.offlineMessages || state.catchUpPending)) return null
            return capture(state)
        }
    }
}
