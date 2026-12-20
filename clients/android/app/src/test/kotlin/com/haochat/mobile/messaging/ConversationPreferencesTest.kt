package com.haochat.mobile.messaging

import com.haochat.mobile.MainUiState
import com.haochat.mobile.SelectedChat
import com.haochat.mobile.model.Conversation
import com.haochat.mobile.model.GroupConversation
import com.haochat.mobile.model.Session
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import kotlin.test.*

class ConversationPreferencesTest {
    private val user = Session("tenant", "me", "", "MEMBER", "", "", "", "")
    private val dm = Conversation("same", "p", "同事", 2, 1, "消息", null, false, false, "")
    private val group = GroupConversation("same", "研发", "MEMBER", 4, 2, 1, null, null, false, false, "")
    private val chat = SelectedChat(dm.id, dm.title, false, "")
    private val state = MutableStateFlow(MainUiState(session = user, selectedChat = chat,
        conversations = listOf(dm), groups = listOf(group)))
    private val directKey = ChatKey(dm.id, false)
    private val groupKey = ChatKey(group.id, true)
    private val response = CompletableDeferred<Unit>()
    private val requests = mutableListOf<Conversation>()
    private val errors = mutableListOf<Throwable>()
    private var refuse = false
    private val preferences = ConversationPreferences(state, CoroutineScope(Dispatchers.Unconfined),
        { row, pin, mute ->
            requests.add(row)
            if (refuse) throw java.io.IOException()
            response.await()
            row.copy(pinned = pin, muted = mute)
        }, { row, pin, mute -> row.copy(pinned = pin, muted = mute) },
        { errors.add(it) }, debounceMillis = 60000)

    @Test fun exitDuringDebounceKeepsDraftOnlyInMatchingRow() {
        val stamp = preferences.beforeRefresh()
        preferences.edit(directKey, "新草稿")
        state.value = state.value.copy(selectedChat = null)
        val refreshed = preferences.mergeDirect(listOf(dm.copy(unreadCount = 8)), stamp).single()
        assertEquals("新草稿", refreshed.draft)
        assertEquals(8L, refreshed.unreadCount)
        assertEquals("", preferences.mergeGroups(listOf(group), stamp).single().draft)
        assertTrue(preferences.mergeDirect(emptyList(), stamp).isEmpty())
        preferences.reset()
    }

    @Test fun preferenceResponseCannotRollBackNewActivityOrBlockedStatus() {
        val stamp = preferences.beforeRefresh()
        preferences.persist(directKey, pinned = true)
        val newer = dm.copy(lastSequence = 5, unreadCount = 4, peerBlocked = true)
        state.value = state.value.copy(conversations = listOf(newer))
        response.complete(Unit)
        assertEquals(newer.copy(pinned = true), state.value.conversations.single())
        assertTrue(preferences.mergeDirect(listOf(dm), stamp).single().pinned)
        assertFalse(preferences.mergeDirect(listOf(dm), preferences.beforeRefresh()).single().pinned)
    }

    @Test fun rapidEditWhileEarlierWritePendingSurvivesLateAck() {
        preferences.edit(directKey, "一", immediate = true)
        val prior = preferences.revision(directKey)
        preferences.edit(directKey, "二")
        response.complete(Unit)
        assertNotEquals(prior, preferences.revision(directKey))
        assertEquals("二", preferences.mergeDirect(listOf(dm), preferences.beforeRefresh()).single().draft)
        preferences.reset()
    }

    @Test fun savedGroupClearSurvivesOlderIndexAndDoesNotChangeDirect() {
        state.value = state.value.copy(selectedChat = chat.copy(group = true))
        val stamp = preferences.beforeRefresh()
        preferences.edit(groupKey, "", immediate = true)
        preferences.persist(groupKey, muted = true)
        val old = group.copy(draft = "旧", role = "ADMIN")
        val merged = preferences.mergeGroups(listOf(old), stamp).single()
        assertTrue(merged.muted)
        assertEquals("", merged.draft)
        assertEquals("ADMIN", merged.role)
        assertEquals(dm, preferences.mergeDirect(listOf(dm), stamp).single())
    }

    @Test fun serverFailureRetainsDraftUntilExplicitRetry() {
        refuse = true
        preferences.edit(directKey, "未保存", immediate = true)
        assertTrue(directKey.slot in state.value.failedDrafts)
        assertEquals(1, errors.size)
        assertEquals("未保存", state.value.selectedChat?.draft)
        refuse = false
        preferences.persist(directKey)
        response.complete(Unit)
        assertTrue(state.value.failedDrafts.isEmpty())
        assertEquals(listOf("未保存", "未保存"), requests.map { it.draft })
    }

    @Test fun sessionResetStopsQueuedWritesAndDiscardsEarlierResponse() {
        preferences.persist(directKey, pinned = true)
        preferences.persist(directKey, muted = true)
        preferences.reset()
        state.value = MainUiState(session = user.copy(), conversations = listOf(dm))
        response.complete(Unit)
        assertEquals(1, requests.size)
        assertEquals(dm, state.value.conversations.single())
        assertTrue(errors.isEmpty())
    }

    @Test fun serializedMuteDoesNotUndoPin() {
        preferences.persist(directKey, pinned = true)
        preferences.persist(directKey, muted = true)
        response.complete(Unit)
        assertEquals(2, requests.size)
        assertEquals(dm.copy(pinned = true, muted = true), state.value.conversations.single())
    }
}
