package com.haochat.mobile.messaging

import com.haochat.mobile.MainUiState
import com.haochat.mobile.SelectedChat
import com.haochat.mobile.model.ChatMessage
import com.haochat.mobile.model.RealtimeEvent
import com.haochat.mobile.model.Session
import org.junit.Assert.*
import org.junit.Test

class TimelinePolicyTest {
    private val direct = ChatKey("same", false)
    private val group = ChatKey("same", true)
    private val state = MainUiState(restoringSession = false,
        session = Session("tenant", "member", "name", "MEMBER", "", "", "", ""),
        selectedChat = SelectedChat("same", "同名", false, ""))

    @Test fun recoveryRequiresAnIdleVisibleVisitWithPendingWork() {
        assertNull(TimelineVisit.recovery(state))
        val pending = state.copy(catchUpPending = true)
        assertNotNull(TimelineVisit.recovery(pending))
        assertNotNull(TimelineVisit.recovery(state.copy(offlineMessages = true)))
        for (invalid in listOf(pending.copy(catchUpRunning = true), pending.copy(historyLoading = true),
            pending.copy(restoringSession = true), pending.copy(session = null), pending.copy(selectedChat = null))) {
            assertNull(TimelineVisit.recovery(invalid))
        }
        assertFalse(direct.readable(pending))
        assertFalse(direct.readable(state.copy(catchUpRunning = true)))
    }

    @Test fun reenteringSameChatCannotAcceptAnOlderVisit() {
        val visit = requireNotNull(TimelineVisit.capture(state))
        assertTrue(visit.current(state.copy(catchUpRunning = true)))
        assertFalse(visit.current(state.copy(timelineVisit = state.timelineVisit + 1)))
        assertFalse(visit.current(state.copy(session = state.session?.copy())))
        assertFalse(visit.current(state.copy(selectedChat = state.selectedChat?.copy(group = true))))
        assertFalse(visit.current(state.copy(selectedChat = null)))
    }

    @Test fun readAcknowledgementsRequireTheVisibleTimelineAndCorrectKind() {
        assertTrue(direct.readable(state))
        assertFalse(group.readable(state))
        listOf(state.copy(selectedChat = null), state.copy(session = null), state.copy(restoringSession = true),
            state.copy(groupInfoOpen = true), state.copy(messageDiscoveryOpen = true), state.copy(offlineMessages = true),
            state.copy(history = MessageHistory("same", false, "id", "定位")), state.copy(groupCheckInsOpen = true),
            state.copy(adminWorkspaceOpen = true), state.copy(attendanceOpen = true), state.copy(documentCenterOpen = true),
            state.copy(approvalsOpen = true), state.copy(notificationsOpen = true), state.copy(devicesOpen = true),
            state.copy(fileLibraryOpen = true), state.copy(announcementsOpen = true), state.copy(rtcHistoryOpen = true),
            state.copy(groupPollsOpen = true), state.copy(collectionTasksOpen = true), state.copy(businessSpacesOpen = true),
        ).forEach { assertFalse(direct.readable(it)) }
    }

    @Test fun revisionsInvalidateOldPagesAndSnapshotsWithoutTouchingAnotherChat() {
        val revisions = TimelineRevisions()
        val before = revisions.version(direct)
        val first = revisions.invalidate(direct, 30)
        val second = revisions.invalidate(direct, 29)
        revisions.snapshotSaved(direct, first)
        assertEquals(setOf(30L, 29L), revisions.pending(direct))
        assertFalse(revisions.mayRestore(direct, before))
        assertFalse(revisions.mayRestore(direct, second))
        assertTrue(revisions.mayRestore(group, before))
        revisions.snapshotSaved(direct, second)
        assertTrue(revisions.mayRestore(direct, second))
        assertTrue(revisions.pending(direct).isEmpty())
        assertFalse(revisions.mayRestore(direct, first))
        revisions.invalidate(direct)
        assertFalse(revisions.mayRestore(direct, second))
    }

    @Test fun revisionBurstsAreBoundedAndFallBackToFullWindowRefresh() {
        val revisions = TimelineRevisions()
        repeat(10000) { revisions.invalidate(group, it + 1L) }
        assertEquals(9, revisions.pending(group).size)
        assertTrue(revisions.needsFullSync(group))
        assertFalse(revisions.needsFullSync(direct))
        revisions.snapshotSaved(group, revisions.version(group) - 1)
        assertTrue(revisions.needsFullSync(group))
        revisions.snapshotSaved(group, revisions.version(group))
        assertFalse(revisions.needsFullSync(group))
    }

    @Test fun revisionsAreRoutedByBothChatIdAndType() {
        assertEquals(direct, RealtimeEvent("message.updated", "same").messageKey())
        assertEquals(group, RealtimeEvent("group.message.recalled", "same").messageKey())
        assertNull(RealtimeEvent("message.recalled", null).messageKey())
        assertNull(RealtimeEvent("group.updated", "same").messageKey())
    }

    @Test fun recalledMessagesNeverExposeContentOrActionTargets() {
        val message = ChatMessage("id", "same", "user", 19, "内容", "FILE", "now", null,
            fileId = "attachment", replyToMessageId = "original", important = true, mentionAll = true,
            mentionedUserIds = listOf("user"), voiceDurationSeconds = 9)
        assertSame(message, message.redactedIfRecalled())
        val hidden = message.copy(recalledAt = "now").redactedIfRecalled()
        assertEquals("", hidden.content)
        assertNull(hidden.fileId)
        assertNull(hidden.replyToMessageId)
        assertFalse(hidden.important || hidden.mentionAll)
        assertTrue(hidden.mentionedUserIds.isEmpty())
        assertNull(hidden.voiceDurationSeconds)
    }
}
