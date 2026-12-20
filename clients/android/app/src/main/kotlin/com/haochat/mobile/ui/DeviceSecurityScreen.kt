package com.haochat.mobile.ui

import com.haochat.mobile.office.canPerform

import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.ManageSearch
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Forward
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.Rule
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.ActivityResult
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.haochat.mobile.*
import com.haochat.mobile.model.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.haochat.sync.StreamLimitExceededException
import com.haochat.sync.copyLimited
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlinx.coroutines.delay



@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DeviceCenter(state: MainUiState, viewModel: MainViewModel) {
    var pendingAction by remember(state.devices, state.deviceLoading) { mutableStateOf<DeviceSecurityAction?>(null) }
    var query by remember { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("ALL") }
    val visibleDevices = remember(state.devices, filter, query) { filterDevices(state.devices, filter, query) }
    val summary = remember(state.devices) { accountSecuritySummary(state.devices) }
    val sections = remember(visibleDevices) { deviceSections(visibleDevices) }
    BackHandler(onBack = viewModel::closeDevices)
    Surface(Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                HaoChatDetailTopBar("登录设备", viewModel::closeDevices, subtitle = "会话与设备安全") {
                    IconButton(viewModel::loadDevices, enabled = !state.deviceLoading && !state.deviceWriting) {
                        Icon(Icons.Default.Refresh, "刷新设备")
                    }
                }
            },
        ) { padding ->
            if (state.deviceLoading || state.deviceWriting) {
                Column(Modifier.fillMaxWidth().padding(padding)) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(if (state.deviceWriting) "正在提交设备操作…" else "正在核对设备状态…", Modifier.padding(16.dp))
                }
            } else if (state.devices.isEmpty()) {
                Column(Modifier.padding(padding)) {
                    state.deviceReceipt?.let { Text(it, Modifier.padding(16.dp)) }
                    EmptyState(state.deviceError ?: "暂无设备", if (state.deviceError != null) "点击右上角刷新"
                        else "登录过的设备会显示在这里", Modifier.fillMaxWidth())
                }
            } else {
                LazyColumn(
                    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(padding),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    state.deviceReceipt?.let { message -> item { Text(message, color = MaterialTheme.colorScheme.primary) } }
                    item {
                        HaoChatHeroCard(
                            eyebrow = "账号安全",
                            title = summary.headline,
                            supportingText = "${state.devices.size} 台设备 · ${summary.activeSessions} 个活跃会话" +
                                (summary.currentDeviceName?.let { " · 本机：$it" } ?: ""),
                            icon = Icons.Default.Security,
                        )
                    }
                    item {
                        Text("仅展示当前账号的登录设备。高风险操作必须二次确认，执行后会由服务端立即撤销相关会话。",
                            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    }
                    item {
                        HaoChatSearchBar(
                            value = query,
                            onValueChange = { query = it.take(80) },
                            placeholder = "查找本人设备名称或平台",
                        )
                    }
                    item {
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            deviceFilters().forEach { option ->
                                FilterChip(filter == option.first, { filter = option.first },
                                    label = { Text(option.second) })
                            }
                        }
                    }
                    sections.forEach { section ->
                        item(key = "device-section-${section.code}") {
                            Text("${section.title} · ${section.devices.size}", fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp))
                        }
                        items(section.devices, key = { it.id }) { device ->
                            DeviceCard(device) { action -> pendingAction = DeviceSecurityAction(device, action) }
                        }
                    }
                    if (visibleDevices.isEmpty()) item {
                        Text(if (query.isBlank()) "此分类暂无设备，可切换其他筛选" else "此分类没有匹配的本人设备",
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
    pendingAction?.takeIf { it.device in state.devices && it.device.canPerform(it.action) }?.let { pending ->
        val disabling = pending.action == "DISABLE"
        val restoring = pending.action == "RESTORE"
        AlertDialog(
            onDismissRequest = { pendingAction = null },
            title = { Text(deviceActionTitle(pending.action)) },
            text = { Text(deviceActionDescription(pending.device, pending.action)) },
            confirmButton = {
                Button(
                    onClick = {
                        pendingAction = null
                        if (pending.action == "REMOTE_LOGOUT") viewModel.remoteLogoutDevice(pending.device.id)
                        else viewModel.changeDeviceStatus(pending.device.id, disabled = disabling)
                    },
                    colors = if (restoring) ButtonDefaults.buttonColors()
                        else ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text(if (restoring) "确认恢复" else "确认执行") }
            },
            dismissButton = { TextButton({ pendingAction = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun DeviceCard(device: AccountDevice, onAction: (String) -> Unit) {
    HaoChatCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(devicePlatformIcon(device.platform), null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    device.name,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f).padding(start = 10.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (device.current) AssistChip(onClick = {}, enabled = false, label = { Text("本机") })
            }
            Text(
                listOf(devicePlatformLabel(device.platform), deviceTrustLabel(device.trustStatus),
                    deviceRiskLabel(device.riskStatus)).joinToString(" · "),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "活跃会话 ${device.activeSessionCount} · 最近活跃 ${EventTime.SHORT.display(device.lastActiveAt)}",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.outline,
            )
            if (!device.current) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    if (device.activeSessionCount > 0 && device.trustStatus != "DISABLED") {
                        TextButton({ onAction("REMOTE_LOGOUT") }) { Text("远程退出") }
                    }
                    if (device.trustStatus == "DISABLED") {
                        TextButton({ onAction("RESTORE") }) { Text("恢复设备") }
                    } else {
                        TextButton({ onAction("DISABLE") }) { Text("禁用设备") }
                    }
                }
            } else {
                Text("本机安全操作请先在其他受信任设备登录后执行", fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.outline)
            }
        }
    }
}

private data class DeviceSecurityAction(val device: AccountDevice, val action: String)

internal fun deviceActionTitle(action: String): String = when (action) {
    "REMOTE_LOGOUT" -> "远程退出设备？"
    "DISABLE" -> "禁用这台设备？"
    "RESTORE" -> "恢复这台设备？"
    else -> "确认设备操作？"
}

internal fun deviceActionDescription(device: AccountDevice, action: String): String = when (action) {
    "REMOTE_LOGOUT" -> "将撤销“${device.name}”上的 ${device.activeSessionCount} 个活跃会话，需要重新登录。"
    "DISABLE" -> "将禁用“${device.name}”并立即撤销全部会话；恢复前不能再次登录。"
    "RESTORE" -> "将恢复“${device.name}”为受信任状态，但不会自动创建登录会话。"
    else -> "设备操作将被记录到安全审计。"
}

internal fun deviceWorkbenchSubtitle(devices: List<AccountDevice>): String = when {
    devices.isEmpty() -> "凭据由系统密钥加密"
    devices.any(::deviceNeedsAttention) -> "${devices.count(::deviceNeedsAttention)} 台设备需关注"
    else -> "${devices.size} 台设备 · ${devices.sumOf { it.activeSessionCount }} 个活跃会话"
}

internal fun accountSecuritySummary(devices: List<AccountDevice>): AccountSecuritySummary {
    val risk = devices.count(::deviceNeedsAttention)
    return AccountSecuritySummary(
        riskDevices = risk,
        activeSessions = devices.sumOf { it.activeSessionCount.coerceAtLeast(0) },
        currentDeviceName = devices.firstOrNull { it.current }?.name,
        headline = when {
            devices.isEmpty() -> "设备信息待刷新"
            risk > 0 -> "$risk 台设备需要关注"
            else -> "账号安全状态正常"
        },
    )
}

internal fun deviceFilters(): List<Pair<String, String>> = listOf(
    "ALL" to "全部", "ATTENTION" to "需关注", "ACTIVE" to "有会话", "DISABLED" to "已禁用",
)

internal fun filterDevices(devices: List<AccountDevice>, filter: String, query: String = ""): List<AccountDevice> = devices.filter { device ->
    val term = query.trim()
    if (term.isNotEmpty() && !device.name.contains(term, true) && !device.platform.contains(term, true) &&
        !devicePlatformLabel(device.platform).contains(term, true)) return@filter false
    when (filter) {
        "ATTENTION" -> deviceNeedsAttention(device)
        "ACTIVE" -> device.activeSessionCount > 0
        "DISABLED" -> device.trustStatus == "DISABLED"
        else -> true
    }
}

internal fun deviceSections(devices: List<AccountDevice>): List<DeviceSection> {
    val latestFirst = compareByDescending<AccountDevice> { it.lastActiveAt }
    return listOfNotNull(
        devices.filter { it.current }.takeIf { it.isNotEmpty() }
            ?.let { DeviceSection("CURRENT", "当前设备", it.sortedWith(latestFirst)) },
        devices.filter { !it.current && deviceNeedsAttention(it) }
            .takeIf { it.isNotEmpty() }
            ?.let { DeviceSection("ATTENTION", "需关注设备", it.sortedWith(latestFirst)) },
        devices.filter { !it.current && !deviceNeedsAttention(it) }
            .takeIf { it.isNotEmpty() }
            ?.let { DeviceSection("OTHER", "其他设备", it.sortedWith(latestFirst)) },
    )
}

internal fun deviceNeedsAttention(device: AccountDevice): Boolean =
    device.riskStatus != "NORMAL" || device.trustStatus == "DISABLED"

internal fun devicePlatformLabel(platform: String): String = when (platform) {
    "ANDROID" -> "Android"
    "IOS" -> "iPhone / iPad"
    "WEB" -> "网页"
    "WINDOWS" -> "Windows"
    "COMPATIBLE" -> "兼容客户端"
    else -> platform
}

internal fun deviceTrustLabel(status: String): String = when (status) {
    "TRUSTED" -> "已信任"
    "PENDING" -> "待验证"
    "DISABLED" -> "已禁用"
    else -> status
}

internal fun deviceRiskLabel(status: String): String = when (status) {
    "NORMAL" -> "风险正常"
    "REVIEW" -> "需要复核"
    "BLOCKED" -> "已阻断"
    else -> status
}

private fun devicePlatformIcon(platform: String): ImageVector = when (platform) {
    "ANDROID", "IOS" -> Icons.Default.Smartphone
    "WINDOWS" -> Icons.Default.DesktopWindows
    else -> Icons.Default.Devices
}
