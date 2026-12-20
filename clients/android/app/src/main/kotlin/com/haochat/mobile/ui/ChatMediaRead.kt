package com.haochat.mobile.ui

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** One picker visit. Cancellation never waits for a blocking content provider on the UI thread. */
internal class ChatMediaRead(
    private val scope: CoroutineScope,
    private val current: () -> Boolean,
    private val busy: (Boolean) -> Unit,
    private val result: (PendingMedia) -> Unit,
    private val failed: () -> Unit,
) {
    private var generation = 0L
    private var active: Job? = null

    fun cancel() {
        generation++
        active?.cancel()
        active = null
        busy(false)
    }

    fun start(cleanup: () -> Unit = {}, read: suspend () -> PendingMedia) {
        if (active != null || !current()) {
            cleanup()
            return
        }
        val ticket = ++generation
        busy(true)
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val media = read()
                if (generation == ticket && current()) result(media)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (generation == ticket && current()) failed()
            } finally {
                if (generation == ticket) {
                    active = null
                    busy(false)
                }
            }
        }
        active = job
        job.invokeOnCompletion { cleanup() }
        if (!job.start() && generation == ticket) cancel()
    }
}
