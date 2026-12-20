package com.haochat.mobile.ui

import android.Manifest
import android.net.Network
import android.os.Handler
import android.os.Looper
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.haochat.mobile.media.rtcNetworkState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.haochat.mobile.RtcPreflightUiState
import com.haochat.mobile.media.RtcMediaMode

@Composable
internal fun RtcPreflightDialog(
    preflight: RtcPreflightUiState,
    onDismiss: () -> Unit,
    onContinue: () -> Unit,
) {
    val context = LocalContext.current
    var generation by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(context, lifecycle) {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { generation++ }
            override fun onLost(network: Network) { generation++ }
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) { generation++ }
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) generation++
        }
        lifecycle.addObserver(observer)
        val subscribed = manager != null && runCatching {
            manager.registerDefaultNetworkCallback(callback, Handler(Looper.getMainLooper()))
        }.isSuccess
        onDispose {
            lifecycle.removeObserver(observer)
            if (subscribed) runCatching { manager?.unregisterNetworkCallback(callback) }
        }
    }
    val permissions = remember(preflight.mode) {
        buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (preflight.mode == RtcMediaMode.VIDEO) add(Manifest.permission.CAMERA)
        }.toTypedArray()
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        generation++
    }
    val microphone = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    val camera = preflight.mode != RtcMediaMode.VIDEO ||
        context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    val network = remember(context, generation) { context.rtcNetworkState() }
    val ready = preflight.mediaAvailable && microphone && camera && network.connected
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (preflight.mode == RtcMediaMode.VIDEO) "视频通话检查" else "语音通话检查") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("与 ${preflight.peerName} 通话前，请确认设备、网络和隐私边界。")
                PreflightRow(Icons.Default.Mic, "麦克风", microphone, if (microphone) "已授权" else "需要系统授权")
                if (preflight.mode == RtcMediaMode.VIDEO) {
                    PreflightRow(Icons.Default.Videocam, "摄像头", camera, if (camera) "已授权" else "需要系统授权")
                }
                PreflightRow(Icons.Default.NetworkCheck, "网络", network.connected, network.label)
                TextButton({ generation++ }) { Text("重新检查设备与网络") }
                HaoChatStatePanel(HaoChatStatePresentation(
                    title = if (preflight.mediaAvailable) "通话服务" else "暂时无法通话",
                    supportingText = if (preflight.mediaAvailable) "呼叫还需符合企业通话策略。"
                        else "当前版本尚未接入媒体服务，不会向对方发起呼叫。",
                    tone = if (preflight.mediaAvailable) HaoChatStateTone.INFO else HaoChatStateTone.WARNING,
                ))
                if (preflight.mediaAvailable && (!microphone || !camera)) {
                    OutlinedButton({ launcher.launch(permissions) }, Modifier.fillMaxWidth()) {
                        Text("授予通话所需权限")
                    }
                }
                Text("继续即明确选择${if (preflight.mode == RtcMediaMode.VIDEO) "音频和视频" else "仅音频"}；HaoChat 不会静默开启摄像头或屏幕共享。",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { Button({
            generation++
            if (preflight.mediaAvailable && context.rtcNetworkState().connected && permissions.all {
                    context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
                }) onContinue()
        }, enabled = ready) { Text("继续呼叫") } },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

@Composable
private fun PreflightRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    available: Boolean,
    detail: String,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = if (available) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
        Column(Modifier.padding(start = 10.dp).weight(1f)) {
            Text(label)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(if (available) Icons.Default.CheckCircle else Icons.Default.Error, if (available) "通过" else "未通过",
            tint = if (available) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
    }
}

internal fun rtcFailureMessage(code: String?): String = when (code) {
    "RTC_MEDIA_ENGINE_UNAVAILABLE", "MEDIA_ENGINE_UNAVAILABLE" -> "媒体引擎未配置，通话没有建立"
    "TURN_UNAVAILABLE" -> "中继服务不可用，请检查网络或联系管理员"
    "PERMISSION_DENIED" -> "系统未授予通话权限"
    "NETWORK_OFFLINE" -> "当前离线，请联网后重试"
    "CALL_BUSY" -> "对方正在通话中"
    "CALL_TIMED_OUT" -> "对方未接听"
    else -> "通话未连接，请稍后重试或联系管理员"
}
