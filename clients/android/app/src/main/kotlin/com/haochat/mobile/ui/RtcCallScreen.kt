package com.haochat.mobile.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.SpeakerPhone
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.haochat.mobile.MainViewModel
import com.haochat.mobile.RtcCallPhase
import com.haochat.mobile.RtcCallUiState
import com.haochat.mobile.media.RtcCallAudioController
import com.haochat.mobile.media.RtcAudioRoute
import com.haochat.mobile.media.RtcQualityLevel
import com.haochat.mobile.media.RtcProximityController

@Composable
internal fun RtcCallScreen(call: RtcCallUiState, viewModel: MainViewModel) {
    val context = LocalContext.current
    val view = LocalView.current
    val audio = remember { RtcCallAudioController(context) }
    val proximity = remember { RtcProximityController(context) }
    val required = if (call.call.mediaKind == "VIDEO") arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
        else arrayOf(Manifest.permission.RECORD_AUDIO)
    val microphone = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        if (!required.all { grants[it] == true }) viewModel.showError("未获得接听所需的设备权限")
        else viewModel.acceptRtcCall()
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) viewModel.showError("摄像头权限被拒绝，视频将保持关闭")
        else viewModel.toggleRtcCamera()
    }
    val routes = remember(call.phase) { audio.availableRoutes() }
    LaunchedEffect(call.phase, call.audioRoute) {
        if (call.phase in setOf(RtcCallPhase.CONNECTING, RtcCallPhase.CONNECTED, RtcCallPhase.RECONNECTING)) {
            if (!audio.activate(call.audioRoute == RtcAudioRoute.SPEAKER)) {
                viewModel.showError("无法取得通话音频焦点")
            } else if (!audio.route(call.audioRoute)) {
                viewModel.showError("所选音频设备已断开，已保留当前安全路由")
            }
        } else audio.release()
    }
    DisposableEffect(call.phase, call.call.mediaKind, call.audioRoute) {
        view.keepScreenOn = call.phase == RtcCallPhase.CONNECTED && call.call.mediaKind == "VIDEO"
        proximity.update(call.phase == RtcCallPhase.CONNECTED && call.call.mediaKind == "AUDIO" &&
            call.audioRoute == RtcAudioRoute.EARPIECE)
        onDispose { view.keepScreenOn = false; proximity.release(); audio.release() }
    }
    RtcCallSurface(
        call = call,
        availableRoutes = routes,
        onReject = viewModel::rejectRtcCall,
        onAccept = {
            if (required.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED })
                viewModel.acceptRtcCall()
            else microphone.launch(required)
        },
        onMute = viewModel::toggleRtcMute,
        onRoute = viewModel::setRtcAudioRoute,
        onToggleCamera = {
            if (call.cameraEnabled) viewModel.toggleRtcCamera()
            else if (context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
                viewModel.toggleRtcCamera()
            else camera.launch(Manifest.permission.CAMERA)
        },
        onSwitchCamera = viewModel::switchRtcCamera,
        onHangup = viewModel::hangupRtcCall,
        onRetry = viewModel::retryRtcConnection,
        onDismiss = viewModel::dismissRtcCall,
        onCancel = viewModel::cancelRtcCall,
    )
}

