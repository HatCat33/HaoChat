package com.haochat.mobile.messaging

import com.haochat.mobile.HomeSection
import com.haochat.mobile.SelectedChat
import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import kotlin.test.*

class ChatMediaSenderTest {
    private val session = Session("tenant", "me", "", "MEMBER", "", "", "", "")
    private val chat = SelectedChat("direct", "同事", false, "", "INTERNAL", null, false)
    private val state = MutableStateFlow(MainUiState(session = session, selectedChat = chat,
        section = HomeSection.MESSAGES, timelineVisit = 7))
    private val upload = CompletableDeferred<SecureFile>()
    private val sent = CompletableDeferred<ChatMessage>()
    private var uploads = 0
    private var sends = 0
    private val keys = mutableListOf<String>()
    private var loseResponse = false
    private val errors = mutableListOf<Throwable>()
    private val sender = ChatMediaSender(state, CoroutineScope(Dispatchers.Unconfined),
        { _, _, _ -> uploads++; upload.await() }, { _, _, _, key ->
            keys += key
            sends++
            if (loseResponse) throw java.io.IOException()
            sent.await()
        }, { _, _, _ -> }, { errors.add(it) })

    private fun request() = ChatMediaRequest(state.value, "a.pdf", "application/pdf", byteArrayOf(1))

    @Test fun retryReusesUploadAndMessageKey() {
        val request = request()
        sender.submit(request) {}
        assertEquals(1, uploads)
        loseResponse = true
        upload.complete(SecureFile("f", "a.pdf", "application/pdf", 1, false, emptySet()))
        assertEquals(1, errors.size)
        loseResponse = false
        sender.submit(request) {}
        sent.complete(ChatMessage("m", "direct", "peer", 1, "", "FILE", "", null, "f"))
        assertEquals(listOf(request.clientId, request.clientId), keys)
        sender.submit(request) {}
        assertEquals(1, uploads)
        assertEquals(2, sends)
    }

    @Test fun visitAndAccountAreCheckedEvenForSameConversation() {
        val selection = request()
        assertTrue(selection.current(state.value))
        assertFalse(selection.current(state.value.copy(timelineVisit = 8)))
        assertFalse(selection.current(state.value.copy(session = session.copy())))
        assertFalse(selection.current(state.value.copy(selectedChat = chat.copy(group = true))))
        assertFalse(selection.current(state.value.copy(selectedChat = chat.copy(peerBlocked = true))))
    }

    @Test fun switchedChatRejectsLateUpload() {
        val request = request()
        sender.submit(request) {}
        state.value = state.value.copy(selectedChat = chat.copy(id = "other"))
        upload.complete(SecureFile("f", "a.pdf", "application/pdf", 1, false, emptySet()))
        assertEquals(0, sends)
        assertTrue(errors.isEmpty())
        assertFalse(state.value.mediaSending)
    }

    @Test fun blockedChatRejectsSelection() {
        state.value = state.value.copy(selectedChat = chat.copy(peerBlocked = true))
        sender.submit(request()) {}
        assertEquals(0, uploads)
    }

    @Test fun repeatedTapDoesNotDuplicateUpload() {
        state.value = state.value.copy(selectedChat = chat)
        val request = request()
        sender.submit(request) {}
        sender.submit(request) {}
        assertEquals(1, uploads)
        upload.complete(SecureFile("f", "a.pdf", "application/pdf", 1, false, emptySet()))
        sent.complete(ChatMessage("m", "direct", "peer", 1, "", "FILE", "", null, "f"))
        assertEquals(1, sends)
    }
}
