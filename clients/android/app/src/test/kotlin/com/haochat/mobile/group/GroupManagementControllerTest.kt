package com.haochat.mobile.group

import com.haochat.mobile.model.*
import java.io.IOException
import kotlinx.coroutines.*
import org.junit.After
import org.junit.Test
import kotlin.coroutines.CoroutineContext
import kotlin.test.*

class GroupManagementControllerTest {
    private val account = Session("tenant", "user", "成员", "MEMBER", "test-a", "", "", "")
    private var current: GroupManagementContext? = GroupManagementContext(account, "first")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val snapshots = mutableListOf<GroupManagementSnapshot>()
    private val exits = mutableListOf<String>()
    private val expired = mutableListOf<Throwable>()
    private var unavailable = 0
    private fun snapshot(id: String = "first", role: String = "OWNER") = GroupManagementSnapshot(
        GroupConversation(id, "项目群", role, 2, 0, 0, null, null, false, false, ""),
        listOf(GroupMember("member", "person", "成员", "MEMBER")),
    )
    private fun controller(load: suspend (String) -> GroupManagementSnapshot = { snapshot(it) }) =
        GroupManagementController(scope, { current }, load, snapshots::add, { unavailable++ }, exits::add, expired::add)

    @After fun stop() = scope.cancel()

    @Test fun readsCurrentRoleAndHidesSnapshotDuringRefresh() {
        val deferred = CompletableDeferred<GroupManagementSnapshot>()
        var loads = 0
        val controller = controller { if (++loads == 1) snapshot() else deferred.await() }
        controller.enter()
        assertTrue(controller.state.value.ready)
        controller.refresh()
        assertTrue(controller.state.value.loading)
        assertNull(controller.state.value.snapshot)
        deferred.complete(snapshot(role = "MEMBER"))
        assertEquals("MEMBER", controller.state.value.snapshot?.group?.role)
        assertEquals(2, snapshots.size)
    }

    @Test fun staleReadCannotCrossGroupOrVisitEvenIfTransportIgnoresCancellation() = runBlocking<Unit> {
        val deferred = CompletableDeferred<GroupManagementSnapshot>()
        var loads = 0
        val controller = controller { if (++loads == 1) withContext(NonCancellable) { deferred.await() } else snapshot(it) }
        controller.enter()
        current = GroupManagementContext(account, "second")
        controller.enter()
        deferred.complete(snapshot())
        assertEquals("second", controller.state.value.snapshot?.group?.id)
        assertEquals(listOf("second"), snapshots.map { it.group.id })
    }

    @Test fun duplicateMutationAndConcurrentRefreshDoNotIssueAdditionalCalls() {
        var loads = 0
        var writes = 0
        val deferred = CompletableDeferred<Unit>()
        val controller = controller { loads++; snapshot(it) }
        controller.enter()
        repeat(2) { controller.submit("已更新") { writes++; deferred.await() } }
        controller.refresh()
        assertEquals(1, writes)
        assertEquals(1, loads)
        assertTrue(controller.state.value.writing)
        deferred.complete(Unit)
        assertEquals(2, loads)
        assertEquals("已更新", controller.state.value.receipt)
        assertTrue(controller.state.value.ready)
    }

    @Test fun confirmedWriteAndFailedFollowUpReadRemainDistinct() {
        var loads = 0
        var writes = 0
        val controller = controller { if (++loads == 1) snapshot(it) else throw IOException("private network details") }
        controller.enter()
        controller.submit("群公告已发布") { writes++ }
        assertEquals("群公告已发布", controller.state.value.receipt)
        assertTrue(controller.state.value.error!!.contains("操作已成功"))
        assertFalse(controller.state.value.error!!.contains("private"))
        assertNull(controller.state.value.snapshot)
        controller.submit("不可重复") { writes++ }
        assertEquals(1, writes)
    }

    @Test fun ambiguousWriteBlocksRetryUntilAuthoritativeRead() {
        var writes = 0
        val controller = controller()
        controller.enter()
        controller.submit("不应成功") { writes++; throw IOException() }
        assertNull(controller.state.value.receipt)
        assertTrue(controller.state.value.blocked)
        controller.submit("不可重试") { writes++ }
        assertEquals(1, writes)
        controller.refresh()
        assertTrue(controller.state.value.ready)
    }

    @Test fun validationErrorRetainsSnapshotAndAllowsCorrectedInput() {
        val controller = controller()
        controller.enter()
        controller.submit("失败") { throw ApiException(400, null, "private input") }
        assertTrue(controller.state.value.ready)
        assertNotNull(controller.state.value.snapshot)
        controller.submit("已修正") {}
        assertEquals("已修正", controller.state.value.receipt)
    }

