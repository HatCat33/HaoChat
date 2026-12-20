package com.haochat.mobile.messaging

import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.ChatMessage
import com.haochat.mobile.model.Session
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import kotlin.test.*

class HistorySourceTest {
    private fun message(id: String, reply: String?) = ChatMessage(id, "chat", "sender", 5, "text", "TEXT",
        "now", null, replyToMessageId = reply)
    private val source = message("source", "middle")
    private val first = MessageHistory("chat", true, "origin", "group", listOf(message("origin", null),
        source.copy(sequence = 6)), false)

    @Test fun nestedReplyReturnsToClickedRowAndRechecksAfterFailure() {
        val session = Session("t", "me", "", "", "", "", "", "")
        val state = MutableStateFlow(MainUiState(session = session, history = first, messages = listOf(source)))
        val calls = mutableListOf<String>()
        val controller = HistoryController(CoroutineScope(Dispatchers.Unconfined), state, { chat, group, id ->
            assertEquals("chat", chat)
            assertTrue(group)
            calls.add(id)
            if (calls.size == 3) throw java.io.IOException()
            listOf(message(id, if (id == "middle") "oldest" else null))
        }, { throw it })
        controller.reference(first.items.last())
        controller.reference(state.value.history!!.items.single())
        controller.step(HistoryStep.SOURCE)
        val failed = state.value.history!!
        assertNotNull(failed.error)
        assertTrue(failed.items.isEmpty())
        controller.step(HistoryStep.SOURCE)
        controller.step(HistoryStep.SOURCE)
        assertEquals(listOf("middle", "oldest", "middle", "source"), calls)
        assertEquals("source", state.value.history!!.items.single().id)
        assertEquals("origin", state.value.history!!.origin)
        assertEquals(listOf(source), state.value.messages)
    }

    @Test fun directChatKeepsBoundedIdsAndOriginShortcutClearsThem() {
        var page = first.copy(group = false)
        repeat(20) { n ->
            val row = message("s$n", "a$n")
            page = page.copy(items = listOf(row), loading = false).reference(row)!!
            assertTrue(page.items.isEmpty())
            assertNull(page.adjacent(HistoryStep.SOURCE))
        }
        assertEquals((4..19).map { "s$it" }, page.referenceSources)
        val home = page.copy(loading = false).adjacent(HistoryStep.ORIGIN)!!
        assertFalse(home.group)
        assertEquals("origin", home.anchor)
        assertTrue(home.referenceSources.isEmpty())
    }

    @Test fun pagingDoesNotLoseSourceAndStaleClickCannotAddOne() {
        assertNull(first.reference(first.items.last().copy()))
        val rows = (1L..61L).map { n -> message("row$n", null).copy(sequence = 100 + n) }
        val page = first.reference(first.items.last())!!.copy(loading = false, items = rows, anchor = "row31")
        val beginning = page.copy(items = rows.map { it.copy(sequence = it.sequence - 100) })
        assertNull(beginning.adjacent(HistoryStep.EARLIER))
        for (step in listOf(HistoryStep.EARLIER, HistoryStep.LATER)) {
            val next = page.adjacent(step)!!.copy(loading = false)
            val back = next.adjacent(HistoryStep.SOURCE)!!
            assertEquals("source", back.anchor)
            assertTrue(back.items.isEmpty())
            assertTrue(back.referenceSources.isEmpty())
        }
    }
}
