package com.haochat.mobile.ui

import androidx.compose.foundation.selection.selectable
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
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter



@Composable
internal fun ProfileScreen(
    state: MainUiState,
    viewModel: MainViewModel,
    themePreference: ThemePreference,
    onThemePreferenceChange: (ThemePreference) -> Unit,
    modifier: Modifier,
    listState: androidx.compose.foundation.lazy.LazyListState,
) {
    val session = state.session!!
    val identity = state.identity
    val security = accountSecuritySummary(state.devices)
    var notificationDialogOpen by remember(session, state.notificationSaved) { mutableStateOf(false) }
    var logoutOpen by remember(session) { mutableStateOf(false) }
    var expanded by remember(session) { mutableStateOf(false) }
    var appearance by remember(session) { mutableStateOf(false) }
    LazyColumn(
        modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        state = listState,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            HaoChatCard(
                onClick = { expanded = !expanded },
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Avatar(identity?.displayName ?: session.displayName, size = 56)
                    Column(Modifier.padding(horizontal = 14.dp).weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                identity?.displayName ?: session.displayName,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            HaoChatStatusBadge(
                                identityRoleLabel(identity?.role ?: session.role),
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                        Text(
                            identity?.tenantName ?: "企业身份待加载",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    Icon(
                        if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        if (expanded) "收起企业身份" else "展开企业身份",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (expanded) {
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (identity != null) {
                            ProfileValue("企业代码", identity.tenantCode)
                            ProfileValue("登录账号", identity.username)
                            ProfileValue("账号状态", identityStatusLabel(identity.status))
                            ProfileValue("当前设备", listOfNotNull(identity.deviceName, identity.devicePlatform)
                                .joinToString(" · ").ifBlank { "未登记" })
                        }
                        TextButton(viewModel::refreshProfile, contentPadding = PaddingValues(0.dp)) { Text("刷新账号资料") }
                    }
                }
            }
        }
        if (visibleAdminDomains(state.adminAccess).isNotEmpty()) {
            item {
                HaoChatCard(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    onClick = viewModel::openAdminWorkspace,
                    modifier = Modifier.semantics { contentDescription = "打开移动管理工作区" },
                ) {
                    ListItem(
                        headlineContent = { Text("移动管理工作区", fontWeight = FontWeight.SemiBold) },
                        supportingContent = {
                            Text(visibleAdminDomains(state.adminAccess).joinToString(" · ") {
                                when (it) {
                                    AdminWorkspaceDomain.ENTERPRISE -> "企业"
                                    AdminWorkspaceDomain.PLATFORM -> "平台"
                                    AdminWorkspaceDomain.OPERATIONS -> "运维"
                                    AdminWorkspaceDomain.SECURITY -> "安全"
                                }
                            } + "；服务端最终授权")
                        },
                        leadingContent = {
                            Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surface) {
                                Icon(Icons.Default.AdminPanelSettings, null, Modifier.padding(8.dp),
                                    tint = MaterialTheme.colorScheme.primary)
                            }
                        },
                        trailingContent = { Icon(Icons.Default.ChevronRight, "进入管理工作区") },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    )
                }
            }
        }
        item {
            HaoChatCard {
                ProfileHeading("账号与隐私")
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable(role = Role.Button, onClick = viewModel::openDevices),
                    headlineContent = { Text("登录设备", fontWeight = FontWeight.Medium) },
                    supportingContent = {
                        Column {
                            Text(state.deviceError ?: if (identity == null) "查看设备与活跃会话" else security.headline)
                            Text(sessionExpiryLabel(session.refreshExpiresAt), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                    leadingContent = {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (security.riskDevices > 0) MaterialTheme.colorScheme.errorContainer
                            else MaterialTheme.colorScheme.primaryContainer,
                        ) {
                            Icon(Icons.Default.Security, null, Modifier.padding(8.dp).size(20.dp),
                                tint = if (security.riskDevices > 0) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.primary)
                        }
                    },
                    trailingContent = { Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.outline) },
                )
                HorizontalDivider(Modifier.padding(start = 66.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                val preference = state.notificationPreference
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable(enabled = !state.notificationReading && !state.notificationSaving,
                        role = Role.Button) {
                        if (preference == null) viewModel.loadNotificationPreference() else notificationDialogOpen = true
                    },
                    headlineContent = { Text("通知偏好", fontWeight = FontWeight.Medium) },
                    supportingContent = {
                        Text(when {
                            state.notificationSaving -> "正在保存…"
                            state.notificationIssue != null -> state.notificationIssue
                            else -> notificationPreferenceSummary(preference)
                        })
                    },
                    leadingContent = {
                        Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                            Icon(Icons.Default.NotificationsActive, null, Modifier.padding(8.dp).size(20.dp),
                                tint = MaterialTheme.colorScheme.primary)
                        }
                    },
                    trailingContent = { Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.outline) },
                )
            }
        }
        item {
            HaoChatCard {
                ProfileHeading("本机设置")
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable(role = Role.Button) { appearance = !appearance },
                    headlineContent = { Text("外观 · ${themePreference.label}", fontWeight = FontWeight.Medium) },
                    supportingContent = { Text(themePreferenceDescription(themePreference)) },
                    leadingContent = {
                        Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                            Icon(Icons.Default.Palette, null, Modifier.padding(8.dp).size(20.dp),
                                tint = MaterialTheme.colorScheme.primary)
                        }
                    },
                    trailingContent = { Icon(if (appearance) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null) },
                )
                if (appearance) {
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    ThemePreference.entries.forEach { option ->
                        Row(Modifier.fillMaxWidth().selectable(
                            selected = themePreference == option, role = Role.RadioButton,
                            onClick = { onThemePreferenceChange(option) },
                        ).heightIn(min = 48.dp).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(themePreference == option, onClick = null)
                            Text(option.label, Modifier.padding(start = 12.dp))
                        }
                    }
                }
            }
        }
        item {
            HaoChatCard(onClick = { logoutOpen = true }) {
                Box(Modifier.fillMaxWidth().padding(vertical = 15.dp), contentAlignment = Alignment.Center) {
                    Text("退出登录", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
    if (logoutOpen) AlertDialog(
        onDismissRequest = { logoutOpen = false },
        title = { Text("退出当前账号？") },
        text = { Text("退出后需要重新登录才能查看企业消息和文件。") },
        confirmButton = { TextButton({ logoutOpen = false; viewModel.logout() }) { Text("退出登录") } },
        dismissButton = { TextButton({ logoutOpen = false }) { Text("取消") } },
    )
    if (notificationDialogOpen && state.notificationPreference != null) {
        NotificationSettingsDialog(state.notificationPreference, state.notificationSaving, state.notificationIssue,
            onDismiss = { notificationDialogOpen = false }, onSave = viewModel.notificationSettings::submit)
    }
}

@Composable
private fun ProfileHeading(label: String) {
    Text(
        label,
        Modifier.fillMaxWidth().padding(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 4.dp),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

internal fun notificationPreferenceSummary(preference: NotificationPreference?): String = when {
    preference == null -> "正在读取企业通知策略…"
    preference.quietHoursEnabled -> "免打扰 ${preference.quietStart}–${preference.quietEnd} · " +
        if (preference.effectivePreviewEnabled) "显示正文预览" else "隐藏正文预览"
    preference.effectivePreviewEnabled -> "接收通知 · 显示正文预览"
    else -> "接收通知 · 隐藏正文预览"
}

internal fun identityRoleLabel(role: String): String = when (role) {
    "TENANT_ADMIN" -> "企业管理员"
    "MEMBER" -> "企业成员"
    else -> role
}

internal fun identityStatusLabel(status: String): String = when (status) {
    "ACTIVE" -> "正常"
    "LOCKED" -> "已锁定"
    "DEACTIVATED" -> "已停用"
    else -> status
}

internal fun themePreferenceDescription(preference: ThemePreference): String = when (preference) {
    ThemePreference.SYSTEM -> "随 Android 系统的浅色或深色设置自动切换"
    ThemePreference.LIGHT -> "始终使用浅色界面"
    ThemePreference.DARK -> "始终使用深色界面"
}

internal fun sessionExpiryLabel(raw: String, now: Instant = Instant.now()): String = runCatching {
    val expiry = Instant.parse(raw)
    val hours = java.time.Duration.between(now, expiry).toHours()
    when {
        hours < 0 -> "刷新会话已到期，请重新登录"
        hours < 24 -> "将在 ${hours.coerceAtLeast(0)} 小时内到期"
        else -> "有效至 ${DateTimeFormatter.ofPattern("yyyy年M月d日").format(expiry.atZone(ZoneId.systemDefault()))}"
    }
}.getOrDefault("有效期由服务端管理")
