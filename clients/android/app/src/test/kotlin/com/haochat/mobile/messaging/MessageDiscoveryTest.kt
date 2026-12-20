package com.haochat.mobile.messaging

import com.haochat.mobile.MainUiState
import com.haochat.mobile.MessageDiscoveryView
import com.haochat.mobile.SelectedChat
import com.haochat.mobile.model.ApiException
import com.haochat.mobile.model.MessageDiscoveryItem
import com.haochat.mobile.model.Session
import com.haochat.mobile.model.UnifiedSearchResults
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Test

class MessageDiscoveryTest {
    private val account = Session("tenant", "member", "name", "MEMBER", "", "", "", "")
    private val hit = MessageDiscoveryItem("m", "chat", true, "u", "文字", "TEXT", null, false, "now")
    private val response = DiscoveryResponse(UnifiedSearchResults(emptyList(), emptyList(), listOf(hit), emptyList()), emptyList())

    @Test fun scopedLookupNeverCallsUnrelatedServicesAndRejectsMismatchedResults() = runBlocking {
        val calls = mutableListOf<String?>()
        val loader = DiscoveryLoader({ _, _ -> failUnexpected() }, { _, id ->
            calls += id
            listOf(hit, hit.copy(group = false), hit.copy(conversationId = "wrong"))
        }, { failUnexpected() }, { id -> calls += id; listOf(hit) }, { failUnexpected() }, { failUnexpected() })
        val request = DiscoveryRequest("文字", false, "chat", true)
        assertEquals(response, loader.fetch(request, emptyList()))
        assertEquals(response, loader.fetch(request.copy(favorites = true), emptyList()))
        assertEquals(listOf("chat", "chat"), calls)
    }

    @Test fun partialOutageKeepsSuccessfulMessagesButUnauthorizedStopsSearch() = runBlocking {
        var status = 503
        val loader = DiscoveryLoader({ _, _ -> throw ApiException(status, null, "unavailable") },
            { _, _ -> listOf(hit) }, { failUnexpected() }, { failUnexpected() }, { emptyList() }, { emptyList() })
        val query = DiscoveryRequest("文字", false, null, null)
        assertEquals(response.copy(unavailable = listOf("单聊")), loader.fetch(query, emptyList()))
        status = 401
        val failure = runCatching { loader.fetch(query, emptyList()) }.exceptionOrNull()
        assertEquals(401, (failure as ApiException).status)
    }

    private fun failUnexpected(): Nothing = throw AssertionError("Unexpected query outside selected scope")

    @Test fun staleFavoritesCannotOverwriteNewSearchAndShortQueriesClearResults() = runBlocking {
        val state = MutableStateFlow(MainUiState(session = account))
        val gate = CompletableDeferred<Unit>()
        val controller = DiscoveryController(this, state, { request, _ ->
            if (request.favorites) withContext(NonCancellable) { gate.await() }
            response
        }, { throw it })
        controller.open(SelectedChat("chat", "群", true, ""))
        controller.search("文字")
        controller.select(MessageDiscoveryView.FAVORITES)
        yield()
        controller.select(MessageDiscoveryView.SEARCH)
        gate.complete(Unit)
        yield()
        assertTrue(state.value.favoriteMessages.isEmpty())
        assertEquals(listOf(hit), state.value.messageSearchResults)
        controller.search("文 ")
        assertFalse(state.value.messageDiscoverySearching)
        assertNull(state.value.unifiedSearchResults)
        assertTrue(state.value.messageSearchResults.isEmpty())
        controller.close()
        assertNull(state.value.messageDiscoveryConversationId)
    }

    @Test fun accountSwitchDiscardsPendingResponse() = runBlocking {
        val state = MutableStateFlow(MainUiState(session = account))
        val controller = DiscoveryController(this, state, { _, _ -> response }, { throw it })
        controller.open()
        controller.select(MessageDiscoveryView.FAVORITES)
        state.value = MainUiState(session = account.copy())
        yield()
        assertTrue(state.value.favoriteMessages.isEmpty())
    }
}
