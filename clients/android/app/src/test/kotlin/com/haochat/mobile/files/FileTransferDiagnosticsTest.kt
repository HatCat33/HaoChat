package com.haochat.mobile.files

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class FileTransferDiagnosticsTest {
    @Test fun oldVisitCleanupFailureIsInspectableWithoutNotifyingTheNewPage() = runBlocking {
        val health = FileTransferDiagnostics()
        var current = true
        var shown: FileTransferFailure? = null
        runOwnedFileTransfer(
            { current }, { current = false; throw IOException("synthetic private payload") },
            {}, { false }, { shown = it }, health::recordCleanupFailure,
        )
        assertNull(shown)
        assertEquals(FileTransferFailure.CLEANUP_FAILED, health.snapshot())
    }

    @Test fun cancelledTransferRetainsCancellationAndOnlyTheCleanupCategory() = runBlocking {
        val health = FileTransferDiagnostics()
        var shown: FileTransferFailure? = null
        assertFailsWith<CancellationException> {
            runOwnedFileTransfer(
                { true }, { throw CancellationException("synthetic cancellation") },
                {}, { throw IOException("synthetic cleanup payload") }, { shown = it }, health::recordCleanupFailure,
            )
        }
        assertNull(shown)
        assertEquals(FileTransferFailure.CLEANUP_FAILED, health.snapshot())
    }

    @Test fun successfulAndCleanedFailedTransfersDoNotRecordCleanupFailure() = runBlocking {
        val health = FileTransferDiagnostics()
        var shown: FileTransferFailure? = null
        runOwnedFileTransfer({ true }, { "content" }, {}, { true }, { shown = it }, health::recordCleanupFailure)
        assertNull(health.snapshot())
        runOwnedFileTransfer<String>({ true }, { throw IOException("synthetic") }, {}, { true },
            { shown = it }, health::recordCleanupFailure)
        assertEquals(FileTransferFailure.TRANSFER_FAILED, shown)
        assertNull(health.snapshot())
    }
}
