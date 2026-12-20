package com.haochat.mobile.messaging

import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.ChatMessage
import com.haochat.mobile.model.Session
import com.haochat.mobile.ui.historyMessageLabel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Test

class MessageHistoryTest {
    private val window = MessageHistory("c", false, "target", "会话")
    private val target = ChatMessage("target", "c", "u", 9999, "content", "TEXT", "now", null)
    private val account = Session("tenant", "member", "name", "MEMBER", "", "", "", "")

    @Test fun onlyOneBoundedPageIsRetainedAndOriginSurvivesRepositioning() {
        val records = (0L..60L).map { index ->
            target.copy(id = if (index == 30L) "target" else "id$index", sequence = 9000 + index * 2)
        }
        val loaded = window.copy(items = records, loading = false, hasNewMessages = true)
        val older = requireNotNull(loaded.adjacent(HistoryStep.EARLIER))
        assertEquals("id0", older.anchor)
        assertTrue(older.items.isEmpty())
        assertTrue(older.hasNewMessages)
        assertNull(older.adjacent(HistoryStep.LATER))
        val newer = requireNotNull(loaded.adjacent(HistoryStep.LATER))
        assertEquals("id60", newer.anchor)
        val failed = newer.copy(loading = false, error = "unavailable")
        assertEquals("target", failed.adjacent(HistoryStep.ORIGIN)?.anchor)
        assertNull(loaded.adjacent(HistoryStep.ORIGIN))
        val end = loaded.copy(items = records.drop(12).dropLast(10))
        assertNull(end.adjacent(HistoryStep.LATER))
        assertNull(end.adjacent(HistoryStep.EARLIER))
    }

    @Test fun onlyOrderedBoundedAndScopedWindowsAreDisplayed() {
        assertTrue(window.accepts(listOf(target)))
        assertFalse(window.accepts(listOf(target.copy(conversationId = "other"))))
        assertFalse(window.accepts(listOf(target.copy(id = "other"))))
        assertFalse(window.accepts(listOf(target, target)))
        assertFalse(window.accepts(listOf(target, target.copy(id = "earlier", sequence = 1))))
        assertFalse(window.accepts((1L..61L).map { target.copy(id = "$it", sequence = it) } + target))
        assertEquals("此消息已撤回", historyMessageLabel(target.copy(recalledAt = "now")))
    }

    @Test fun lateResponseCannotReplaceAnotherWindowOrTouchTimeline() = runBlocking {
        val state = MutableStateFlow(MainUiState(session = account, messages = listOf(target)))
        val gate = CompletableDeferred<Unit>()
        val controller = HistoryController(this, state, { _, _, anchor ->
            if (anchor == "target") withContext(NonCancellable) { gate.await() }
            listOf(target.copy(id = anchor))
        }, { throw it })
        controller.show(window)
        yield()
        controller.show(window.copy(anchor = "new"))
        yield()
        gate.complete(Unit)
        yield()
        assertEquals("new", state.value.history?.items?.single()?.id)
        assertEquals(listOf(target), state.value.messages)
        controller.close()
        assertNull(state.value.history)
    }

    @Test fun logoutDropsHistoryResponses() = runBlocking {
        val state = MutableStateFlow(MainUiState(session = account))
        val controller = HistoryController(this, state, { _, _, _ -> listOf(target) }, { throw it })
        controller.show(window)
        state.value = MainUiState()
        yield()
        assertNull(state.value.history)
    }
}
