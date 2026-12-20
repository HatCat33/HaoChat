package com.haochat.mobile.ui

import android.content.ComponentName
import android.content.Intent
import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.haochat.mobile.BuildConfig
import com.haochat.mobile.MainActivity
import com.haochat.mobile.MainViewModel
import com.haochat.mobile.connection.CheckedServer
import com.haochat.mobile.connection.ProbeResult
import com.haochat.mobile.connection.ServerProbe
import com.haochat.mobile.connection.testServerOrigin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ServerSettings(viewModel: MainViewModel, enabled: Boolean) {
    if (!BuildConfig.DEBUG) return
    var open by remember { mutableStateOf(false) }
    val status by viewModel.serverSwitch.collectAsState()
    val context = LocalContext.current
    when (status) {
        MainViewModel.SwitchStatus.RESTART -> LaunchedEffect(context) {
            context.startActivity(Intent.makeRestartActivityTask(ComponentName(context, MainActivity::class.java)))
        }
        MainViewModel.SwitchStatus.WRITING -> AlertDialog(onDismissRequest = {},
            title = { Text("正在切换测试服务器") }, text = { LinearProgressIndicator() }, confirmButton = {})
        MainViewModel.SwitchStatus.FAILED -> AlertDialog(onDismissRequest = viewModel::dismissSwitchFailure,
            title = { Text("未切换服务器") }, text = { Text("请确认已退出账号，重新测试并在一分钟内保存。") },
            confirmButton = { TextButton(viewModel::dismissSwitchFailure) { Text("知道了") } })
        MainViewModel.SwitchStatus.IDLE -> Unit
    }
    val server = viewModel.server
    OutlinedButton({ open = true }, Modifier.fillMaxWidth(), enabled = enabled,
        shape = MaterialTheme.shapes.medium) {
        Icon(Icons.Default.Dns, null)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(if (server.custom) "测试服务器" else "构建默认服务器", style = MaterialTheme.typography.labelMedium)
            Text(server.url, style = MaterialTheme.typography.bodySmall)
        }
        Text("设置")
    }
    Spacer(Modifier.height(12.dp))
    if (open && enabled) ServerDialog(viewModel) { open = false }
}

@Composable
private fun ServerDialog(viewModel: MainViewModel, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    val server = viewModel.server
    var input by remember { mutableStateOf(server.url.takeIf { server.custom }.orEmpty()) }
    var checking by remember { mutableStateOf(false) }
    var result by remember(input) { mutableStateOf<ProbeResult?>(null) }
    var proof by remember(input) { mutableStateOf<CheckedServer?>(null) }
    var confirming by remember { mutableStateOf(false) }
    var reset by remember { mutableStateOf(false) }
    var error by remember(input) { mutableStateOf(false) }
    val origin = testServerOrigin(input)
    LaunchedEffect(proof) {
        val checked = proof ?: return@LaunchedEffect
        kotlinx.coroutines.delay((checked.checkedAt + 60_001L - SystemClock.elapsedRealtime()).coerceAtLeast(0L))
        if (proof == checked) {
            if (!reset) confirming = false
            proof = null
            result = null
            error = true
        }
    }
    if (confirming) {
        val destination = if (reset) BuildConfig.API_BASE_URL else proof?.origin ?: return
        AlertDialog(onDismissRequest = { confirming = false },
            title = { Text("确认更换测试服务器？") },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("当前地址", style = MaterialTheme.typography.labelMedium)
                Text(server.url)
                Spacer(Modifier.height(12.dp))
                Text("新地址", style = MaterialTheme.typography.labelMedium)
                Text(destination, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(12.dp))
                Text("登录信息将发送给新服务器。请先与企业管理员核对完整地址，仅使用测试账号。切换后需重新登录。")
                if (destination.startsWith("http://")) Text("默认地址使用明文 HTTP，仅限隔离开发网络。",
                    color = MaterialTheme.colorScheme.error)
            } },
            confirmButton = { TextButton({
                viewModel.switchTestServer(if (reset) null else proof ?: return@TextButton)
                close()
            }) { Text("已核对，重新登录") } },
            dismissButton = { TextButton({ confirming = false }) { Text("取消") } })
        return
    }
    AlertDialog(onDismissRequest = close, title = { Text("测试服务器") },
        text = { Column(Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("仅填写管理员提供的地址。测试只发送随机回显，不发送账号和设备信息。")
            OutlinedTextField(input, { input = it }, Modifier.fillMaxWidth(), enabled = !checking,
                isError = input.isNotBlank() && origin == null, singleLine = true,
                label = { Text("HTTPS 地址") }, placeholder = { Text("https://chat.example.com/") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
            if (input.isNotBlank() && origin == null) Text(ProbeResult.ADDRESS.label,
                color = MaterialTheme.colorScheme.error)
            if (origin != null) Text(origin, style = MaterialTheme.typography.bodyMedium)
            OutlinedButton({
                val target = origin ?: return@OutlinedButton
                checking = true
                result = null
                proof = null
                error = false
                scope.launch {
                    val status = withContext(Dispatchers.IO) { ServerProbe.check(target) }
                    if (origin == target) {
                        result = status
                        if (status == ProbeResult.OK) proof = CheckedServer(target, SystemClock.elapsedRealtime())
                    }
                    checking = false
                }
            }, Modifier.fillMaxWidth(), enabled = !checking && origin != null) {
                Text(if (checking) "正在检查…" else "测试连接")
            }
            if (checking) LinearProgressIndicator(Modifier.fillMaxWidth())
            result?.let { Text(it.label, color = if (it == ProbeResult.OK) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.error) }
            if (error) Text("未切换。请确认已退出账号，重新测试并在一分钟内保存。",
                color = MaterialTheme.colorScheme.error)
            if (server.custom) TextButton({ reset = true; confirming = true }, enabled = !checking) {
                Text("恢复构建默认地址")
            }
        } },
        confirmButton = { TextButton({ reset = false; confirming = true },
            enabled = proof != null && origin != server.url && !checking) { Text("核对并切换") } },
        dismissButton = { TextButton(close) { Text("关闭") } })
}
