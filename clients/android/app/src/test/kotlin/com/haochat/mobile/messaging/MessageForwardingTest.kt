package com.haochat.mobile.messaging

import com.haochat.mobile.MainUiState
import com.haochat.mobile.SelectedChat
import com.haochat.mobile.model.*
import com.haochat.mobile.ui.destinationLabel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import kotlin.test.*

class MessageForwardingTest {
    private val account = Session("tenant", "me", "", "MEMBER", "", "", "", "")
    private val target = Conversation("x", "peer", "合作方", 0, 0, null, null, false, false, "", "EXTERNAL", "甲公司")
    private val group = GroupConversation("x", "项目群", "ADMIN", 6, 0, 0, null, null, false, false, "")
    private val source = SelectedChat("d", "同事", false, "")
    private val a = ChatMessage("one", "d", "s", 1, "内容", "TEXT", "", null)
    private val b = a.copy(id = "two", sequence = 2)
    private val state = MutableStateFlow(MainUiState(session = account, selectedChat = source, timelineVisit = 7,
        conversations = listOf(target), groups = listOf(group), messages = listOf(a, b)))
    private val request = ForwardRequest(state.value, listOf(b, a), target.recipient())
    private val reply = CompletableDeferred<MessageForwardResult>()
    private val ids = mutableListOf<String>()
    private var completed = 0
    private var fail = false
    private val errors = mutableListOf<Throwable>()
    private val controller = MessageForwarding(state, CoroutineScope(Dispatchers.Unconfined), {
        ids += it.clientId
        if (fail) throw java.io.IOException()
        reply.await()
    }, { _, _ -> }, { errors.add(it) })

    @Test fun destinationDistinguishesPeerAndGroupAndFlagsExternalIdentity() {
        assertTrue(target.recipient().external)
        assertEquals("外部 · 甲公司", target.recipient().destinationLabel())
        assertTrue(target.copy(peerMemberType = "VISITOR").recipient().external)
        assertFalse(target.copy(peerBlocked = true).recipient().available)
        assertFalse(target.copy(peerMemberType = "UNKNOWN").recipient().available)
        assertNotEquals(target.recipient().key, group.recipient().key)
        assertFalse(request.valid(state.value.copy(conversations = emptyList())))
    }

    @Test fun orderedImmutableSelectionRejectsAnyChange() {
        assertEquals(listOf(a, b), request.items)
        assertTrue(request.valid(state.value))
        for (messages in listOf(listOf(a), listOf(a, b.copy(recalledAt = "now")), listOf(a.copy(content = "新"), b))) {
            assertFalse(request.valid(state.value.copy(messages = messages)))
        }
        assertFalse(request.valid(state.value.copy(conversations = listOf(target.copy(peerBlocked = true)))))
        assertFalse(request.valid(state.value.copy(conversations = listOf(target.copy(peerExternalOrganization = "乙")))))
        assertFalse(request.valid(state.value.copy(timelineVisit = 8)))
        assertFalse(request.valid(state.value.copy(session = account.copy())))
    }

    @Test fun rejectsDuplicateEmptyAndOversizedSourceSets() {
        for (rows in listOf(emptyList(), listOf(a, a), List(51) { a.copy(id = "$it") })) {
            val now = state.value.copy(messages = rows)
            assertFalse(ForwardRequest(now, rows, group.recipient()).valid(now))
        }
    }

    @Test fun failureKeepsConfirmationAndRetryKeyAndSuccessRunsOnlyOnce() {
        fail = true
        controller.submit(request) { completed++ }
        assertEquals(1, errors.size)
        assertEquals(0, completed)
        assertFalse(state.value.forwardSending)
        fail = false
        repeat(2) { controller.submit(request) { completed++ } }
        reply.complete(MessageForwardResult("m", 2, "MERGED"))
        assertEquals(listOf(request.clientId, request.clientId), ids)
        assertEquals(1, completed)
        assertFalse(request.valid(state.value))
    }

    @Test fun lateReplyDoesNotCloseNewPage() {
        controller.submit(request) { completed++ }
        state.value = state.value.copy(timelineVisit = 8)
        reply.complete(MessageForwardResult("m", 2, "MERGED"))
        assertEquals(0, completed)
        assertNull(state.value.notice)
    }

    @Test fun mismatchedModeIsNotSuccess() {
        controller.submit(request) { completed++ }
        reply.complete(MessageForwardResult("m", 1, "SINGLE"))
        assertEquals(0, completed)
        assertEquals(1, errors.size)
    }

    @Test fun staleTargetCannotSubmit() {
        state.value = state.value.copy(conversations = emptyList())
        controller.submit(request) { completed++ }
        assertTrue(ids.isEmpty())
        assertNotNull(state.value.error)
    }
}
