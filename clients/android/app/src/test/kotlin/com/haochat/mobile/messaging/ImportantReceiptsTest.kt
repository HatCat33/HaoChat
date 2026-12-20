package com.haochat.mobile.messaging

import com.haochat.mobile.MainUiState
import com.haochat.mobile.SelectedChat
import com.haochat.mobile.model.ChatMessage
import com.haochat.mobile.model.MessageConfirmation
import com.haochat.mobile.model.Session
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import kotlin.test.*

class ImportantReceiptsTest {
    private val key = ChatKey("group", true)
    private val message = ChatMessage("m", key.id, "sender", 1, "text", "TEXT", "now", null, important = true)
    private val user = Session("tenant", "me", "", "MEMBER", "", "", "", "")
    private val state = MutableStateFlow(MainUiState(session = user,
        selectedChat = SelectedChat(key.id, "group", true, ""), messages = listOf(message)))
    private val yes = MessageConfirmation("m", 1, 3, true)
    private val no = MessageConfirmation("m", 0, 3, false)
    private var revision = 0L
    private val reads = mutableListOf<CompletableDeferred<MessageConfirmation>>()
    private val receipts = ImportantReceipts(state, { id, _, group ->
        assertEquals(key.id, id)
        assertTrue(group)
        CompletableDeferred<MessageConfirmation>().also { reads.add(it) }.await()
    }, { revision }, { throw it })
    private val scope = CoroutineScope(Dispatchers.Unconfined)

    @Test fun batchDoesNotUndoConfirmation() {
        scope.launch { receipts.missing(key, listOf(message)) }
        state.value = state.value.copy(messageConfirmations = mapOf("m" to yes))
        reads.single().complete(no)
        assertEquals(yes, state.value.messageConfirmations["m"])
        assertFalse(state.value.needsConfirmation("m"))
    }

    @Test fun newerRefreshWinsAndCurrentMemberCannotUnconfirm() {
        repeat(2) { scope.launch { receipts.refresh(message) } }
        reads.last().complete(yes)
        reads.first().complete(no)
        scope.launch { receipts.refresh(message) }
        reads.last().complete(no)
        assertEquals(yes, state.value.messageConfirmations["m"])
    }

    @Test fun recallRevisitRevisionAndSessionChangeRejectOldSnapshots() {
        scope.launch { receipts.refresh(message) }
        revision++
        reads.last().complete(yes)
        scope.launch { receipts.refresh(message) }
        state.value = state.value.copy(timelineVisit = 10)
        reads.last().complete(yes)
        scope.launch { receipts.refresh(message) }
        state.value = state.value.copy(session = user.copy(userId = "new"))
        reads.last().complete(yes)
        scope.launch { receipts.refresh(message) }
        state.value = state.value.copy(messages = listOf(message.copy(recalledAt = "then")))
        reads.last().complete(yes)
        assertTrue(state.value.messageConfirmations.isEmpty())
    }

    @Test fun invalidRepliesDoNotChangeLocalState() {
        for (invalid in listOf(no.copy(messageId = "wrong"), no.copy(confirmedCount = -1),
            no.copy(confirmedCount = 4), no.copy(requiredCount = -1))) {
            scope.launch { receipts.refresh(message) }
            reads.last().complete(invalid)
        }
        scope.launch { receipts.refresh(message) }
        reads.last().completeExceptionally(java.io.IOException())
        assertTrue(state.value.messageConfirmations.isEmpty())
    }

    @Test fun confirmRequiresLiveImportantRecipientMessage() {
        assertTrue(state.value.needsConfirmation("m"))
        for (invalid in listOf(message.copy(senderUserId = "me"), message.copy(important = false),
            message.copy(conversationId = "another"), message.copy(recalledAt = "now"))) {
            assertFalse(state.value.copy(messages = listOf(invalid)).needsConfirmation("m"))
        }
        assertFalse(state.value.copy(session = null).needsConfirmation("m"))
    }

    @Test fun batchIsBoundedAndPublishesBeforeNextBatch() {
        val items = (1..6).map { message.copy(id = it.toString()) }
        state.value = state.value.copy(messages = items)
        scope.launch { receipts.missing(key, items) }
        assertEquals(4, reads.size)
        repeat(4) { reads[it].complete(no.copy(messageId = items[it].id)) }
        assertEquals(4, state.value.messageConfirmations.size)
        assertEquals(6, reads.size)
        reads[4].completeExceptionally(java.io.IOException())
        reads[5].complete(no.copy(messageId = "6"))
        assertEquals(5, state.value.messageConfirmations.size)
    }
}
