package com.haochat.mobile.group

import com.haochat.mobile.model.ApiException
import com.haochat.mobile.model.Session
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Test
import kotlin.test.*

class GroupSummaryControllerTest {
    @Test fun interruptedCurrentReadStopsLoadingAndAllowsExplicitRetry() {
        var interrupted = true
        val work = controller { if (interrupted) throw kotlinx.coroutines.CancellationException("cancelled") else summary(it) }
        work.refresh()
        assertFalse(work.state.value.loading)
        assertNotNull(work.state.value.error)
        interrupted = false
        work.refresh()
        assertNotNull(work.state.value.summary)
        assertNull(work.state.value.error)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val actor = Session("tenant", "me", "本人", "MEMBER", "token", "refresh", "", "")
    private var context: GroupSummaryContext? = GroupSummaryContext(actor, "first")
    private val failures = mutableListOf<Throwable>()
    private fun summary(group: String) = GroupWorkspaceSummary(group, GroupTaskSummary(1, 1, GroupTaskLink("poll", "任务", "2027-01-01T00:00:00Z")),
        GroupTaskSummary(0, 0, null), GroupTaskSummary(0, 0, null))
    private fun controller(load: suspend (String) -> GroupWorkspaceSummary = { summary(it) }) =
        GroupSummaryController(scope, { context }, load, failures::add)

    @Test fun staleChipsCannotNavigateAfterRefreshExpiryGroupSwitchOrSameIdentityLogin() {
        val now = java.time.Instant.parse("2026-12-19T00:00:00Z")
        val work = controller()
        work.refresh()
        val displayed = work.state.value
        val shortcut = assertNotNull(displayed.summary?.shortcut(now))
        assertTrue(work.resolve(displayed, shortcut, now))
        assertFalse(work.resolve(displayed, shortcut, shortcut.deadline))
        assertFalse(work.resolve(displayed, shortcut.copy(kind = GroupWorkspaceKind.COLLECTION), now))
        context = GroupSummaryContext(actor, "next")
        assertFalse(work.resolve(displayed, shortcut, now))
        context = GroupSummaryContext(actor.copy(), "first")
        assertFalse(work.resolve(displayed, shortcut, now))
        work.refresh()
        assertFalse(work.resolve(displayed, shortcut, now))
        assertTrue(work.resolve(work.state.value, shortcut, now))
        work.close()
        assertFalse(work.resolve(displayed, shortcut, now))
    }

    @After fun close() = scope.cancel()

    @Test fun concurrentRefreshesInOneVisitReadOnlyOnce() {
        var calls = 0
        val wait = CompletableDeferred<GroupWorkspaceSummary>()
        val work = controller { calls++; wait.await() }
        work.refresh()
        work.refresh()
        assertTrue(work.state.value.loading)
        assertEquals(1, calls)
        wait.complete(summary("first"))
        assertEquals("first", work.state.value.summary?.groupId)
        assertFalse(work.state.value.loading)
    }

    @Test fun switchingGroupsDropsAnOldNonCancellableResponse() = runBlocking {
        val old = CompletableDeferred<GroupWorkspaceSummary>()
        val work = controller { if (it == "first") withContext(NonCancellable) { old.await() } else summary(it) }
        work.refresh()
        context = GroupSummaryContext(actor, "second")
        work.refresh()
        old.complete(summary("first"))
        assertEquals("second", work.state.value.summary?.groupId)
    }

    @Test fun closingAndReturningCannotReuseThePreviousVisitResponse() = runBlocking {
        val old = CompletableDeferred<GroupWorkspaceSummary>()
        var calls = 0
        val work = controller { if (calls++ == 0) withContext(NonCancellable) { old.await() } else summary(it).copy(polls = GroupTaskSummary(0, 0, null)) }
        work.refresh()
        work.close()
        work.refresh()
        old.complete(summary("first"))
        assertEquals(0, work.state.value.summary?.polls?.activeCount)
    }

    @Test fun aNewLoginCannotReceiveThePreviousAccountsSummary() = runBlocking {
        val pending = CompletableDeferred<GroupWorkspaceSummary>()
        val work = controller { withContext(NonCancellable) { pending.await() } }
        work.refresh()
        context = GroupSummaryContext(actor.copy(accessToken = "new-login"), "first")
        work.close()
        pending.complete(summary("first"))
        assertNull(work.state.value.summary)
    }

    @Test fun failureClearsOldSummaryAndAllowsExplicitRetry() {
        var fail = false
        val work = controller { if (fail) throw IOException("sensitive") else summary(it) }
        work.refresh()
        fail = true
        work.refresh()
        assertNull(work.state.value.summary)
        assertNotNull(work.state.value.error)
        assertFalse(work.state.value.error!!.contains("sensitive"))
        fail = false
        work.refresh()
        assertNotNull(work.state.value.summary)
    }

    @Test fun authenticationFailureIsGlobalButMissingSummaryDoesNotBreakChat() {
        val denied = controller { throw ApiException(404, null, "unavailable") }
        denied.refresh()
        assertNotNull(denied.state.value.error)
        assertTrue(failures.isEmpty())
        val expired = controller { throw ApiException(401, null, "expired") }
        expired.refresh()
        assertEquals(401, (failures.single() as ApiException).status)
    }

    @Test fun mismatchedGroupAndAbsentContextNeverExposeResults() {
        val work = controller { summary("wrong") }
        work.refresh()
        assertNull(work.state.value.summary)
        assertNotNull(work.state.value.error)
        context = null
        work.refresh()
        assertEquals(GroupSummaryState(), work.state.value)
    }
}
