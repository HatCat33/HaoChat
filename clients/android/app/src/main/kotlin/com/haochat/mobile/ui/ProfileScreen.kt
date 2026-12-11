package com.haochat.mobile.ui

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
) {
    val session = state.session!!
    val identity = state.identity
    val security = accountSecuritySummary(state.devices)
    LazyColumn(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(HaoChatDimensions.cardRadius),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(identity?.displayName ?: session.displayName, size = 64)
                    Column(Modifier.padding(start = 14.dp).weight(1f)) {
                        Text(identity?.displayName ?: session.displayName, fontSize = 22.sp,
                            fontWeight = FontWeight.Bold)
                        Text(identityRoleLabel(identity?.role ?: session.role),
                            color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text(identity?.tenantName ?: "正在读取企业身份…", fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
            }
        }
        item { HaoChatSectionHeader("企业身份", subtitle = "服务端只读资料，移动端不能修改角色或企业权限") }
        item {
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(HaoChatDimensions.cardRadius)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ProfileValue("企业", identity?.tenantName ?: "正在读取…")
                    identity?.let {
                        ProfileValue("企业代码", it.tenantCode)
                        ProfileValue("登录账号", it.username)
                        ProfileValue("账号状态", identityStatusLabel(it.status))
                        ProfileValue("当前设备", listOfNotNull(it.deviceName, it.devicePlatform).joinToString(" · ").ifBlank { "未登记" })
                    }
                }
            }
        }
        item { HaoChatSectionHeader("账号安全", subtitle = "会话凭据由 Android 系统密钥加密保存") }
        item {
            Card(
                Modifier.fillMaxWidth().clickable(onClick = viewModel::openDevices),
                shape = RoundedCornerShape(HaoChatDimensions.cardRadius),
            ) {
                ListItem(
                    headlineContent = { Text(security.headline, fontWeight = FontWeight.SemiBold) },
                    supportingContent = {
                        Column {
                            Text("${security.activeSessions} 个活跃会话 · ${state.devices.size} 台本人设备")
                            Text(sessionExpiryLabel(session.refreshExpiresAt), fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.outline)
                        }
                    },
                    leadingContent = { Icon(Icons.Default.Security, null,
                        tint = if (security.riskDevices > 0) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.primary) },
                    trailingContent = { Icon(Icons.Default.ChevronRight, "查看登录设备") },
                )
            }
        }
        item { HaoChatSectionHeader("外观", subtitle = "仅保存在本机，不改变账号、企业权限或业务数据") }
        item {
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(HaoChatDimensions.cardRadius)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemePreference.entries.forEach { option ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                .clickable { onThemePreferenceChange(option) }.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(themePreference == option, { onThemePreferenceChange(option) })
                            Column(Modifier.padding(start = 8.dp)) {
                                Text(option.label, fontWeight = FontWeight.SemiBold)
                                Text(themePreferenceDescription(option), fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
        item {
            OutlinedButton(viewModel::loadIdentity, Modifier.fillMaxWidth()) { Text("刷新账号资料") }
        }
        item {
            OutlinedButton(viewModel::logout, Modifier.fillMaxWidth()) { Text("退出登录") }
        }
    }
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
