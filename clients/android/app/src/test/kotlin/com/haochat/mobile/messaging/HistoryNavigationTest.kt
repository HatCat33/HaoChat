package com.haochat.mobile.messaging

import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.ChatMessage
import com.haochat.mobile.model.Session
import com.haochat.mobile.ui.hits
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import kotlin.test.*

class HistoryNavigationTest {
    private val source = ChatMessage("new", "chat", "user", 10, "Plan", "TEXT", "now", null,
        senderDisplayName = "张三", replyToMessageId = "older")
    private val window = MessageHistory("chat", true, "new", "群聊", listOf(source), false)
    private val session = Session("tenant", "self", "", "", "", "", "", "")

    @Test fun pageSearchUsesOnlyVisibleNamesAndText() {
        val page = window.copy(items = listOf(
            source.copy(id = "recalled", recalledAt = "then"),
            source.copy(id = "photo", messageType = "FILE"),
            source.copy(id = "audio", messageType = "VOICE"),
            source.copy(id = "self", senderUserId = "self"),
            source,
        ))
        assertEquals(listOf(3, 4), page.hits(" plan ", "self"))
        assertEquals(listOf(1, 2, 4), page.hits("张三", "self"))
        assertEquals(listOf(3), page.hits("我", "self"))
        assertTrue(page.hits(" ", "self").isEmpty())
        assertTrue(page.copy(loading = true).hits("plan", "self").isEmpty())
        assertTrue(page.copy(error = "error").hits("plan", "self").isEmpty())
    }

    @Test fun repliesKeepSourceConversationAndInitialOrigin() {
        val target = requireNotNull(window.reference(source))
        assertTrue(target.group)
        assertEquals("chat", target.chatId)
        assertEquals("new", target.origin)
        assertEquals("older", target.anchor)
        assertTrue(target.loading)
        assertTrue(target.items.isEmpty())
        assertEquals("new", target.copy(loading = false).adjacent(HistoryStep.ORIGIN)?.anchor)
    }

    @Test fun invalidSourceDoesNotNavigate() {
        assertNull(window.reference(source.copy()))
        assertNull(window.copy(loading = true).reference(source))
        assertNull(window.copy(error = "missing").reference(source))
        for (invalid in listOf(source.copy(conversationId = "different"), source.copy(recalledAt = "now"),
            source.copy(replyToMessageId = "new"), source.copy(replyToMessageId = null),
            source.copy(replyToMessageId = " "))) {
            assertNull(window.copy(items = listOf(invalid)).reference(invalid))
        }
    }

    @Test fun failedReferenceDropsBodiesAndCanReturnToOrigin() {
        val state = MutableStateFlow(MainUiState(session = session, history = window, messages = listOf(source)))
        val calls = mutableListOf<String>()
        val controller = HistoryController(CoroutineScope(Dispatchers.Unconfined), state, { id, group, anchor ->
            assertEquals("chat", id)
            assertTrue(group)
            calls.add(anchor)
            if (anchor == "older") throw java.io.IOException()
            listOf(source)
        }, { throw it })
        controller.reference(source)
        assertTrue(state.value.history!!.items.isEmpty())
        assertNotNull(state.value.history!!.error)
        controller.reference(source)
        controller.step(HistoryStep.ORIGIN)
        assertEquals(listOf("older", "new"), calls)
        assertEquals(listOf(source), state.value.history!!.items)
        assertEquals(listOf(source), state.value.messages)
    }
}
