package com.haochat.mobile.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.haochat.mobile.MainUiState
import com.haochat.mobile.messaging.ForwardRecipient
import com.haochat.mobile.messaging.ForwardRequest
import com.haochat.mobile.messaging.recipient
import com.haochat.mobile.model.ChatMessage

internal fun ForwardRecipient.destinationLabel(): String = when {
    blocked -> "已拉黑 · 无法转发"
    !available -> "当前身份不可转发"
    key.group -> "群聊 · ${members ?: 0} 位成员"
    external -> listOfNotNull(memberTypeLabel(kind), organization?.takeIf { it.isNotBlank() }).joinToString(" · ")
    else -> "企业单聊"
}

@Composable
internal fun ForwardMessageDialog(
    state: MainUiState,
    sources: List<ChatMessage>,
    onDismiss: () -> Unit,
    onConfirm: (ForwardRequest) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("ALL") }
    var selection by remember { mutableStateOf<ForwardRequest?>(null) }
    val request = selection
    val sending = state.forwardSending
    val title = if (sources.size == 1) "转发消息" else "合并转发 ${sources.size} 条消息"
    if (request != null) {
        val target = request.target
        val valid = request.valid(state)
        AlertDialog(
            onDismissRequest = { if (!sending) selection = null },
            title = { Text("确认$title？") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("发送给", style = MaterialTheme.typography.labelMedium)
                    Text(target.title, fontWeight = FontWeight.Bold)
                    Text(target.destinationLabel(), color = MaterialTheme.colorScheme.primary)
                    if (target.external) Text("对方是外部联系人或访客，请核对信息是否允许对外发送。",
                        color = MaterialTheme.colorScheme.error)
                    Text("仅在 HaoChat 内转发消息摘要，不授予原文件访问权限。")
                    if (!valid) Text("来源或目标已变化，请返回重新选择", color = MaterialTheme.colorScheme.error)
                    if (sending) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button({ onConfirm(request) }, enabled = valid && !sending) {
                    Text(if (sending) "转发中" else if (target.external) "确认对外转发" else "确认转发")
                }
            },
            dismissButton = { TextButton({ selection = null }, enabled = !sending) { Text("返回选择") } },
        )
        return
    }
    val targets = remember(state.conversations, state.groups, query, type) {
        val keyword = query.trim()
        (state.conversations.map { it.recipient() } + state.groups.map { it.recipient() }).filter {
            (type == "ALL" || (type == "GROUP") == it.key.group) &&
                (it.title.contains(keyword, true) || it.organization?.contains(keyword, true) == true)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(query, { query = it.take(80) }, Modifier.fillMaxWidth(),
                    placeholder = { Text("搜索会话或外部组织", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true,
                    trailingIcon = {
                        if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Default.Close, "清除搜索") }
                    })
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    item {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            conversationTargetFilters().forEach { (value, label) ->
                                FilterChip(type == value, { type = value }, label = { Text(label) })
                            }
                        }
                    }
                    if (targets.isEmpty()) item { Text("没有匹配的会话", Modifier.padding(vertical = 14.dp)) }
                    items(targets, key = { it.key.slot }) { target ->
                        Row(Modifier.fillMaxWidth().clickable(enabled = target.available && !sending, role = Role.Button,
                            onClickLabel = "核对转发目标") { selection = ForwardRequest(state, sources, target) }
                            .heightIn(min = 60.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Avatar(target.title, if (target.key.group) Icons.Default.Groups else null, size = 36)
                            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                                Text(target.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(target.destinationLabel(), style = MaterialTheme.typography.bodySmall,
                                    color = if (target.external || !target.available) MaterialTheme.colorScheme.error
                                    else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("取消") } },
    )
}
