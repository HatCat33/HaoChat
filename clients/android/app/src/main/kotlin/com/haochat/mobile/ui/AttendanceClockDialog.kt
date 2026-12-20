package com.haochat.mobile.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.annotation.RequiresPermission
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.haochat.mobile.FieldLocationRequest
import com.haochat.mobile.validateAttendanceClock
import kotlinx.coroutines.Job
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

internal data class AttendanceClockInput(
    val clockType: String,
    val method: String,
    val wifiIdentifier: String?,
    val latitude: Double?,
    val longitude: Double?,
    val locationLabel: String?,
    val note: String,
    val privacyAcknowledged: Boolean,
)

internal enum class LocationRequestStrategy { LEGACY_SINGLE_UPDATE, CURRENT_LOCATION }

internal fun locationRequestStrategy(apiLevel: Int): LocationRequestStrategy =
    if (apiLevel >= 30) LocationRequestStrategy.CURRENT_LOCATION else LocationRequestStrategy.LEGACY_SINGLE_UPDATE

@Composable
internal fun AttendanceClockDialog(
    available: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (AttendanceClockInput) -> Unit,
    onError: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var clockType by remember { mutableStateOf("IN") }
    var method by remember { mutableStateOf("WIFI") }
    var wifi by remember { mutableStateOf("") }
    var locationLabel by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var privacy by remember { mutableStateOf(false) }
    var location by remember { mutableStateOf<Location?>(null) }
    var locating by remember { mutableStateOf(false) }

    val requests = remember { FieldLocationRequest() }
    var job by remember { mutableStateOf<Job?>(null) }
    var permissionTicket by remember { mutableStateOf<Long?>(null) }

    fun clearLocation() {
        requests.cancel()
        job?.cancel()
        job = null
        permissionTicket = null
        locating = false
        location = null
    }

    DisposableEffect(Unit) { onDispose { clearLocation() } }
    LaunchedEffect(available) { if (!available) clearLocation() }

    fun consent(value: Boolean) {
        privacy = value
        if (!value) clearLocation()
    }

    fun locate(ticket: Long) {
        if (!requests.current(ticket, method, privacy)) return
        job = scope.launch {
            try {
                val result = currentLocation(context)
                if (!requests.current(ticket, method, privacy)) return@launch
                if (result == null) onError("无法获取当前位置，请检查系统定位开关后重试") else location = result
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (_: Exception) {
                if (requests.current(ticket, method, privacy)) onError("定位暂不可用，请稍后重试")
            } finally {
                if (requests.current(ticket, method, privacy)) {
                    requests.cancel()
                    locating = false
                }
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val ticket = permissionTicket ?: return@rememberLauncherForActivityResult
        permissionTicket = null
        if (!requests.current(ticket, method, privacy)) return@rememberLauncherForActivityResult
        if (grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true) locate(ticket)
        else {
            clearLocation()
            onError("外勤打卡需要你主动授权一次性定位")
        }
    }
    val input = AttendanceClockInput(clockType, method, wifi.trim().takeIf { method == "WIFI" },
        location?.latitude.takeIf { method == "FIELD" }, location?.longitude.takeIf { method == "FIELD" },
        locationLabel.trim().takeIf { method == "FIELD" }, note.trim(), method == "FIELD" && privacy)
    val issue = if (!available) "考勤数据暂不可用，请稍后刷新" else with(input) {
        validateAttendanceClock(clockType, method, wifiIdentifier, latitude, longitude, locationLabel, privacyAcknowledged)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("考勤打卡") },
        text = {
            Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("打卡类型")
                Row {
                    listOf("IN" to "上班", "OUT" to "下班").forEach { option ->
                        FilterChip(clockType == option.first, { clockType = option.first }, { Text(option.second) },
                            modifier = Modifier.padding(end = 8.dp))
                    }
                }
                Text("打卡方式")
                Row {
                    listOf("WIFI" to "企业 Wi-Fi", "FIELD" to "外勤定位").forEach { option ->
                        FilterChip(method == option.first, {
                            if (method != option.first) {
                                consent(false)
                                method = option.first
                                locationLabel = ""
                                wifi = ""
                            }
                        }, { Text(option.second) }, modifier = Modifier.padding(end = 8.dp))
                    }
                }
                if (method == "WIFI") {
                    OutlinedTextField(wifi, { wifi = it.take(120) }, Modifier.fillMaxWidth(),
                        label = { Text("企业 Wi-Fi 标识") },
                        supportingText = { Text("由企业提供；应用不会在后台扫描 Wi-Fi") }, singleLine = true)
                } else {
                    Row(Modifier.fillMaxWidth().clickable { consent(!privacy) }) {
                        Checkbox(privacy, ::consent)
                        Text("我已了解：仅在本次打卡获取位置，并按企业考勤规则保存经纬度和地点说明。",
                            modifier = Modifier.padding(top = 10.dp))
                    }
                    OutlinedButton({
                        val ticket = requests.begin(method, privacy) ?: return@OutlinedButton
                        locating = true
                        location = null
                        if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                            context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                            locate(ticket)
                        } else {
                            permissionTicket = ticket
                            try {
                                permissionLauncher.launch(arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION,
                                ))
                            } catch (_: Exception) {
                                clearLocation()
                                onError("无法请求位置权限，请检查系统设置")
                            }
                        }
                    }, enabled = !locating && privacy && available, modifier = Modifier.fillMaxWidth()) {
                        Text(if (locating) "正在获取位置…" else if (location == null) "获取当前位置" else "重新获取位置")
                    }
                    location?.let { Text("位置已获取：%.6f, %.6f".format(it.latitude, it.longitude)) }
                    OutlinedTextField(locationLabel, { locationLabel = it.take(200) }, Modifier.fillMaxWidth(),
                        label = { Text("外勤地点说明") }, placeholder = { Text("例如：客户现场") })
                }
                OutlinedTextField(note, { note = it.take(500) }, Modifier.fillMaxWidth(),
                    label = { Text("备注（选填）") }, maxLines = 3)
            }
        },
        confirmButton = {
            Column {
                issue?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                Button({ onSubmit(input) }, enabled = issue == null && !locating) { Text("确认打卡") }
            }
        },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

private suspend fun currentLocation(context: Context): Location? = withTimeoutOrNull(15_000) {
    suspendCancellableCoroutine { continuation ->
        val hasLocationPermission =
            context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasLocationPermission) {
            if (continuation.isActive) continuation.resume(null)
            return@suspendCancellableCoroutine
        }
        val manager = context.getSystemService(LocationManager::class.java)
        val provider = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .firstOrNull { runCatching { manager.isProviderEnabled(it) }.getOrDefault(false) }
        if (provider == null) {
            if (continuation.isActive) continuation.resume(null)
            return@suspendCancellableCoroutine
        }
        try {
            val strategy = locationRequestStrategy(Build.VERSION.SDK_INT)
            if (Build.VERSION.SDK_INT >= 30 && strategy == LocationRequestStrategy.CURRENT_LOCATION) {
                val signal = requestCurrentLocation(context, manager, provider) {
                    if (continuation.isActive) continuation.resume(it)
                }
                continuation.invokeOnCancellation { signal.cancel() }
            } else {
                requestLegacySingleLocation(manager, provider) { location ->
                    if (continuation.isActive) continuation.resume(location)
                }.also { listener ->
                    continuation.invokeOnCancellation { manager.removeUpdates(listener) }
                }
            }
        } catch (_: SecurityException) {
            if (continuation.isActive) continuation.resume(null)
        }
    }
}

@RequiresApi(30)
@RequiresPermission(anyOf = [Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION])
private fun requestCurrentLocation(
    context: Context,
    manager: LocationManager,
    provider: String,
    onResult: (Location?) -> Unit,
): CancellationSignal = CancellationSignal().also { signal ->
    manager.getCurrentLocation(provider, signal, context.mainExecutor, onResult)
}

@Suppress("DEPRECATION") // API 26–29 have no getCurrentLocation; this is the bounded platform fallback.
@RequiresPermission(anyOf = [Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION])
private fun requestLegacySingleLocation(
    manager: LocationManager,
    provider: String,
    onResult: (Location) -> Unit,
): LocationListener {
    val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            manager.removeUpdates(this)
            onResult(location)
        }
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        override fun onProviderEnabled(provider: String) = Unit
        override fun onProviderDisabled(provider: String) = Unit
    }
    manager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
    return listener
}
