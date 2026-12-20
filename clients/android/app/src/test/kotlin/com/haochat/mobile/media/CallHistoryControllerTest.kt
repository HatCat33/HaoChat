package com.haochat.mobile.media

import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import kotlin.test.*

class CallHistoryControllerTest {
    private val account = Session("t", "me", "name", "MEMBER", "", "", "", "")
    private val chat = Conversation("c", "peer", "项目经理", 1, 0, null, null, false, false, "")
    private val missed = RtcCallHistory("one", "c", "peer", "me", "TIMED_OUT", null, "now", null, null)
    private val outgoing = missed.copy(id = "two", initiatorUserId = "me", calleeUserId = "peer")
    private val other = missed.copy(id = "other", calleeUserId = "other")
    private val state = MainUiState(session = account, conversations = listOf(chat),
        rtcHistory = listOf(missed, outgoing, other, missed.copy(id = "3", state = "FAILED"),
            missed.copy(id = "4", state = "REJECTED")))

    @Test fun missedFilterExcludesRejectedFailedAndOutgoingCalls() {
        assertEquals(listOf(missed), state.callRecords(CallFilter.MISSED, ""))
        assertEquals(listOf(outgoing), state.callRecords(CallFilter.OUT, " 经理 "))
        assertEquals(3, state.callRecords(CallFilter.IN, "").size)
        assertEquals(4, state.callRecords(CallFilter.ALL, "").size)
        assertTrue(state.callRecords(CallFilter.ALL, "另一个").isEmpty())
    }

    @Test fun historyNeedsBothConversationAndPeerToMatch() {
        assertEquals(chat, state.historyChat(missed))
        assertNull(state.historyChat(missed.copy(initiatorUserId = "wrong")))
        assertNull(state.historyChat(other))
        assertNull(state.historyChat(outgoing.copy(conversationId = "different")))
        assertNull(state.copy(session = null).historyChat(missed))
    }

    @Test fun durationRequiresValidOrderedServerTimes() {
        val record = missed.copy(connectedAt = "2026-12-19T01:01:00Z", endedAt = "2026-12-19T01:02:13Z")
        assertEquals("1 分 13 秒", record.durationLabel())
        assertNull(record.copy(endedAt = null).durationLabel())
        assertNull(record.copy(endedAt = "bad").durationLabel())
        assertNull(record.copy(endedAt = "2026-12-19T01:00:00Z").durationLabel())
    }

    @Test fun delayedReadCannotWinAfterNewRead() = runBlocking {
        val current = MutableStateFlow(state)
        val pending = CompletableDeferred<List<RtcCallHistory>>()
        var first = true
        val controller = CallHistoryController(current, this, {
            if (first) { first = false; withContext(NonCancellable) { pending.await() } }
            else listOf(outgoing, other, outgoing)
        }, {})
        controller.open()
        yield()
        controller.refresh()
        yield()
        pending.complete(listOf(missed))
        yield()
        assertEquals(listOf(outgoing), current.value.rtcHistory)
        controller.close()
        assertTrue(current.value.rtcHistory.isEmpty())
        assertFalse(current.value.rtcHistoryOpen)
    }

    @Test fun changedSessionDropsResponse() = runBlocking {
        val current = MutableStateFlow(state)
        val controller = CallHistoryController(current, this, {
            current.value = MainUiState(session = account.copy(userId = "new"))
            listOf(missed)
        }, {})
        controller.open()
        yield()
        assertTrue(current.value.rtcHistory.isEmpty())
        assertFalse(current.value.rtcHistoryLoading)
    }
}
