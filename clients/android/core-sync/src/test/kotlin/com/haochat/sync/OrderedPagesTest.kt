package com.haochat.sync

import kotlin.random.Random
import kotlin.test.*
import kotlinx.coroutines.runBlocking

class OrderedPagesTest {
    @Test fun mixedDeliveryMatchesReferenceAcrossRandomPages() {
        val random = Random(20261219)
        val engine = CursorSyncEngine<Int>()
        val reference = sortedMapOf<Long, Int>()
        var cursor = 0L
        repeat(500) { step ->
            val before = engine.state
            val frozen = before.items.toList()
            val page = List(random.nextInt(35)) { SequencedItem(random.nextLong(-10, 801), random.nextInt()) }
            if (step % 7 == 0) {
                val remove = random.nextLong(1, 801)
                engine.remove(remove)
                reference.remove(remove)
            } else {
                page.filter { it.sequence > 0 }.forEach { reference[it.sequence] = it.value }
                if (step % 2 == 0) {
                    engine.merge(page)
                    cursor = maxOf(cursor, page.maxOfOrNull { it.sequence } ?: 0)
                } else engine.deliver(page)
            }
            assertEquals(cursor, engine.state.cursor)
            assertEquals(reference.map { SequencedItem(it.key, it.value) }, engine.state.items)
            assertEquals(frozen, before.items)
        }
    }

    @Test fun initialHistoryIsNormalizedAndDetached() {
        val input = mutableListOf(SequencedItem(5, "a"), SequencedItem(-1, "ignored"),
            SequencedItem(3, "b"), SequencedItem(5, "c"))
        val engine = CursorSyncEngine(SyncState(2, input, true))
        input.clear()
        assertEquals(listOf("b", "c"), engine.state.items.map { it.value })
        assertTrue(engine.state.connected)
        assertEquals(2L, engine.state.cursor)
    }

    @Test fun largeOrderedAppendAndLateReceiptsPreservePreviousHistory() {
        val engine = CursorSyncEngine<Long>()
        val base = engine.merge((1L..100_000L).map { SequencedItem(it, it) })
        engine.deliver(listOf(SequencedItem(Long.MAX_VALUE, -1L)))
        engine.merge((100_001L..102_000L).map { SequencedItem(it, it) })
        engine.deliver(listOf(SequencedItem(7, -7L), SequencedItem(7, -8L)))
        assertEquals(102_001, engine.state.items.size)
        assertEquals(-8L, engine.state.items[6].value)
        assertEquals(7L, base.items[6].value)
        assertEquals(102_000L, engine.state.cursor)
        assertEquals(Long.MAX_VALUE, engine.state.items.last().sequence)
    }

    @Test fun duplicateShortPageCannotRollbackRecalledContentOrReportCaughtUp() = runBlocking {
        val engine = CursorSyncEngine<String>()
        engine.merge(listOf(SequencedItem(10, "removed")))
        val result = engine.compensate { _, _ -> listOf(SequencedItem(10, "stale")) }
        assertFalse(result.caughtUp)
        assertEquals("removed", engine.state.items.single().value)
        assertTrue(engine.compensate { _, _ -> emptyList() }.caughtUp)
    }

    @Test fun overlappingPageCannotReplaceOlderRevision() = runBlocking {
        val engine = CursorSyncEngine<String>()
        engine.merge(listOf(SequencedItem(5, "new")))
        val result = engine.compensate { _, _ ->
            listOf(SequencedItem(5, "old"), SequencedItem(100, "next"))
        }
        assertTrue(result.caughtUp)
        assertEquals(listOf("new", "next"), engine.state.items.map { it.value })
        assertEquals(100L, engine.state.cursor)
    }
}
