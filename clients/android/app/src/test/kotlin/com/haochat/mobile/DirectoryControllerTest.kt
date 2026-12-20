package com.haochat.mobile

import com.haochat.mobile.model.Conversation
import com.haochat.mobile.model.DirectoryMember
import com.haochat.mobile.model.Session
import com.haochat.mobile.ui.directoryRowDescription
import com.haochat.mobile.ui.filterDirectoryMembers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import kotlin.test.*

class DirectoryControllerTest {
    private val user = Session("tenant", "me", "", "MEMBER", "", "", "", "")
    private val member = DirectoryMember("p", "peer", "李青", "private-no", "ACTIVE", memberType = "EXTERNAL")
    private val conversation = Conversation("chat", "p", "李青", 0, 0, null, null, false, false, "",
        peerMemberType = "EXTERNAL", peerExternalOrganization = "供应商")
    private val state = MutableStateFlow(MainUiState(session = user, section = HomeSection.DIRECTORY,
        directory = listOf(member)))
    private val saved = CompletableDeferred<DirectoryMember>()
    private val created = CompletableDeferred<Conversation>()
    private val loaded = CompletableDeferred<List<DirectoryMember>>()
    private val opened = mutableListOf<Conversation>()
    private val errors = mutableListOf<Throwable>()
    private var saves = 0
    private var opens = 0
    private val controller = DirectoryController(state, CoroutineScope(Dispatchers.Unconfined),
        { _, _ -> loaded.await() }, { _, _, _ -> saves++; saved.await() },
        { opens++; created.await() }, { opened.add(it) }, { errors.add(it) })

    @Test fun departmentClearsPreviousRowsAndRejectsOldHomeRefresh() {
        val guard = controller.homeGuard()
        assertTrue(guard())
        controller.selectDepartment("new")
        assertTrue(state.value.directorySearching)
        assertTrue(state.value.directory.isEmpty())
        assertFalse(guard())
        loaded.complete(listOf(member))
        assertEquals(listOf(member), state.value.directory)
        assertFalse(controller.homeGuard()())
    }

    @Test fun failedDepartmentNeverDisplaysOldRows() {
        controller.selectDepartment("new")
        loaded.completeExceptionally(java.io.IOException())
        assertTrue(state.value.directoryFailed)
        assertTrue(state.value.directory.isEmpty())
        assertFalse(state.value.directorySearching)
        assertEquals(1, errors.size)
    }

    @Test fun canceledLookupCannotPublishOrShowFailure() {
        controller.selectDepartment("first")
        controller.reset()
        state.value = MainUiState()
        loaded.complete(listOf(member))
        assertTrue(state.value.directory.isEmpty())
        assertTrue(errors.isEmpty())
    }

    @Test fun staleMemberAndSelfAndInactiveAndUnknownAreRejected() {
        for (other in listOf(member.copy(displayName = "old"), member.copy(id = "me"),
            member.copy(status = "DISABLED"), member.copy(memberType = "UNKNOWN"))) {
            if (other.displayName != "old") state.value = state.value.copy(directory = listOf(other))
            controller.show(other)
            controller.start(other)
            assertNull(state.value.selectedDirectoryMember)
        }
        assertEquals(0, opens)
    }

    @Test fun blockedCannotChatButCanManagePreferences() {
        val blocked = member.copy(blocked = true)
        state.value = state.value.copy(directory = listOf(blocked))
        controller.show(blocked)
        controller.start(blocked)
        assertEquals(0, opens)
        controller.preference(blocked, false, false)
        saved.complete(member)
        assertEquals(member, state.value.selectedDirectoryMember)
    }

    @Test fun preferenceDoubleTapAndDismissUpdateIndexWithoutReopening() {
        state.value = state.value.copy(conversations = listOf(conversation))
        val guard = controller.homeGuard()
        controller.show(member)
        repeat(2) { controller.preference(member, false, true) }
        assertEquals(1, saves)
        controller.close()
        saved.complete(member.copy(blocked = true))
        assertTrue(state.value.conversations.single().peerBlocked)
        assertNull(state.value.selectedDirectoryMember)
        assertFalse(state.value.directoryActionPending)
        assertFalse(guard())
    }

    @Test fun existingConversationPreservesExternalIdentityAndDraft() {
        val existing = conversation.copy(draft = "待回复")
        state.value = state.value.copy(conversations = listOf(existing))
        controller.show(member)
        controller.start(member)
        assertEquals(existing, opened.single())
        assertNull(state.value.selectedDirectoryMember)
        assertEquals(0, opens)
    }

    @Test fun repeatedStartOpensOnlyOnceThroughSharedCallback() {
        controller.show(member)
        repeat(2) { controller.start(member) }
        created.complete(conversation)
        assertEquals(1, opens)
        assertEquals(conversation, opened.single())
        assertNull(state.value.selectedDirectoryMember)
        assertFalse(state.value.directoryActionPending)
    }

    @Test fun dismissedStartDoesNotJumpToChat() {
        controller.show(member)
        controller.start(member)
        controller.close()
        created.complete(conversation)
        assertTrue(opened.isEmpty())
        assertTrue(state.value.conversations.isEmpty())
    }

    @Test fun switchedTimelineRejectsDelayedOpen() {
        controller.show(member)
        controller.start(member)
        state.value = state.value.copy(timelineVisit = 99)
        created.complete(conversation)
        assertTrue(opened.isEmpty())
    }

    @Test fun identicalReloginCannotApplyOldResponse() {
        controller.show(member)
        controller.preference(member, true, false)
        state.value = MainUiState(session = user.copy(), directory = listOf(member))
        saved.complete(member.copy(favorite = true))
        assertFalse(state.value.directory.single().favorite)
        assertNull(state.value.selectedDirectoryMember)
    }

    @Test fun mismatchedPeerFailsClosedAndAllowsRetry() {
        controller.show(member)
        controller.start(member)
        created.complete(conversation.copy(peerUserId = "another"))
        assertTrue(opened.isEmpty())
        assertFalse(state.value.directoryActionPending)
        assertEquals(1, errors.size)
    }

    @Test fun externalAndVisitorRowsNeverUseEmployeeNumber() {
        for (kind in listOf("EXTERNAL", "VISITOR")) {
            val person = member.copy(memberType = kind)
            assertFalse("private-no" in directoryRowDescription(person, emptyList()))
            assertTrue(filterDirectoryMembers(listOf(person), "private-no").isEmpty())
        }
    }
}
