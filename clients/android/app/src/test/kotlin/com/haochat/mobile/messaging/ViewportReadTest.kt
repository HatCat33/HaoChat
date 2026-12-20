package com.haochat.mobile.messaging

import com.haochat.mobile.MainUiState
import com.haochat.mobile.SelectedChat
import com.haochat.mobile.model.ChatMessage
import com.haochat.mobile.model.Session
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Test
import kotlin.test.*

class ViewportReadTest {
    private fun message(n: Long) = ChatMessage("m$n", "peer", "author", n, "测试", "TEXT", "now", null)
    private val key = ChatKey("peer", false)
    private val state = MainUiState(restoringSession = false, session = Session("tenant", "me", "本人", "MEMBER", "", "", "", ""),
        selectedChat = SelectedChat("peer", "单聊", false, ""), messages = listOf(message(1), message(2)),
        syncedSequence = 2L, timelineVisit = 5L)
    private val edge = TimelineEdge("m2", 0, 80, 0, 450, false, false)

    @Test fun synchronizingWhileReadingHistoryDoesNotReportTheNewTail() {
        val oldEdge = edge.copy(messageId = "m1", away = true)
        assertTrue(key.readable(state))
        assertEquals(2L, state.syncedSequence)
        assertNull(state.readTarget(oldEdge))
        assertNull(state.readTarget(edge.copy(away = true)))
        assertNull(state.readTarget(edge.copy(messageId = "m1")))
        assertEquals(2L, state.readTarget(edge)?.sequence)
    }

    @Test fun clippingEmptyLayoutsAndMovingListDoNotCount() {
        for (hidden in listOf(edge.copy(moving = true), edge.copy(size = 0), edge.copy(end = 0),
            edge.copy(offset = 449), edge.copy(offset = -79), edge.copy(offset = 500), edge.copy(size = -1))) {
            assertNull(state.readTarget(hidden))
        }
        assertNotNull(state.readTarget(edge.copy(size = 920)))
        assertNull(state.readTarget(null))
        assertNull(state.readTarget(edge.copy(size = 920, end = 1)))
    }

    @Test fun cursorIsNeverInferredFromLocalDeliveryOrAnUnrelatedRow() {
        assertNull(state.copy(syncedSequence = 0L).readTarget(edge))
        assertNull(state.copy(syncedSequence = 1L).readTarget(edge))
        assertNull(state.copy(syncedSequence = 3L).readTarget(edge))
        assertNull(state.copy(messages = listOf(message(2).copy(conversationId = "another"))).readTarget(edge))
        assertNull(state.copy(offlineMessages = true).readTarget(edge))
        assertNull(state.copy(groupInfoOpen = true).readTarget(edge))
        assertNull(state.copy(messageDiscoveryOpen = true).readTarget(edge))
        assertNull(state.copy(messages = emptyList()).readTarget(edge))
    }

    @Test fun accountVisitAndTypeAreCheckedAtDispatch() {
        val target = assertNotNull(state.readTarget(edge))
        assertTrue(target.current(state))
        assertFalse(target.current(state.copy(session = state.session!!.copy())))
        assertFalse(target.current(state.copy(timelineVisit = 6L)))
        assertFalse(target.current(state.copy(selectedChat = state.selectedChat!!.copy(group = true))))
        assertFalse(target.current(state.copy(messages = listOf(message(3)), syncedSequence = 3)))
        assertFalse(target.current(state.copy(approvalsOpen = true)))
        assertTrue(target.current(state.copy(selectedChat = state.selectedChat!!.copy(draft = "a"))))
    }

    @Test fun completionRequiresSameVisitAndSuccessIsIdempotent() = runBlocking {
        val target = assertNotNull(state.readTarget(edge))
        val sent = mutableListOf<Long>()
        val receipts = ViewportReceipts()
        assertFalse(receipts.send(target, { false }) { _, n -> sent += n })
        var active = true
        assertFalse(receipts.send(target, { active }) { _, _ -> active = false })
        active = true
        repeat(2) { assertTrue(receipts.send(target, { active }) { _, n -> sent += n }) }
        assertEquals(listOf(2L), sent)
        val next = state.copy(timelineVisit = 6L, selectedChat = state.selectedChat!!.copy(group = true))
        assertTrue(receipts.send(assertNotNull(next.readTarget(edge)), { true }) { group, n ->
            assertTrue(group.group)
            sent += n
        })
        assertEquals(listOf(2L, 2L), sent)
    }

    @Test fun failuresAndCancellationDoNotConsumeTheRetry() = runBlocking {
        val target = assertNotNull(state.readTarget(edge))
        val receipts = ViewportReceipts()
        var attempts = 0
        assertFailsWith<java.io.IOException> {
            receipts.send(target, { true }) { _, _ -> attempts++; throw java.io.IOException() }
        }
        assertFailsWith<CancellationException> {
            receipts.send(target, { true }) { _, _ -> attempts++; throw CancellationException() }
        }
        assertTrue(receipts.send(target, { true }) { _, _ -> attempts++ })
        assertEquals(3, attempts)
    }

    @Test fun countsOnlyNewIncomingMessagesAndIgnoresHistoryEditsRetractionsAndSequenceGaps() {
        val messages = listOf(message(1), message(2).copy(editedAt = "later"), message(9).copy(senderUserId = "me"),
            message(10).copy(recalledAt = "later"), message(13))
        assertEquals(1, newIncomingCount(messages, "me", 2))
        assertEquals(0, newIncomingCount(messages, "me", null))
        assertEquals(0, newIncomingCount(messages, "me", 13))
        assertEquals(0, newIncomingCount(messages, null, 2))
    }
}
