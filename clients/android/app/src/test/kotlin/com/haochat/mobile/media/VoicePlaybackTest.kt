package com.haochat.mobile.media

import java.io.File
import kotlinx.coroutines.*
import org.junit.Test
import kotlin.test.*

class VoicePlaybackTest {
    private class Harness(scope: CoroutineScope) {
        var valid = true
        var heard = 0
        var failures = 0
        var state = VoiceProgress()
        var ready: () -> Unit = {}
        var ended: () -> Unit = {}
        var failed: (Throwable) -> Unit = {}
        val controller = VoicePlayback(scope, {}, { PlaybackPosition(1700, 5000) },
            { _, start, finish, error -> ready = start; ended = finish; failed = error }, { state = it })
        fun tap(id: String = "one", resolve: suspend () -> File = { File("unused") }) {
            controller.toggle(id, { valid }, resolve, { heard++ }, { _, _ -> failures++ })
        }
    }

    @Test fun secondTapCancelsLoadingAndDoesNotMarkHeard() = runBlocking {
        val player = Harness(this)
        val pending = CompletableDeferred<File>()
        player.tap { withContext(NonCancellable) { pending.await() } }
        yield()
        assertEquals("one", player.state.loading)
        player.tap()
        pending.complete(File("unused"))
        yield()
        assertEquals(VoiceProgress(), player.state)
        assertEquals(0, player.heard)
    }

    @Test fun callbacksBelongToTheCurrentPlaybackOnly() = runBlocking {
        val player = Harness(this)
        player.tap()
        yield()
        val oldStart = player.ready
        val oldEnd = player.ended
        val oldError = player.failed
        player.tap("two")
        yield()
        oldStart()
        assertEquals(0, player.heard)
        player.ready()
        oldEnd()
        oldError(Exception())
        assertEquals(1, player.heard)
        assertEquals("two", player.state.playing)
        assertEquals(1, player.state.position?.seconds)
        assertEquals(0, player.failures)
        player.ended()
        assertEquals(VoiceProgress(), player.state)
    }

    @Test fun revokedPlaybackDoesNotStartAndPlaybackErrorClearsState() = runBlocking {
        val player = Harness(this)
        player.tap()
        yield()
        player.valid = false
        player.ready()
        assertEquals(VoiceProgress(), player.state)
        player.valid = true
        player.tap("two")
        yield()
        player.failed(Exception())
        assertEquals(1, player.failures)
        assertEquals(0, player.heard)
        assertEquals(VoiceProgress(), player.state)
    }

    @Test fun progressIsBoundedAndUsesActualPlayerPosition() {
        assertEquals(0f, PlaybackPosition(3, 0).fraction)
        assertEquals(0f, PlaybackPosition(-1, 10).fraction)
        assertEquals(1f, PlaybackPosition(20, 10).fraction)
        assertEquals(0.5f, PlaybackPosition(5, 10).fraction)
    }
}
