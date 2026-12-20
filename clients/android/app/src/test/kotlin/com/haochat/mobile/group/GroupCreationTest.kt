package com.haochat.mobile.group

import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import kotlin.test.*

class GroupCreationTest {
    private val account = Session("tenant", "me", "", "MEMBER", "", "", "", "")
    private val state = MutableStateFlow(MainUiState(session = account))
    private val member = DirectoryMember("a", "a", "A", null, "ACTIVE")
    private val template = GroupTemplate("p", "项目群", "PROJECT", "", false, "ALL_MEMBERS")
    private val draft = GroupCreation("项目", listOf(member), "PROJECT", template)
    private val created = GroupConversation("g", "项目", "OWNER", 2, 0, 0, null, null, false, false, "")
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val result = CompletableDeferred<GroupConversation>()
    private val calls = mutableListOf<GroupCreation>()
    private val opened = mutableListOf<GroupConversation>()
    private var available = listOf(member)
    private val candidates = GroupCandidatesController(scope, state, { _, _ ->
        GroupCandidates(available, listOf(template))
    }, { throw it })
    private val creator = GroupCreator(state, scope, candidates, { calls.add(it); result.await() },
        { opened.add(it) }, { throw it })

    @Test fun limitsNameAndUniqueInvitees() {
        val people = (1..500).map { member.copy(id = it.toString()) }
        val known = people.associateBy { it.id }
        fun valid(name: String, members: List<DirectoryMember>) =
            draft.copy(name = name, members = members).valid("me", listOf(template), known)
        assertTrue(valid("x".repeat(120), people.take(499)))
        assertFalse(valid("x".repeat(121), people.take(1)))
        assertFalse(valid("x", people))
        assertFalse(valid("x", listOf(people.first(), people.first())))
        assertFalse(valid(" ", people.take(1)))
        assertFalse(valid("x", emptyList()))
    }

    @Test fun refusesSelfAndChangedTemplates() {
        val known = mapOf("a" to member)
        assertFalse(draft.valid("a", listOf(template), known))
        assertFalse(draft.valid("me", listOf(template.copy(muteAll = true)), known))
        assertFalse(draft.valid("me", emptyList(), known))
        assertFalse(draft.copy(type = "STANDARD").valid("me", listOf(template), known))
    }

    @Test fun departmentChangesRetainSelectionUntilInvalidated() {
        candidates.enter()
        val second = member.copy(id = "b")
        available = listOf(second)
        candidates.selectDepartment("new")
        assertTrue(candidates.accepts(draft.copy(members = listOf(member, second))))
        candidates.selectDepartment(null)
        assertFalse(candidates.accepts(draft))
        candidates.close()
        assertFalse(candidates.accepts(draft.copy(members = listOf(second))))
    }

    @Test fun createOnceAndOpenAfterServerConfirmation() {
        candidates.enter()
        repeat(3) { creator.create(draft) }
        assertTrue(state.value.groupCreating)
        assertEquals(1, calls.size)
        assertTrue(opened.isEmpty())
        result.complete(created)
        assertEquals(created, opened.single())
        assertFalse(state.value.groupCreating)
        assertFalse(candidates.ready)
    }

    @Test fun lostResponseRequiresReviewBeforeNextAttempt() {
        candidates.enter()
        creator.create(draft)
        result.completeExceptionally(java.io.IOException())
        creator.create(draft)
        assertEquals(1, calls.size)
        assertNotNull(state.value.groupCreateIssue)
        assertTrue(opened.isEmpty())
        creator.review()
        assertNull(state.value.groupCreateIssue)
    }

    @Test fun oldDialogMayUpdateListButCannotOpenChat() {
        candidates.enter()
        creator.create(draft)
        candidates.close()
        candidates.enter()
        result.complete(created)
        assertTrue(opened.isEmpty())
        assertEquals(created, state.value.groups.single())
    }

    @Test fun accountChangeDropsOldCompletion() {
        candidates.enter()
        creator.create(draft)
        val other = MainUiState(session = account.copy(userId = "other"))
        state.value = other
        result.complete(created)
        assertTrue(opened.isEmpty())
        assertEquals(other, state.value)
    }
}
