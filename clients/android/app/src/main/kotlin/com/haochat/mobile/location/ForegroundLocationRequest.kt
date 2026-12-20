package com.haochat.mobile.location

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal data class LocationRequestState(val locating: Boolean = false, val issue: LocationIssue? = null)

/** Binds an OS permission result and one acquisition to the exact foreground action that requested them. */
internal class ForegroundLocationRequest(
    private val scope: CoroutineScope,
    private val acquire: suspend () -> LocationSample,
    private val update: (LocationRequestState) -> Unit,
) {
    private class Request(val valid: () -> Boolean, val deliver: (LocationSample) -> Unit)
    private var active: Request? = null
    private var permissionRequest: Request? = null
    private var acquisition: Job? = null

    fun begin(valid: () -> Boolean, deliver: (LocationSample) -> Unit): Boolean {
        // The OS callback has no request ID. Do not reuse its slot until the previous result is consumed.
        if (active != null || permissionRequest != null || !valid()) return false
        val request = Request(valid, deliver)
        active = request
        permissionRequest = request
        update(LocationRequestState(locating = true))
        return true
    }

    fun permissionResult(granted: Boolean) {
        val request = permissionRequest ?: return
        permissionRequest = null
        if (active !== request) return
        if (!request.valid()) return cancel()
        if (!granted) {
            active = null
            update(LocationRequestState(issue = LocationIssue.PERMISSION))
            return
        }
        acquisition = scope.launch {
            var issue: LocationIssue? = null
            try {
                val location = acquire()
                if (active === request && request.valid()) request.deliver(location)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                issue = (failure as? LocationUnavailable)?.issue ?: LocationIssue.UNAVAILABLE
            } finally {
                if (active === request) {
                    active = null
                    update(LocationRequestState(issue = if (request.valid()) issue else null))
                }
            }
        }
    }

    fun cancel() {
        active = null
        acquisition?.cancel()
        acquisition = null
        update(LocationRequestState())
    }
}
