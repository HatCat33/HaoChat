package com.haochat.mobile

import com.haochat.mobile.model.GroupAnnouncement
import com.haochat.mobile.model.GroupConversation
import com.haochat.mobile.model.Session
import com.haochat.mobile.network.AnnouncementBatch
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import kotlin.test.*

class AnnouncementControllerTest {
    private val group = GroupConversation("group", "一组", "MEMBER", 6, 0, 0, null, null, false, false, "")
    private val first = GroupAnnouncement("same", group.id, "一组", "内容", "甲", "", 0, false)
    private val other = first.copy(groupId = "other", groupName = "二组")
    private val user = Session("tenant", "me", "", "MEMBER", "", "", "", "")
    private val state = MutableStateFlow(MainUiState(
        session = user, groups = listOf(group, group.copy(id = "other")), announcements = listOf(first),
    ))
    private val load = CompletableDeferred<AnnouncementBatch>()
    private val receipt = CompletableDeferred<GroupAnnouncement>()
    private val failures = mutableListOf<Throwable>()
    private var requests = 0
    private val controller = AnnouncementController(state, CoroutineScope(Dispatchers.Unconfined),
        { load.await() }, { _, _, _ -> requests++; receipt.await() }, { failures.add(it) })

    private fun ready() {
        controller.open(first.key)
        load.complete(AnnouncementBatch(listOf(first, other), 0))
    }

    @Test fun targetWaitsForFreshAuthorizedBatch() {
        val guard = controller.homeGuard()
        controller.open(first.key)
        assertTrue(state.value.announcements.isEmpty())
        controller.confirm(first)
        assertEquals(0, requests)
        load.complete(AnnouncementBatch(listOf(other), 0))
        assertNull(state.value.announcementTarget)
        assertNotNull(state.value.announcementIssue)
        controller.close()
        assertFalse(guard())
    }

    @Test fun removedGroupIsDroppedEvenIfResponseContainsIt() {
        controller.open(first.key)
        state.value = state.value.copy(groups = emptyList())
        load.complete(AnnouncementBatch(listOf(first), 0))
        assertTrue(state.value.announcements.isEmpty())
        assertNull(state.value.announcementTarget)
    }

    @Test fun onlyTargetCanBeConfirmedAndDuplicateTapIsIgnored() {
        ready()
        controller.confirm(other)
        assertEquals(0, requests)
        repeat(2) { controller.confirm(first) }
        assertEquals(1, requests)
        receipt.complete(first.copy(confirmedByMe = true))
        assertTrue(state.value.announcements.first().confirmedByMe)
        assertFalse(state.value.announcements.last().confirmedByMe)
        assertNull(state.value.announcementSending)
        controller.showAll()
        assertNull(state.value.announcementTarget)
    }

    @Test fun mismatchedAcknowledgementCannotChangeAnotherGroup() {
        ready()
        controller.confirm(first)
        receipt.complete(other.copy(confirmedByMe = true))
        assertTrue(state.value.announcements.none { it.confirmedByMe })
        assertEquals(1, failures.size)
        assertNull(state.value.announcementSending)
    }

    @Test fun lateReceiptDoesNotReplaceNewerAnnouncement() {
        ready()
        controller.confirm(first)
        val newer = first.copy(id = "new")
        state.value = state.value.copy(announcements = listOf(newer))
        receipt.complete(first.copy(confirmedByMe = true))
        assertEquals(newer, state.value.announcements.single())
    }

    @Test fun closedPageIgnoresDelayedResult() {
        ready()
        controller.confirm(first)
        controller.close()
        receipt.complete(first.copy(confirmedByMe = true))
        assertFalse(state.value.announcementsOpen)
        assertNull(state.value.announcementSending)
        assertTrue(failures.isEmpty())
    }

    @Test fun denialClearsOldRowsAndOffersRefresh() {
        controller.open(first.key)
        load.completeExceptionally(java.io.IOException())
        assertTrue(state.value.announcements.isEmpty())
        assertFalse(state.value.announcementLoading)
        assertNotNull(state.value.announcementIssue)
        assertEquals(1, failures.size)
    }

    @Test fun newLoginCannotReceiveStaleAnnouncement() {
        controller.open(first.key)
        state.value = MainUiState(session = user.copy())
        load.complete(AnnouncementBatch(listOf(first), 0))
        assertTrue(state.value.announcements.isEmpty())
        assertFalse(state.value.announcementsOpen)
    }
}
