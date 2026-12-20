package com.haochat.mobile.ui

import kotlinx.coroutines.*
import org.junit.Test
import kotlin.test.*

class ChatMediaReadTest {
    private val file = PendingMedia("file", "text/plain", byteArrayOf(1))
    private class Harness(scope: CoroutineScope) {
        var valid = true
        var busy = false
        var errors = 0
        var cleanups = 0
        val results = mutableListOf<PendingMedia>()
        val reader = ChatMediaRead(scope, { valid }, { busy = it }, { results.add(it) }, { errors++ })
        fun start(block: suspend () -> PendingMedia) = reader.start({ cleanups++ }, block)
    }

    @Test fun cancellationBeforeExecutionStillRemovesCapture() = runBlocking {
        val h = Harness(this)
        h.start { error("never") }
        h.reader.cancel()
        yield()
        assertFalse(h.busy)
        assertEquals(1, h.cleanups)
        assertEquals(0, h.errors)
    }

    @Test fun oldResultCannotReplaceAnotherPickerOrClearItsBusyState() = runBlocking {
        val h = Harness(this)
        val first = CompletableDeferred<PendingMedia>()
        val second = CompletableDeferred<PendingMedia>()
        h.start { withContext(NonCancellable) { first.await() } }
        yield()
        h.reader.cancel()
        h.start { second.await() }
        first.complete(file)
        yield()
        assertTrue(h.busy)
        assertTrue(h.results.isEmpty())
        second.complete(file.copy(name = "new"))
        yield()
        assertEquals("new", h.results.single().name)
        assertEquals(2, h.cleanups)
        assertFalse(h.busy)
    }

    @Test fun failureAndLostVisitDoNotExposeOldContent() = runBlocking {
        val h = Harness(this)
        h.start { error("provider") }
        yield()
        assertEquals(1, h.errors)
        h.start { h.valid = false; file }
        yield()
        h.start { error("stale") }
        assertEquals(1, h.errors)
        assertEquals(3, h.cleanups)
        assertTrue(h.results.isEmpty())
        assertFalse(h.busy)
    }

    @Test fun repeatedTapDoesNotLaunchTwoReads() = runBlocking {
        val h = Harness(this)
        h.start { file }
        h.start { error("duplicate") }
        yield()
        assertEquals(listOf(file), h.results)
        assertEquals(2, h.cleanups)
        assertEquals(0, h.errors)
    }
}
