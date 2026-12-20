package com.haochat.sync

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.test.assertFailsWith
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive

class CursorSyncEngineTest {
    @Test fun `missing revision removes stale text without changing watermark`() {
        val engine = CursorSyncEngine<String>()
        engine.merge(listOf(SequencedItem(42, "old")))
        engine.remove(42)
        assertEquals(42L, engine.state.cursor)
        assertTrue(engine.state.items.isEmpty())
    }

    @Test fun `receipt ahead of server page cannot suppress missing messages`() = runBlocking {
        val engine = CursorSyncEngine<String>()
        engine.merge(listOf(SequencedItem(100, "before")))
        engine.deliver(listOf(SequencedItem(102, "my receipt")))
        assertEquals(100L, engine.state.cursor)
        val result = engine.compensate(pageSize = 1) { cursor, _ -> when (cursor) {
            100L -> listOf(SequencedItem(101, "other sender"))
            101L -> listOf(SequencedItem(102, "confirmed"))
            else -> emptyList()
        } }
        assertEquals(3, result.pagesFetched)
        engine.deliver(listOf(SequencedItem(100, "recalled")))
        assertEquals(102L, engine.state.cursor)
        assertEquals(listOf("recalled", "other sender", "confirmed"), engine.state.items.map { it.value })
    }

    @Test fun `retention gap advances only to authoritative page end`() {
        val engine = CursorSyncEngine<Int>()
        engine.deliver(listOf(SequencedItem(140, 140)))
        engine.merge(listOf(SequencedItem(95, 95), SequencedItem(100, 100)))
        assertEquals(100L, engine.state.cursor)
    }

    @Test
    fun `orders deduplicates and advances cursor`() {
        val engine = CursorSyncEngine<String>()
        engine.merge(listOf(SequencedItem(3, "three"), SequencedItem(1, "one")))
        val state = engine.merge(listOf(SequencedItem(3, "new-three"), SequencedItem(2, "two")))

        assertEquals(listOf(1L, 2L, 3L), state.items.map { it.sequence })
        assertEquals("new-three", state.items.last().value)
        assertEquals(3, state.cursor)
    }

    @Test
    fun `connection recovery preserves cursor for compensation`() {
        val engine = CursorSyncEngine<String>()
        engine.merge(listOf(SequencedItem(7, "before disconnect")))
        engine.connectionChanged(false)
        assertFalse(engine.state.connected)
        assertEquals(7, engine.state.cursor)
        engine.connectionChanged(true)
        assertTrue(engine.state.connected)
    }

    @Test
    fun `backoff is exponential capped and resettable`() {
        val backoff = ReconnectBackoff(100, 350)
        assertEquals(listOf(100L, 200L, 350L, 350L), List(4) { backoff.nextDelayMillis() })
        backoff.reset()
        assertEquals(100, backoff.nextDelayMillis())
    }

    @Test
    fun `waiting request skips refresh after another request rotated token`() {
        assertTrue(TokenRefreshPolicy.shouldRefresh("token-a", "token-a"))
        assertFalse(TokenRefreshPolicy.shouldRefresh("token-a", "token-b"))
    }

    @Test
    fun `concurrent rejected requests perform one refresh`() = runBlocking {
        val gate = SingleFlightRefresh()
        var current = "token-a"
        var refreshes = 0
        List(12) {
            async {
                gate.run("token-a", { current }) {
                    delay(10)
                    refreshes++
                    current = "token-b"
                }
            }
        }.awaitAll()
        assertEquals(1, refreshes)
        assertEquals("token-b", current)
    }

