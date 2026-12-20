package com.haochat.mobile.files

import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** A disposed visit never becomes valid again, even when the same account and chat reopen. */
internal class FileTransferVisit(private val matchesContext: () -> Boolean) {
    private val open = AtomicBoolean(true)
    fun isCurrent(): Boolean = open.get() && matchesContext()
    fun close() { open.set(false) }
}

internal enum class FileTransferFailure { TRANSFER_FAILED, CLEANUP_FAILED }

/** Publishes only current results and owns cleanup only after its transfer has started. */
internal suspend fun <T> runOwnedFileTransfer(
    isCurrent: () -> Boolean,
    transfer: suspend () -> T,
    publish: (T) -> Unit,
    cleanup: suspend () -> Boolean,
    onFailure: (FileTransferFailure) -> Unit,
    onCleanupFailure: () -> Unit,
) {
    var started = false
    var completed = false
    var failed = false
    try {
        coroutineContext.ensureActive()
        if (!isCurrent()) return
        started = true
        val result = transfer()
        coroutineContext.ensureActive()
        if (!isCurrent()) return
        publish(result)
        completed = true
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        failed = true
    } finally {
        var cleaned = true
        if (started && !completed) {
            cleaned = withContext(NonCancellable) { runCatching { cleanup() }.getOrDefault(false) }
            if (!cleaned) runCatching(onCleanupFailure)
        }
        if (failed && isCurrent()) onFailure(
            if (cleaned) FileTransferFailure.TRANSFER_FAILED else FileTransferFailure.CLEANUP_FAILED)
    }
}