    @Test fun forbiddenAndNotFoundClearCachedMemberDetails() {
        for (code in listOf(403, 404)) {
            val controller = controller()
            controller.enter()
            controller.submit("失败") { throw ApiException(code, null, "private") }
            assertNull(controller.state.value.snapshot)
            assertTrue(controller.state.value.blocked)
        }
        assertEquals(4, unavailable)
    }

    @Test fun staleExitCannotCloseNewlySelectedGroup() {
        val deferred = CompletableDeferred<Unit>()
        val controller = controller()
        controller.enter()
        controller.submit("已退出", exit = true) { deferred.await() }
        current = GroupManagementContext(account, "second")
        controller.enter()
        deferred.complete(Unit)
        assertTrue(exits.isEmpty())
        assertEquals("second", controller.state.value.snapshot?.group?.id)
        assertNull(controller.state.value.receipt)
    }

    @Test fun sameGroupReentryWaitsForWriteThenReadsWithoutOldReceipt() {
        val deferred = CompletableDeferred<Unit>()
        var loads = 0
        val controller = controller { loads++; snapshot(it) }
        controller.enter()
        controller.submit("旧回执") { deferred.await() }
        controller.close()
        controller.enter()
        assertTrue(controller.state.value.writing)
        assertEquals(1, loads)
        deferred.complete(Unit)
        assertEquals(2, loads)
        assertTrue(controller.state.value.ready)
        assertNull(controller.state.value.receipt)
    }

    @Test fun sameUserReloginDoesNotReceiveOldWriteOrAuthFailure() {
        val deferred = CompletableDeferred<Unit>()
        val controller = controller()
        controller.enter()
        controller.submit("旧操作") { deferred.await() }
        current = GroupManagementContext(account.copy(accessToken = "test-b"), "first")
        controller.enter()
        deferred.completeExceptionally(ApiException(401, null, "old session"))
        assertTrue(expired.isEmpty())
        assertTrue(controller.state.value.ready)
        assertNull(controller.state.value.error)
    }

    @Test fun currentAuthExpiryClosesProjectionAndSignalsGlobalExpiry() {
        val controller = controller { throw ApiException(401, null, "expired") }
        controller.enter()
        assertEquals(1, expired.size)
        assertNull(controller.state.value.snapshot)
        assertFalse(controller.state.value.ready)
    }

    @Test fun successfulExitClosesOnceAndDoesNotReadAgain() {
        var loads = 0
        val controller = controller { loads++; snapshot(it) }
        controller.enter()
        controller.submit("已退出", exit = true) {}
        assertEquals(listOf("first"), exits)
        assertEquals(1, loads)
        assertFalse(controller.state.value.ready)
    }

    @Test fun wrongGroupResponseFailsClosedAndClosedControllerCannotWrite() {
        var writes = 0
        val controller = controller { snapshot("wrong") }
        controller.enter()
        assertNull(controller.state.value.snapshot)
        assertTrue(snapshots.isEmpty())
        controller.close()
        controller.submit("不可写") { writes++ }
        assertEquals(0, writes)
    }

    @Test fun queuedMutationDoesNotStartAfterItsPageCloses() {
        val dispatcher = QueueDispatcher()
        val queuedScope = CoroutineScope(SupervisorJob() + dispatcher)
        try {
            var writes = 0
            val controller = GroupManagementController(queuedScope, { current }, { snapshot(it) }, {}, {}, {}, {})
            controller.enter()
            dispatcher.drain()
            controller.submit("旧操作") { writes++ }
            controller.close()
            dispatcher.drain()
            assertEquals(0, writes)
        } finally { queuedScope.cancel() }
    }

    @Test fun interruptedCurrentReadAndWriteBothOfferReload() {
        var interrupted = true
        val controller = controller { if (interrupted) throw CancellationException() else snapshot(it) }
        controller.enter()
        assertFalse(controller.state.value.loading)
        assertTrue(controller.state.value.blocked)
        assertNotNull(controller.state.value.error)
        interrupted = false
        controller.refresh()
        assertTrue(controller.state.value.ready)
        controller.submit("未确认") { throw CancellationException() }
        assertFalse(controller.state.value.writing)
        assertTrue(controller.state.value.blocked)
        assertNull(controller.state.value.receipt)
        controller.refresh()
        assertTrue(controller.state.value.ready)
    }

    private class QueueDispatcher : CoroutineDispatcher() {
        private val queue = ArrayDeque<Runnable>()
        override fun dispatch(context: CoroutineContext, block: Runnable) { queue.addLast(block) }
        fun drain() { while (queue.isNotEmpty()) queue.removeFirst().run() }
    }
}
