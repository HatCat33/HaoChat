package com.haochat.sync

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.async
import kotlinx.coroutines.supervisorScope

/** Platform-neutral ordered cursor used by Android now and an eventual iOS adapter. */
data class SequencedItem<T>(val sequence: Long, val value: T)

data class SyncState<T>(
    val cursor: Long = 0,
    val items: List<SequencedItem<T>> = emptyList(),
    val connected: Boolean = false,
)

class CursorSyncEngine<T>(initial: SyncState<T> = SyncState()) {
    var state: SyncState<T> = initial.copy(items = orderedPage(initial.items))
        private set

    fun connectionChanged(connected: Boolean) {
        state = state.copy(connected = connected)
    }

    /** Only a server page proves that all visible records up to its end were fetched. */
    fun merge(incoming: Iterable<SequencedItem<T>>): SyncState<T> {
        val page = orderedPage(incoming)
        if (page.isEmpty()) return state
        state = state.copy(
            items = mergeOrdered(state.items, page),
            cursor = maxOf(state.cursor, page.last().sequence),
        )
        return state
    }

    /** Send receipts and revisions can arrive before an earlier page. Never advance the read cursor. */
    fun deliver(incoming: Iterable<SequencedItem<T>>): SyncState<T> {
        val page = orderedPage(incoming)
        if (page.isNotEmpty()) state = state.copy(items = mergeOrdered(state.items, page))
        return state
    }

    fun remove(sequence: Long) {
        val index = state.items.binarySearchBy(sequence) { it.sequence }
        if (index < 0) return
        state = state.copy(items = ArrayList(state.items).apply { removeAt(index) })
    }

    fun clear() {
        state = SyncState()
    }
}

data class CompensationResult(val pagesFetched: Int, val caughtUp: Boolean)

/** Pulls bounded cursor pages until the server returns a short page; a stalled cursor stops safely. */
suspend fun <T> CursorSyncEngine<T>.compensate(
    pageSize: Int = 100,
    maximumPages: Int = 20,
    fetch: suspend (afterSequence: Long, limit: Int) -> List<SequencedItem<T>>,
): CompensationResult {
    require(pageSize > 0) { "pageSize must be positive" }
    require(maximumPages > 0) { "maximumPages must be positive" }
    repeat(maximumPages) { pageIndex ->
        val previousCursor = state.cursor
        val page = fetch(previousCursor, pageSize)
        if (page.isEmpty()) return CompensationResult(pageIndex + 1, caughtUp = true)
        val fresh = page.filter { it.sequence > previousCursor }
        if (fresh.isEmpty()) return CompensationResult(pageIndex + 1, caughtUp = false)
        merge(fresh)
        if (page.size < pageSize) return CompensationResult(pageIndex + 1, caughtUp = true)
    }
    return CompensationResult(maximumPages, caughtUp = false)
}

class ReconnectBackoff(
    private val initialMillis: Long = 1_000,
    private val maximumMillis: Long = 30_000,
) {
    private var attempt = 0

    fun nextDelayMillis(): Long {
        val multiplier = 1L shl attempt.coerceAtMost(20)
        val delay = (initialMillis * multiplier).coerceAtMost(maximumMillis)
        attempt++
        return delay
    }

    fun reset() { attempt = 0 }
}

/** A waiting request refreshes only if the rejected token is still current after it acquires the refresh lock. */
object TokenRefreshPolicy {
    fun shouldRefresh(rejectedAccessToken: String?, currentAccessToken: String?): Boolean =
        rejectedAccessToken == null || rejectedAccessToken == currentAccessToken
}

object SessionLifecyclePolicy {
    fun shouldEnableBackgroundSync(hasSession: Boolean): Boolean = hasSession

    fun shouldKeepRealtimeConnected(hasSession: Boolean, appInForeground: Boolean): Boolean =
        hasSession && appInForeground

    fun shouldRequestNotificationPermission(
        apiLevel: Int,
        hasSession: Boolean,
        permissionGranted: Boolean,
        requestedBefore: Boolean,
    ): Boolean = apiLevel >= 33 && hasSession && !permissionGranted && !requestedBefore

    fun shouldReturnToLogin(status: Int, refreshSucceeded: Boolean): Boolean =
        status == 401 && !refreshSucceeded

    /** Transient network/5xx refresh failures keep the encrypted session so a later retry can recover. */
    fun shouldClearSessionAfterRefreshFailure(status: Int?): Boolean = status == 401
}

class SingleFlightRefresh {
    private val mutex = Mutex()

    suspend fun run(
        rejectedAccessToken: String?,
        currentAccessToken: () -> String?,
        refresh: suspend () -> Unit,
    ) = mutex.withLock {
        if (TokenRefreshPolicy.shouldRefresh(rejectedAccessToken, currentAccessToken())) refresh()
    }
}

/** Keeps one failed parallel request from cancelling the caller before it can handle the failure. */
suspend fun <A, B, C> supervisedTriple(
    first: suspend () -> A,
    second: suspend () -> B,
    third: suspend () -> C,
): Triple<A, B, C> = supervisorScope {
    val a = async { first() }
    val b = async { second() }
    val c = async { third() }
    Triple(a.await(), b.await(), c.await())
}
