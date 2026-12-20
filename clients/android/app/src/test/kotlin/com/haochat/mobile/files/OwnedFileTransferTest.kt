package com.haochat.mobile.files

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Test
import kotlin.test.*

class OwnedFileTransferTest {
    private var current = true
    private var reads = 0
    private var publishes = 0
    private var cleanups = 0
    private var diagnostics = 0
    private var failure: FileTransferFailure? = null

    private suspend fun run(
        transfer: suspend () -> String = { reads++; "content" },
        publish: (String) -> Unit = { publishes++ },
        cleanup: suspend () -> Boolean = { cleanups++; true },
    ) = runOwnedFileTransfer({ current }, transfer, publish, cleanup,
        { failure = it }, { diagnostics++ })

    @Test fun successfulTransferPublishesOnceAndKeepsTheFile() = runBlocking {
        run()
        assertEquals(1, reads)
        assertEquals(1, publishes)
        assertEquals(0, cleanups)
        assertNull(failure)
    }

    @Test fun obsoletePickerDoesNotOpenOrDeleteTheSelectedDestination() = runBlocking {
        current = false
        run()
        assertEquals(0, reads)
        assertEquals(0, publishes)
        assertEquals(0, cleanups)
    }

    @Test fun lateSuccessCannotOpenAViewerAndCleansItsTemporaryFile() = runBlocking {
        run(transfer = { current = false; "old-content" })
        assertEquals(0, publishes)
        assertEquals(1, cleanups)
        assertNull(failure)
    }

    @Test fun lateFailureCleansOnlyItsOutputWithoutNotifyingTheNewPage() = runBlocking {
        run(transfer = { current = false; throw IOException("synthetic") })
        assertEquals(0, publishes)
        assertEquals(1, cleanups)
        assertNull(failure)
    }

    @Test fun currentFailureIsReportedAfterCleanup() = runBlocking {
        run(transfer = { throw IOException("synthetic") })
        assertEquals(1, cleanups)
        assertEquals(FileTransferFailure.TRANSFER_FAILED, failure)
    }

    @Test fun viewerLaunchFailureCleansTheUnpublishedPreview() = runBlocking {
        run(publish = { throw IllegalStateException("synthetic unavailable viewer") })
        assertEquals(1, cleanups)
        assertEquals(FileTransferFailure.TRANSFER_FAILED, failure)
    }

    @Test fun coroutineCancellationStillCleansButNeverBecomesAnErrorMessage() = runBlocking {
        val job = Job()
        try {
            assertFailsWith<CancellationException> {
                withContext(job) { run(transfer = { job.cancel(); "finished-after-cancel" }) }
            }
        } finally { job.cancel() }
        assertEquals(0, publishes)
        assertEquals(1, cleanups)
        assertNull(failure)
    }

    @Test fun failedCleanupIsDistinctAndDoesNotHideCancellation() = runBlocking {
        assertFailsWith<CancellationException> {
            run(transfer = { throw CancellationException("synthetic") }, cleanup = { cleanups++; false })
        }
        assertEquals(1, diagnostics)
        assertEquals(1, cleanups)
        assertNull(failure)
        run(transfer = { throw IOException("synthetic") }, cleanup = { throw IOException("synthetic cleanup") })
        assertEquals(2, diagnostics)
        assertEquals(FileTransferFailure.CLEANUP_FAILED, failure)
    }

    @Test fun oldVisitCannotBecomeValidWhenTheSameContextReturns() {
        val old = FileTransferVisit { current }
        assertTrue(old.isCurrent())
        current = false
        assertFalse(old.isCurrent())
        old.close()
        current = true
        assertFalse(old.isCurrent())
        assertTrue(FileTransferVisit { current }.isCurrent())
    }
}
