package com.haochat.mobile.location

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Test
import kotlin.test.*

class ForegroundLocationRequestTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val sample = LocationSample(30.0, 120.0, 15.0, 100L)
    private var state = LocationRequestState()
    private val delivered = mutableListOf<LocationSample>()
    private fun controller(acquire: suspend () -> LocationSample = { sample }) =
        ForegroundLocationRequest(scope, acquire) { state = it }

    @After fun close() = scope.cancel()

    @Test fun validPermissionAndAcquisitionDeliverExactlyOnce() {
        var acquisitions = 0
        val request = controller { acquisitions++; sample }
        assertTrue(request.begin({ true }, delivered::add))
        assertTrue(state.locating)
        assertFalse(request.begin({ true }, delivered::add))
        request.permissionResult(true)
        request.permissionResult(true)
        assertEquals(1, acquisitions)
        assertEquals(listOf(sample), delivered)
        assertFalse(state.locating)
    }

    @Test fun denialDoesNotAcquireAndAllowsAnExplicitRetry() {
        var acquisitions = 0
        val request = controller { acquisitions++; sample }
        request.begin({ true }, delivered::add)
        request.permissionResult(false)
        assertEquals(LocationIssue.PERMISSION, state.issue)
        assertEquals(0, acquisitions)
        assertTrue(request.begin({ true }, delivered::add))
        request.permissionResult(true)
        assertEquals(1, acquisitions)
    }

    @Test fun cancelledPermissionCannotBeAppliedToANewAction() {
        var acquisitions = 0
        val request = controller { acquisitions++; sample }
        request.begin({ true }, delivered::add)
        request.cancel()
        assertFalse(request.begin({ true }, delivered::add))
        request.permissionResult(true)
        assertEquals(0, acquisitions)
        assertTrue(delivered.isEmpty())
        assertTrue(request.begin({ true }, delivered::add))
        request.permissionResult(true)
        assertEquals(listOf(sample), delivered)
    }

    @Test fun foregroundCancellationReleasesAcquisitionWithoutAnError() {
        val wait = CompletableDeferred<LocationSample>()
        var released = false
        val request = controller { try { wait.await() } finally { released = true } }
        request.begin({ true }, delivered::add)
        request.permissionResult(true)
        request.cancel()
        assertTrue(released)
        assertEquals(LocationRequestState(), state)
        assertTrue(delivered.isEmpty())
    }

    @Test fun oldNonCancellableAcquisitionCannotDeliverOrClearANewerRequest() = runBlocking {
        val old = CompletableDeferred<LocationSample>()
        val fresh = CompletableDeferred<LocationSample>()
        var calls = 0
        val request = controller { if (calls++ == 0) withContext(NonCancellable) { old.await() } else fresh.await() }
        request.begin({ true }, delivered::add)
        request.permissionResult(true)
        request.cancel()
        assertTrue(request.begin({ true }, delivered::add))
        request.permissionResult(true)
        old.complete(sample)
        assertTrue(state.locating)
        assertTrue(delivered.isEmpty())
        fresh.complete(sample.copy(accuracyMeters = 10.0))
        assertFalse(state.locating)
        assertEquals(10.0, delivered.single().accuracyMeters)
    }

    @Test fun invalidPageAndAcquisitionFailuresCannotExposeOldActionData() {
        var valid = true
        val request = controller { throw LocationUnavailable(LocationIssue.INACCURATE) }
        assertFalse(request.begin({ false }, delivered::add))
        request.begin({ valid }, delivered::add)
        valid = false
        request.permissionResult(true)
        assertEquals(LocationRequestState(), state)
        valid = true
        request.begin({ valid }, delivered::add)
        request.permissionResult(true)
        assertEquals(LocationIssue.INACCURATE, state.issue)
        assertTrue(delivered.isEmpty())
    }
}
