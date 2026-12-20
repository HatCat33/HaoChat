package com.haochat.mobile.group

import com.haochat.mobile.MainUiState
import com.haochat.mobile.SelectedChat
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

class GroupWorkspaceTest {
    @Test fun queuedCommandCannotStartAfterCloseOrAccountReplacement() {
        for (changeAccount in listOf(false, true)) {
            val dispatcher = QueueDispatcher()
            val queued = CoroutineScope(SupervisorJob() + dispatcher)
            try {
                var writes = 0
                state.value = state.value.copy(session = actor)
                val work = GroupWorkspaceController(kind, queued, state, { listOf("fresh") },
                    { copy(notice = it.joinToString(",")) }, { copy(notice = it) }, { errors.add(it) })
                work.enter()
                dispatcher.drain()
                work.submit("old") { writes++; "old" }
                if (changeAccount) state.value = state.value.copy(session = actor.copy(accessToken = "new-login"))
                else work.close()
                dispatcher.drain()
                assertEquals(0, writes)
                work.enter()
                dispatcher.drain()
                work.submit("new") { writes++; "new" }
                dispatcher.drain()
                assertEquals(1, writes)
                assertEquals("new", state.value.notice)
            } finally { queued.cancel() }
        }
    }

    private class QueueDispatcher : kotlinx.coroutines.CoroutineDispatcher() {
        private val queue = ArrayDeque<Runnable>()
        override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) { queue.addLast(block) }
        fun drain() { while (queue.isNotEmpty()) queue.removeFirst().run() }
    }

    @Test fun interruptedCurrentReadRequiresReloadInsteadOfLookingLikeAnEmptyResult() {
        var interrupted = true
        val work = controller { if (interrupted) throw kotlinx.coroutines.CancellationException("cancelled") else listOf("fresh") }
        work.enter()
        assertFalse(status.loading)
        assertTrue(status.blocked)
        assertNotNull(status.error)
        interrupted = false
        work.refresh()
        assertTrue(status.ready)
        assertNull(status.error)
    }

    private val actor = Session("tenant", "user", "成员", "MEMBER", "", "", "", "")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val state = kotlinx.coroutines.flow.MutableStateFlow(MainUiState(session = actor,
        selectedChat = SelectedChat("group", "群聊", true, "")))
    private val errors = mutableListOf<Throwable>()
    private val kind = GroupWorkspaceKind.POLL
    private val status get() = state.value.groupStatus(kind)
    private fun controller(read: suspend (String) -> List<String> = { listOf("fresh") }) =
        GroupWorkspaceController(kind, scope, state, read,
            { copy(notice = it.joinToString(",")) }, { copy(notice = it) }, { errors.add(it) })

    @Test fun taskFocusSurvivesRetryButNotDenialCloseOrRegularEntry() {
        var fail = 503
        val work = controller { if (fail > 0) throw ApiException(fail, null, "unavailable") else listOf("task") }
        work.enter("task")
        assertTrue(status.blocked)
        assertEquals("task", status.targetId)
        fail = 0
        work.refresh()
        assertEquals("task", status.targetId)
        work.showAll()
        assertNull(status.targetId)
        work.enter("task")
        work.close()
        assertNull(status.targetId)
        work.enter("task")
        fail = 403
        work.refresh()
        assertNull(status.targetId)
        assertTrue(status.accessDenied)
        work.enter()
        assertNull(status.targetId)
    }

    @After fun stop() = scope.cancel()

    @Test fun loadingAndFailureAreNotEmptySuccessfulLists() {
        val pending = CompletableDeferred<List<String>>()
        val work = controller { pending.await() }
        work.enter()
        assertTrue(status.loading)
        assertFalse(status.ready)
        pending.completeExceptionally(IOException("sensitive diagnostics"))
        assertFalse(status.loading)
        assertTrue(status.blocked)
        assertNotNull(status.error)
        assertFalse(status.error!!.contains("sensitive"))
        assertEquals("", state.value.notice)
    }

    @Test fun permissionLossClearsPreviousContentsAndAuthExpiryIsGlobal() {
        var fail = false
        val work = controller { if (fail) throw ApiException(403, null, "details") else listOf("authorized") }
        work.enter()
        assertEquals("authorized", state.value.notice)
        fail = true
        work.refresh()
        assertEquals("", state.value.notice)
        assertTrue(status.accessDenied)
        assertFalse(status.ready)
        controller { throw ApiException(401, null, "details") }.enter()
        assertEquals(401, (errors.single() as ApiException).status)
    }

    @Test fun delayedReadCannotReturnAfterClosingAndReopeningTheSameGroup() = runBlocking<Unit> {
        val first = CompletableDeferred<List<String>>()
        var calls = 0
        val work = controller { if (++calls == 1) withContext(NonCancellable) { first.await() } else listOf("new visit") }
        work.enter()
        val oldCallback = work.callbackGuard()
        work.close()
        work.enter()
        first.complete(listOf("old visit"))
        assertEquals("new visit", state.value.notice)
        assertFalse(oldCallback())
        assertTrue(status.ready)
    }

    @Test fun groupSwitchAndSameAccountReloginInvalidateCallbacks() {
        val work = controller()
        work.enter()
        val callback = work.callbackGuard()
        state.value = state.value.copy(selectedChat = SelectedChat("other", "另一群", true, ""))
        assertFalse(callback())
        work.enter()
        val second = work.callbackGuard()
        // Model the token rotation of a real login, not an equal StateFlow assignment.
        state.value = state.value.copy(session = actor.copy(accessToken = "next-test-session"))
        assertFalse(second())
    }

    @Test fun duplicateSubmitIsSingleFlightAndRefreshCannotOverwriteAcknowledgement() {
        var reads = 0
        var writes = 0
        val work = controller { reads++; listOf("original") }
        work.enter()
        val command = CompletableDeferred<String>()
        repeat(2) { work.submit("已提交") { writes++; command.await() } }
        work.refresh()
        assertEquals(1, writes)
        assertEquals(1, reads)
        assertTrue(status.writing)
        command.complete("server result")
        assertEquals("server result", state.value.notice)
        assertEquals("已提交", status.receipt)
        assertTrue(status.ready)
    }

    @Test fun failedWriteDoesNotPretendSuccessOrAutomaticallyRetry() {
        val work = controller()
        work.enter()
        var writes = 0
        work.submit("不应成功") { writes++; throw IOException() }
        assertEquals(1, writes)
        assertNull(status.receipt)
        assertNotNull(status.error)
        assertTrue(status.blocked)
        work.submit("再次") { writes++; "unexpected" }
        assertEquals(1, writes)
        work.refresh()
        assertTrue(status.ready)
    }

    @Test fun rejectedInputCanBeCorrectedWithoutDiscardingTheForm() {
        val work = controller()
        work.enter()
        work.submit("未成功") { throw ApiException(400, null, "invalid") }
        assertTrue(status.ready)
        assertNotNull(status.error)
        work.submit("已修正") { "fixed" }
        assertEquals("fixed", state.value.notice)
        assertEquals("已修正", status.receipt)
        assertNull(status.error)
    }

    @Test fun commandCompletingAfterReentryTriggersAFreshReadNotAnOldMerge() {
        var reads = 0
        val work = controller { listOf("read ${++reads}") }
        work.enter()
        val command = CompletableDeferred<String>()
        work.submit("old receipt") { command.await() }
        work.close()
        work.enter()
        assertTrue(status.writing)
        assertEquals(1, reads)
        command.complete("stale command object")
        assertEquals("read 2", state.value.notice)
        assertNull(status.receipt)
        assertTrue(status.ready)
    }

    @Test fun oldAccountWriteNeverModifiesANewAccountState() {
        val work = controller()
        work.enter()
        val command = CompletableDeferred<String>()
        work.submit("old receipt") { command.await() }
        state.value = MainUiState(session = actor.copy(userId = "other"), selectedChat = SelectedChat("group", "群", true, ""))
        work.enter()
        val next = state.value
        command.complete("secret from old account")
        assertSame(next, state.value)
        assertTrue(status.ready)
    }

    @Test fun noGroupOrClosedWorkspaceCannotSend() {
        val work = controller()
        var writes = 0
        work.submit("receipt") { writes++; "never" }
        state.value = state.value.copy(selectedChat = SelectedChat("direct", "单聊", false, ""))
        work.enter()
        work.submit("receipt") { writes++; "never" }
        assertEquals(0, writes)
        assertFalse(state.value.groupPollsOpen)
    }

    @Test fun interruptedCurrentWriteDoesNotClaimFailureOrAllowBlindReplay() {
        val work = controller()
        work.enter()
        var writes = 0
        work.submit("未确认") { writes++; throw kotlinx.coroutines.CancellationException("interrupted") }
        assertFalse(status.writing)
        assertTrue(status.blocked)
        assertNull(status.receipt)
        assertTrue(status.error!!.contains("尚未确认"))
        work.submit("不可重复") { writes++; "repeat" }
        assertEquals(1, writes)
        work.refresh()
        assertTrue(status.ready)
    }
}
