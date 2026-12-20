package com.haochat.mobile.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** One explicit foreground request. Completion, cancellation and timeout all remove the listener. */
@SuppressLint("MissingPermission")
internal suspend fun currentLocation(context: Context): LocationSample = withContext(Dispatchers.Main.immediate) {
    val granted = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION).any {
        context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
    }
    if (!granted) throw LocationUnavailable(LocationIssue.PERMISSION)
    val manager = context.getSystemService(LocationManager::class.java) ?: throw LocationUnavailable(LocationIssue.UNAVAILABLE)
    val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).filter {
        try { manager.isProviderEnabled(it) } catch (_: IllegalArgumentException) { false }
    }
    if (providers.isEmpty()) throw LocationUnavailable(LocationIssue.DISABLED)
    var lastIssue = LocationIssue.TIMEOUT
    val cached = providers.mapNotNull { provider ->
        try { manager.getLastKnownLocation(provider)?.sample() } catch (_: SecurityException) { null }
    }.filter { sample ->
        val issue = sample.issue(SystemClock.elapsedRealtimeNanos())
        if (issue != null) lastIssue = issue
        issue == null
    }.maxByOrNull { it.elapsedNanos }
    if (cached != null) return@withContext cached
    withTimeoutOrNull(12_000L) {
        suspendCancellableCoroutine { continuation ->
            val listening = mutableSetOf<String>()
            lateinit var listener: LocationListener
            fun release() {
                try { manager.removeUpdates(listener) } catch (_: SecurityException) { /* Permission can be revoked. */ }
            }
            listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    if (!continuation.isActive) return
                    val sample = location.sample()
                    val issue = sample.issue(SystemClock.elapsedRealtimeNanos())
                    if (issue == null) {
                        release()
                        continuation.resume(sample)
                    } else lastIssue = issue
                }
                override fun onProviderDisabled(provider: String) {
                    listening.remove(provider)
                    if (listening.isEmpty() && continuation.isActive) {
                        release()
                        continuation.resumeWithException(LocationUnavailable(LocationIssue.DISABLED))
                    }
                }
                override fun onProviderEnabled(provider: String) = Unit
                @Deprecated("Legacy Android callback")
                override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
            }
            continuation.invokeOnCancellation { release() }
            providers.forEach { provider ->
                if (continuation.isActive) {
                    try {
                        manager.requestLocationUpdates(provider, 1000L, 0f, listener, Looper.getMainLooper())
                        listening.add(provider)
                    } catch (_: SecurityException) { lastIssue = LocationIssue.PERMISSION }
                    catch (_: IllegalArgumentException) { lastIssue = LocationIssue.UNAVAILABLE }
                }
            }
            if (listening.isEmpty() && continuation.isActive) {
                release()
                continuation.resumeWithException(LocationUnavailable(lastIssue))
            }
        }
    } ?: throw LocationUnavailable(lastIssue)
}

private fun Location.sample() = LocationSample(latitude, longitude,
    if (hasAccuracy()) accuracy.toDouble() else Double.NaN, elapsedRealtimeNanos)
