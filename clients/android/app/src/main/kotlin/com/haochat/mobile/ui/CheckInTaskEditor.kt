package com.haochat.mobile.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.haochat.mobile.group.CheckInDraft
import com.haochat.mobile.group.GroupWorkspaceState

@Composable
internal fun CreateGroupCheckInDialog(status: GroupWorkspaceState, locationError: String?, onRetry: () -> Unit,
    onDismiss: () -> Unit, onCreate: (CheckInDraft) -> Unit) {
    var draft by remember { mutableStateOf(CheckInDraft()) }
    var startValid by remember { mutableStateOf(true) }
    var endValid by remember { mutableStateOf(true) }
    AlertDialog(onDismissRequest = { if (!status.writing) onDismiss() }, title = { Text("创建群签到") }, text = {
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(draft.title, { draft = draft.copy(title = it.take(200)) }, enabled = !status.writing,
                label = { Text("签到标题") })
            OutlinedTextField(draft.purpose, { draft = draft.copy(purpose = it.take(500)) }, enabled = !status.writing,
                label = { Text("定位用途告知") }, minLines = 2)
            OutlinedTextField(draft.radius, { draft = draft.copy(radius = it.filter(Char::isDigit).take(4)) }, enabled = !status.writing,
                label = { Text("范围（米，20–5000）") })
            Text("签到中心取你点击创建后的当前位置，仅用于本次签到范围。", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            HorizontalDivider()
            Text("开始安排", style = MaterialTheme.typography.labelLarge)
            listOf(true to "立即开始", false to "计划开始").forEach { (immediate, label) ->
                Row(Modifier.fillMaxWidth().selectable(draft.immediate == immediate, enabled = !status.writing,
                    role = Role.RadioButton, onClick = { draft = draft.copy(immediate = immediate) }), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(draft.immediate == immediate, null, enabled = !status.writing)
                    Text(label, Modifier.padding(start = 8.dp))
                }
            }
            if (!draft.immediate) GroupDeadlinePicker(draft.startsAt, !status.writing, { startValid = it },
                maximumDays = 30, initialPresetHours = 1, title = "开始时间") { draft = draft.copy(startsAt = it) }
            GroupDeadlinePicker(draft.endsAt, !status.writing, { endValid = it }, maximumDays = 30,
                initialPresetHours = null, title = "结束时间") { draft = draft.copy(endsAt = it) }
            (locationError ?: status.error ?: draft.problem())?.let { Text(it, color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall) }
            if (status.blocked) TextButton(onRetry, enabled = !status.writing && !status.loading) { Text("刷新核对") }
        }
    }, confirmButton = { Button({ onCreate(draft) }, enabled = status.ready && draft.problem() == null && endValid &&
        (draft.immediate || startValid)) { Text(if (status.writing) "正在处理…" else "定位并创建") } },
        dismissButton = { TextButton(onDismiss, enabled = !status.writing) { Text("取消") } })
}
