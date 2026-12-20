package com.haochat.mobile.files

import java.util.concurrent.atomic.AtomicBoolean

/** One bounded process-local health flag; accepts no file, account or exception payload. */
internal class FileTransferDiagnostics {
    private val cleanupFailed = AtomicBoolean(false)

    fun recordCleanupFailure() { cleanupFailed.set(true) }

    /** For development inspection; this is not persisted audit history. */
    fun snapshot(): FileTransferFailure? = if (cleanupFailed.get()) FileTransferFailure.CLEANUP_FAILED else null

    companion object {
        val process = FileTransferDiagnostics()
    }
}
