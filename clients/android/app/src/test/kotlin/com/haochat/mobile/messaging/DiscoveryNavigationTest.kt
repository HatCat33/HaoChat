package com.haochat.mobile.messaging

import com.haochat.mobile.MainUiState
import com.haochat.mobile.MessageDiscoveryView
import com.haochat.mobile.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import kotlin.test.*

class DiscoveryNavigationTest {
    private val user = Session("tenant", "me", "", "MEMBER", "", "", "", "")
    private val member = DirectoryMember("x", "login", "成员", null, "ACTIVE")
    private val group = GroupConversation("x", "项目", "MEMBER", 5, 3, 0, null, null, false, false, "draft")
    private val file = FileLibraryItem("x", "file", "text/plain", 1, "ACTIVE", 2, "", "", false)
    private val snapshot = UnifiedSearchResults(listOf(member), listOf(group), emptyList(), listOf(file))
    private val state = MutableStateFlow(MainUiState(session = user, messageDiscoveryOpen = true,
        messageDiscoveryQuery = "项目", unifiedSearchResults = snapshot, groups = listOf(group)))
    private val contacts = CompletableDeferred<List<DirectoryMember>>()
    private val groups = CompletableDeferred<List<GroupConversation>>()
    private val events = mutableListOf<String>()
    private val errors = mutableListOf<Throwable>()
    private val nav = DiscoveryNavigation(state, { contacts.await() }, { groups.await() },
        { query, _, person -> events.add("$query/${person.displayName}") },
        { events.add(it.title + it.draft) }, { events.add("file-$it") }, { errors.add(it) })
    private fun select(kind: MatchKind) = CoroutineScope(Dispatchers.Unconfined).launch {
        nav.open(snapshot, snapshot.matches(user.userId).single { it.kind == kind })
    }

    @Test fun sameIdsDifferentCategoriesAndNoInactivePeople() {
        val list = snapshot.copy(contacts = listOf(member, member.copy(id = "me"),
            member.copy(id = "disabled", status = "DISABLED"), member)).matches("me")
        assertEquals(MatchKind.entries.toList(), list.map { it.kind })
        assertTrue(list.none { it.subtitle.contains("login") })
    }

    @Test fun contactUsesUpdatedIdentity() {
        select(MatchKind.CONTACT)
        contacts.complete(listOf(member.copy(displayName = "新名称")))
        assertEquals("项目/新名称", events.single())
    }

    @Test fun groupRequiresFreshAccessAndPreservesDraft() {
        select(MatchKind.GROUP)
        groups.complete(listOf(group.copy(title = "新名称", draft = "old")))
        assertEquals("新名称draft", events.single())
    }

    @Test fun membershipLossDoesNotOpenCachedGroup() {
        select(MatchKind.GROUP)
        groups.complete(emptyList())
        assertEquals(1, errors.size)
        assertTrue(events.isEmpty())
    }

    @Test fun changingQueryOrAccountDropsLateResponses() {
        select(MatchKind.CONTACT)
        state.value = state.value.copy(messageDiscoveryQuery = "项目组")
        contacts.complete(listOf(member))
        select(MatchKind.GROUP)
        state.value = state.value.copy(session = user.copy(userId = "new"))
        groups.complete(listOf(group))
        assertTrue(events.isEmpty())
    }

    @Test fun replacedSnapshotAndFavoritesDoNotLaunch() {
        state.value = state.value.copy(messageDiscoveryQuery = "项目组", unifiedSearchResults = snapshot.copy())
        select(MatchKind.FILE)
        state.value = state.value.copy(unifiedSearchResults = snapshot, messageDiscoveryView = MessageDiscoveryView.FAVORITES)
        select(MatchKind.FILE)
        assertTrue(events.isEmpty())
    }

    @Test fun sendingOrScopedSearchDoesNotNavigate() {
        state.value = state.value.copy(messageSending = true)
        select(MatchKind.FILE)
        state.value = state.value.copy(messageSending = false, messageDiscoveryConversationId = "room")
        select(MatchKind.FILE)
        assertTrue(events.isEmpty())
        state.value = state.value.copy(messageDiscoveryConversationId = null)
        select(MatchKind.FILE)
        assertEquals("file-x", events.single())
    }

    @Test fun leavingCategoryCancelsLookup() {
        select(MatchKind.CONTACT).cancel()
        contacts.complete(listOf(member))
        assertTrue(events.isEmpty())
        assertTrue(errors.isEmpty())
    }
}
