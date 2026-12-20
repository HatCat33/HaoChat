package com.haochat.mobile.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.haochat.mobile.model.CapabilityReadiness

internal data class IntegrationHelp(val title: String, val location: String, val next: String)
internal data class IntegrationItem(val help: IntegrationHelp, val declared: Boolean, val label: String)

private val integrations = mapOf(
    "RTC_CALL" to IntegrationHelp("通话网络与凭据", "HAOCHAT_RTC_STUN_URLS / HAOCHAT_RTC_TURN_URLS",
        "核对 TURN 证书、共享密钥及中继端口。凭据配置完成后仍需验证客户端双向媒体。"),
    "RTC_ENGINE" to IntegrationHelp("Android 音视频引擎", "RtcMediaEngine",
        "客户端接入后，测试双向音视频、切换网络及挂断释放。"),
    "RTC_MEETING" to IntegrationHelp("多人会议", "HAOCHAT_RTC_MEETING_ADAPTER",
        "会议媒体适配完成后验证多人转发、离会和屏幕共享。"),
    "OFFICE" to IntegrationHelp("外部 Office", "HAOCHAT_DOCUMENT_OFFICE_ENDPOINT / HAOCHAT_DOCUMENT_OFFICE_CALLBACK_SECRET",
        "外部编辑适配完成后核验回调认证、编辑授权和版本冲突。原生文档可独立使用。"),
    "PUBLIC_WEBHOOK" to IntegrationHelp("开放平台投递", "HAOCHAT_OPEN_PLATFORM_WEBHOOKS_ENABLED",
        "核对出口、签名、测试回执和失败重试。"),
    "EMAIL_CODE" to IntegrationHelp("邮件验证码", "HAOCHAT_EMAIL_CODE_WEBHOOK_URL",
        "核对发件域、邮件网关和登录投递密钥，使用测试邮箱确认到达。"),
    "SMS_CODE" to IntegrationHelp("短信验证码", "HAOCHAT_PHONE_CODE_WEBHOOK_URL",
        "核对短信签名、模板和登录投递密钥，确认测试号码回执。"),
    "DEVICE_CODE" to IntegrationHelp("新设备验证", "HAOCHAT_DEVICE_CODE_WEBHOOK_URL",
        "单独设置设备验证密钥，核对接收渠道绑定和重复请求。"),
    "ANDROID_PUSH" to IntegrationHelp("手机离线推送", "厂商开发者平台",
        "厂商推送仍需接入。周期补偿无法保障即时来电。"),
)

internal fun integrationItems(values: List<CapabilityReadiness>): List<IntegrationItem> {
    val grouped = values.groupBy { it.name }
    return grouped.map { (key, entries) ->
        val item = entries.singleOrNull()
        val help = integrations[key]
        val declared = help != null && item?.status == "READY" && item.code == "CONFIGURED"
        val label = when {
            item == null -> "状态重复，需刷新"
            declared -> "已声明，待实测"
            key == "OFFICE" && item.status == "BLOCKED" -> when (item.code) {
                "OFFICE_ADAPTER_PENDING" -> "已填参数，待接入"
                "OFFICE_ADAPTER_UNAVAILABLE" -> "适配器不受支持"
                "OFFICE_CONFIGURATION_INVALID" -> "配置不完整"
                else -> "需处理"
            }
            item.code == "DELIVERY_CONFIGURATION_INVALID" -> "配置不完整"
            else -> "需处理"
        }
        IntegrationItem(help ?: IntegrationHelp("其他服务", "版本兼容性", "请核对客户端和服务端版本。"),
            declared, label)
    }.sortedBy { it.declared }
}

@Composable
internal fun IntegrationStatus(values: List<CapabilityReadiness>) {
    val rows = remember(values) { integrationItems(values) }
    val pending = rows.count { !it.declared }
    var onlyPending by remember(values) { mutableStateOf(false) }
    var expanded by remember(values, onlyPending) { mutableIntStateOf(-1) }
    Column(Modifier.fillMaxWidth()) {
        Text("需处理 $pending 项 · 已声明 ${rows.size - pending} 项", style = MaterialTheme.typography.titleSmall)
        FilterChip(selected = onlyPending, onClick = { onlyPending = !onlyPending },
            label = { Text("只看需处理") }, enabled = rows.isNotEmpty())
        if (rows.isEmpty()) Text("暂无集成摘要，请刷新后重试")
        else if (onlyPending && pending == 0) Text("没有待处理配置，实际连通性仍需验证")
        rows.forEachIndexed { index, row ->
            if (!onlyPending || !row.declared) {
                IntegrationLine(row, expanded == index) { expanded = if (expanded == index) -1 else index }
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun IntegrationLine(row: IntegrationItem, expanded: Boolean, toggle: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = toggle,
        onClickLabel = if (expanded) "收起说明" else "展开配置说明")
        .semantics { stateDescription = if (expanded) "已展开" else "已收起" }
        .padding(vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(row.help.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
        }
        Text(row.label, color = if (row.declared) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.labelMedium)
        if (expanded) {
            Spacer(Modifier.height(8.dp))
            Text(row.help.location, style = MaterialTheme.typography.bodySmall)
            Text(row.help.next, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