@Composable
internal fun RtcCallSurface(
    call: RtcCallUiState,
    availableRoutes: Set<RtcAudioRoute>,
    onReject: () -> Unit,
    onAccept: () -> Unit,
    onMute: () -> Unit,
    onRoute: (RtcAudioRoute) -> Unit,
    onToggleCamera: () -> Unit,
    onSwitchCamera: () -> Unit,
    onHangup: () -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    onCancel: () -> Unit,
) {
    var routeMenu by remember { mutableStateOf(false) }
    val status = rtcCallStatus(call)
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center) {
            Avatar(call.peerName, size = 88)
            Spacer(Modifier.size(20.dp))
            Text(call.peerName, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(status, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            call.message?.let { Text(it, Modifier.padding(top = 12.dp), textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.error) }
            call.degradationMessage?.let { Text(it, Modifier.padding(top = 8.dp), textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.tertiary) }
            if (call.phase in setOf(RtcCallPhase.CONNECTED, RtcCallPhase.RECONNECTING)) {
                Card(Modifier.padding(top = 14.dp), colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.NetworkCheck, null)
                        Text(" ${rtcQualityLabel(call.quality)} · ${rtcAudioRouteLabel(call.audioRoute)}",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Spacer(Modifier.size(36.dp))
            if (call.call.mediaKind == "VIDEO") Text(if (call.cameraEnabled) "视频已开启" else "视频已关闭",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (call.phase == RtcCallPhase.INCOMING) {
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    FilledTonalButton(onClick = onReject) {
                        Icon(Icons.Default.CallEnd, null); Text("拒绝")
                    }
                    Button(onClick = {
                        onAccept()
                    }) { Icon(Icons.Default.Phone, null); Text("接听") }
                }
            } else if (call.phase == RtcCallPhase.CONNECTED) {
                Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                    IconButton(onClick = onMute) {
                        Icon(if (call.muted) Icons.Default.MicOff else Icons.Default.Mic,
                            if (call.muted) "取消静音" else "静音")
                    }
                    androidx.compose.foundation.layout.Box {
                        IconButton(onClick = { routeMenu = true }) {
                            Icon(audioRouteIcon(call.audioRoute), "音频路由：${rtcAudioRouteLabel(call.audioRoute)}")
                        }
                        DropdownMenu(routeMenu, { routeMenu = false }) {
                            availableRoutes.forEach { route ->
                                DropdownMenuItem(
                                    text = { Text(rtcAudioRouteLabel(route)) },
                                    leadingIcon = { Icon(audioRouteIcon(route), null) },
                                    onClick = { routeMenu = false; onRoute(route) },
                                )
                            }
                        }
                    }
                    if (call.call.mediaKind == "VIDEO") {
                        IconButton(onClick = {
                            onToggleCamera()
                        }) { Icon(if (call.cameraEnabled) Icons.Default.Videocam else Icons.Default.VideocamOff,
                            if (call.cameraEnabled) "关闭摄像头" else "开启摄像头") }
                        IconButton(onClick = onSwitchCamera, enabled = call.cameraEnabled) {
                            Icon(Icons.Default.Cameraswitch, "切换摄像头")
                        }
                    }
                    IconButton(onClick = onHangup) { Icon(Icons.Default.CallEnd, "挂断") }
                }
            } else if (call.phase == RtcCallPhase.CONNECTING) {
                FilledTonalButton(onClick = onHangup) { Text("取消连接") }
            } else if (call.phase == RtcCallPhase.RECONNECTING) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Button(onClick = onRetry) { Text("立即重连") }
                    FilledTonalButton(onClick = onHangup) { Text("结束通话") }
                }
            } else if (call.phase in setOf(RtcCallPhase.ENDED, RtcCallPhase.ERROR)) {
                Button(onClick = onDismiss) { Text("返回聊天") }
            } else {
                Button(onClick = onCancel) { Icon(Icons.Default.CallEnd, null); Text("取消呼叫") }
            }
            Text(
                if (call.phase == RtcCallPhase.CONNECTED)
                    "后台/锁屏只保留私密通知入口；媒体前台服务需由经审计引擎实现，视频仅在真实连接后允许画中画。"
                else "媒体连接成功前不会保持屏幕、进入画中画或宣称可听见/可看见。",
                Modifier.padding(top = 24.dp), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
            )
        }
    }
}

internal fun rtcCallStatus(call: RtcCallUiState): String = when (call.phase) {
    RtcCallPhase.OUTGOING -> if (call.call.mediaKind == "VIDEO") "正在发起视频呼叫" else "正在发起语音呼叫"
    RtcCallPhase.INCOMING -> if (call.call.mediaKind == "VIDEO") "视频来电" else "语音来电"
    RtcCallPhase.RINGING -> "等待对方接听"
    RtcCallPhase.CONNECTING -> "正在建立安全媒体连接"
    RtcCallPhase.CONNECTED -> "媒体已连接"
    RtcCallPhase.RECONNECTING -> "网络中断，正在重连"
    RtcCallPhase.ENDED -> "通话已结束"
    RtcCallPhase.ERROR -> "通话未连接"
}

internal fun rtcQualityLabel(level: RtcQualityLevel): String = when (level) {
    RtcQualityLevel.GOOD -> "网络良好"
    RtcQualityLevel.FAIR -> "网络一般"
    RtcQualityLevel.POOR -> "网络较弱"
    RtcQualityLevel.CRITICAL -> "网络很差，建议仅语音"
    RtcQualityLevel.UNKNOWN -> "质量待检测"
}

internal fun rtcAudioRouteLabel(route: RtcAudioRoute): String = when (route) {
    RtcAudioRoute.EARPIECE -> "听筒"
    RtcAudioRoute.SPEAKER -> "扬声器"
    RtcAudioRoute.WIRED -> "有线耳机"
    RtcAudioRoute.BLUETOOTH -> "蓝牙设备"
}

private fun audioRouteIcon(route: RtcAudioRoute) = when (route) {
    RtcAudioRoute.EARPIECE -> Icons.Default.Hearing
    RtcAudioRoute.SPEAKER -> Icons.Default.SpeakerPhone
    RtcAudioRoute.WIRED -> Icons.Default.Headphones
    RtcAudioRoute.BLUETOOTH -> Icons.Default.Bluetooth
}
