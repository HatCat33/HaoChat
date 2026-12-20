package com.haochat.mobile.notification

import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.AppNotification
import com.haochat.mobile.model.Session
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import kotlin.test.*

class NotificationInboxTest {
    private val user = Session("tenant", "me", "", "MEMBER", "", "", "", "")
    private val state = MutableStateFlow(MainUiState(session = user))
    private val item = AppNotification("n", "FILE", "A", "FILE", "x", "preview", null, "now")
    private val reads = mutableListOf<CompletableDeferred<List<AppNotification>>>()
    private val marked = mutableListOf<String?>()
    private val ack = CompletableDeferred<Unit>()
    private val removed = mutableListOf<String?>()
    private val routed = mutableListOf<AppNotification>()
    private val errors = mutableListOf<Throwable>()
    private val inbox = NotificationInbox(state, CoroutineScope(Dispatchers.Unconfined),
        { CompletableDeferred<List<AppNotification>>().also { reads.add(it) }.await() },
        { marked.add(it); ack.await() },
        { account, id -> assertSame(user, account); removed.add(id) },
        { current, active -> if (active()) routed.add(current) },
        { errors.add(it) })

    private fun open() {
        inbox.open()
        reads.last().complete(listOf(item))
    }

    @Test fun failureClearsStaleBodyAndRetryDistinguishesEmpty() {
        open()
        inbox.refresh()
        assertTrue(state.value.inboxLoading)
        reads.last().completeExceptionally(IllegalStateException())
        assertTrue(state.value.inboxFailed)
        assertTrue(state.value.notifications.isEmpty())
        inbox.refresh()
        reads.last().complete(emptyList())
        assertFalse(state.value.inboxFailed)
        assertFalse(state.value.inboxLoading)
        assertEquals(1, errors.size)
    }

    @Test fun confirmedRevisionCannotApplyToRefreshedList() {
        open()
        val old = state.value.inboxRevision
        inbox.refresh()
        reads.last().complete(listOf(item))
        inbox.readAll(old)
        assertTrue(marked.isEmpty())
        repeat(2) { inbox.readAll(state.value.inboxRevision) }
        inbox.select(item)
        assertNull(marked.single())
        assertTrue(removed.isEmpty())
        ack.complete(Unit)
        assertNull(removed.single())
        assertNotNull(state.value.notifications.single().readAt)
        assertTrue(state.value.inboxLoading)
        assertTrue(routed.isEmpty())
    }

    @Test fun writeBeatsEarlierRefresh() {
        open()
        repeat(2) { inbox.select(item) }
        inbox.refresh()
        val stale = reads.last()
        ack.complete(Unit)
        stale.complete(listOf(item))
        assertEquals("n", marked.single())
        assertEquals("n", removed.single())
        assertNotNull(routed.single().readAt)
        assertNotNull(state.value.notifications.single().readAt)
    }

    @Test fun failedMarkKeepsReminderAndAllowsRetry() {
        open()
        inbox.select(item)
        ack.completeExceptionally(IllegalStateException())
        assertNull(state.value.notifications.single().readAt)
        assertFalse(state.value.inboxWriting)
        assertTrue(removed.isEmpty())
        assertTrue(routed.isEmpty())
        assertEquals(1, errors.size)
    }

    @Test fun closeSuppressesRouteButKeepsSuccessfulWithdrawal() {
        open()
        inbox.select(item)
        inbox.close()
        ack.complete(Unit)
        assertEquals("n", removed.single())
        assertTrue(routed.isEmpty())
        assertFalse(state.value.notificationsOpen)
    }

    @Test fun accountReplacementDropsOldWriteAndRead() {
        open()
        inbox.select(item)
        inbox.refresh()
        inbox.reset()
        val other = MainUiState(session = user.copy(userId = "other"))
        state.value = other
        reads.last().complete(listOf(item))
        ack.complete(Unit)
        assertEquals(other, state.value)
        assertTrue(removed.isEmpty())
        assertTrue(routed.isEmpty())
    }

    @Test fun onlyMostRecentVisitConsumesTarget() {
        inbox.open(item.id)
        inbox.close()
        inbox.open()
        reads.first().complete(listOf(item))
        reads.last().complete(listOf(item))
        assertTrue(marked.isEmpty())
        inbox.open(item.id)
        reads.last().complete(listOf(item.copy(readAt = "done")))
        assertEquals("done", routed.single().readAt)
        assertTrue(marked.isEmpty())
    }

    @Test fun staleBackgroundSnapshotCannotPostAfterWithdrawal() {
        val gate = ReminderRevision()
        val previous = gate.snapshot()
        val ids = setOf("n", "other")
        gate.invalidate { assertEquals(setOf("n"), reminderIds(ids, "n")) }
        assertFalse(gate.publish(previous) { fail() })
        val next = gate.snapshot()
        assertTrue(gate.publish(next) { assertEquals(ids, reminderIds(ids, null)) })
        assertFalse(gate.publish(next) { fail() })
    }
}