    @Test
    fun `limited stream copies exact content and rejects overflow`() {
        val output = ByteArrayOutputStream()
        assertEquals(4, copyLimited(ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)), output, 4))
        assertEquals(listOf<Byte>(1, 2, 3, 4), output.toByteArray().toList())

        assertFailsWith<StreamLimitExceededException> {
            copyLimited(ByteArrayInputStream(ByteArray(5)), ByteArrayOutputStream(), 4)
        }
    }

    @Test
    fun `compensation follows cursor through all pages`() = runBlocking {
        val engine = CursorSyncEngine<String>()
        val source = (1L..205L).map { SequencedItem(it, "message-$it") }

        val result = engine.compensate(pageSize = 100) { cursor, limit ->
            source.filter { it.sequence > cursor }.take(limit)
        }

        assertEquals(3, result.pagesFetched)
        assertTrue(result.caughtUp)
        assertEquals(205, engine.state.cursor)
        assertEquals(205, engine.state.items.size)
    }

    @Test
    fun `compensation stops when a full duplicate page cannot advance cursor`() = runBlocking {
        val engine = CursorSyncEngine<String>()
        engine.merge(listOf(SequencedItem(10, "existing")))

        val result = engine.compensate(pageSize = 2) { _, _ ->
            listOf(SequencedItem(9, "old"), SequencedItem(10, "duplicate"))
        }

        assertEquals(1, result.pagesFetched)
        assertFalse(result.caughtUp)
        assertEquals(10, engine.state.cursor)
    }

    @Test
    fun `background recovery requires a session and terminal 401 returns to login`() {
        assertFalse(SessionLifecyclePolicy.shouldEnableBackgroundSync(false))
        assertTrue(SessionLifecyclePolicy.shouldEnableBackgroundSync(true))
        assertFalse(SessionLifecyclePolicy.shouldKeepRealtimeConnected(false, appInForeground = true))
        assertFalse(SessionLifecyclePolicy.shouldKeepRealtimeConnected(true, appInForeground = false))
        assertTrue(SessionLifecyclePolicy.shouldKeepRealtimeConnected(true, appInForeground = true))
        assertFalse(SessionLifecyclePolicy.shouldRequestNotificationPermission(32, true, false, false))
        assertFalse(SessionLifecyclePolicy.shouldRequestNotificationPermission(35, false, false, false))
        assertFalse(SessionLifecyclePolicy.shouldRequestNotificationPermission(35, true, true, false))
        assertFalse(SessionLifecyclePolicy.shouldRequestNotificationPermission(35, true, false, true))
        assertTrue(SessionLifecyclePolicy.shouldRequestNotificationPermission(35, true, false, false))
        assertTrue(SessionLifecyclePolicy.shouldReturnToLogin(401, refreshSucceeded = false))
        assertFalse(SessionLifecyclePolicy.shouldReturnToLogin(401, refreshSucceeded = true))
        assertFalse(SessionLifecyclePolicy.shouldReturnToLogin(503, refreshSucceeded = false))
        assertTrue(SessionLifecyclePolicy.shouldClearSessionAfterRefreshFailure(401))
        assertFalse(SessionLifecyclePolicy.shouldClearSessionAfterRefreshFailure(503))
        assertFalse(SessionLifecyclePolicy.shouldClearSessionAfterRefreshFailure(null))
    }

    @Test
    fun `notification permission policy covers every supported api level`() {
        (26..32).forEach { apiLevel ->
            assertFalse(
                SessionLifecyclePolicy.shouldRequestNotificationPermission(
                    apiLevel = apiLevel,
                    hasSession = true,
                    permissionGranted = false,
                    requestedBefore = false,
                ),
                "API $apiLevel must not request a runtime notification permission",
            )
        }
        (33..35).forEach { apiLevel ->
            assertTrue(
                SessionLifecyclePolicy.shouldRequestNotificationPermission(
                    apiLevel = apiLevel,
                    hasSession = true,
                    permissionGranted = false,
                    requestedBefore = false,
                ),
                "API $apiLevel should request once after login",
            )
            assertFalse(SessionLifecyclePolicy.shouldRequestNotificationPermission(apiLevel, false, false, false))
            assertFalse(SessionLifecyclePolicy.shouldRequestNotificationPermission(apiLevel, true, true, false))
            assertFalse(SessionLifecyclePolicy.shouldRequestNotificationPermission(apiLevel, true, false, true))
        }
    }

    @Test
    fun `parallel home load failure remains catchable without cancelling caller`() = runBlocking {
        val failure = runCatching {
            supervisedTriple(
                first = { "conversations" },
                second = { throw java.net.ConnectException("offline") },
                third = { "directory" },
            )
        }.exceptionOrNull()

        assertTrue(failure is java.net.ConnectException)
        assertTrue(currentCoroutineContext().isActive)
    }
}
