package com.haochat.mobile.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.haochat.mobile.group.CollectionDraft
import com.haochat.mobile.group.CollectionFieldKind
import com.haochat.mobile.group.GroupWorkspaceState
import com.haochat.mobile.group.newCollectionField
import com.haochat.mobile.model.CollectionFieldDefinition

@Composable
internal fun CreateCollectionTaskDialog(
    status: GroupWorkspaceState,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    onCreate: (CollectionDraft) -> Unit,
) {
    var draft by remember { mutableStateOf(CollectionDraft()) }
    var deadlineValid by remember { mutableStateOf(true) }
    var removing by remember { mutableStateOf<String?>(null) }
    val dismiss = { if (!status.writing) onDismiss() }
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(Modifier.fillMaxSize().imePadding(), topBar = {
            HaoChatDetailTopBar("发布资料收集", dismiss, subtitle = "字段、截止时间与填写要求")
        }, bottomBar = {
            Surface(shadowElevation = 3.dp) {
                Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val problem = draft.problem()
                    (status.error ?: problem)?.let { Text(it, style = MaterialTheme.typography.bodySmall,
                        color = if (status.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant) }
                    if (status.blocked) TextButton(onRetry, enabled = !status.writing && !status.loading) { Text("刷新核对") }
                    Button({ onCreate(draft) }, Modifier.fillMaxWidth(), enabled = status.ready && problem == null && deadlineValid) {
                        Text(if (status.writing) "正在发布…" else "发布收集任务")
                    }
                }
            }
        }) { padding ->
            LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(draft.title, { draft = draft.copy(title = it.take(200)) }, Modifier.fillMaxWidth(),
                            enabled = !status.writing, label = { Text("任务标题") }, singleLine = true)
                        OutlinedTextField(draft.description, { draft = draft.copy(description = it.take(1000)) }, Modifier.fillMaxWidth(),
                            enabled = !status.writing, label = { Text("填写说明（可选）") }, minLines = 2)
                        Text("普通成员只查看自己的资料，群管理员按群权限查看提交结果。", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        HorizontalDivider()
                        Text("收集字段 · ${draft.fields.size}/20", style = MaterialTheme.typography.titleMedium)
                    }
                }
                itemsIndexed(draft.fields, key = { _, field -> field.fieldKey }) { index, field ->
                    CollectionFieldEditor(field, index, draft.fields.size, !status.writing,
                        onChange = { updated -> draft = draft.copy(fields = draft.fields.map { if (it.fieldKey == field.fieldKey) updated else it }) },
                        onRemove = { removing = field.fieldKey },
                        onMove = { delta ->
                            val fields = draft.fields.toMutableList()
                            val current = fields.indexOfFirst { it.fieldKey == field.fieldKey }
                            val destination = current + delta
                            if (current >= 0 && destination in fields.indices) {
                                val item = fields.removeAt(current)
                                fields.add(destination, item)
                                draft = draft.copy(fields = fields)
                            }
                        })
                }
                item {
                    OutlinedButton({ draft = draft.copy(fields = draft.fields + newCollectionField()) }, Modifier.fillMaxWidth(),
                        enabled = !status.writing && draft.fields.size < 20) {
                        Icon(Icons.Default.Add, null)
                        Spacer(Modifier.width(8.dp))
                        Text("添加字段")
                    }
                }
                item {
                    HorizontalDivider(Modifier.padding(bottom = 16.dp))
                    GroupDeadlinePicker(draft.dueAt, !status.writing, { deadlineValid = it }, maximumDays = 180,
                        initialPresetHours = 168) { draft = draft.copy(dueAt = it) }
                }
            }
        }
        removing?.let { key ->
            val field = draft.fields.firstOrNull { it.fieldKey == key }
            AlertDialog(onDismissRequest = { removing = null }, title = { Text("移除字段") },
                text = { Text("从这份未发布表单中移除“${field?.label?.ifBlank { "未命名字段" }.orEmpty()}”？") },
                confirmButton = { TextButton({
                    if (!status.writing && draft.fields.size > 1) draft = draft.copy(fields = draft.fields.filterNot { it.fieldKey == key })
                    removing = null
                }) { Text("确认移除") } }, dismissButton = { TextButton({ removing = null }) { Text("保留") } })
        }
    }
}

@Composable
internal fun CollectionFieldEditor(
    field: CollectionFieldDefinition,
    index: Int,
    count: Int,
    enabled: Boolean,
    onChange: (CollectionFieldDefinition) -> Unit,
    onRemove: () -> Unit,
    onMove: (Int) -> Unit,
) {
    var typesOpen by remember(field.fieldKey) { mutableStateOf(false) }
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("字段 ${index + 1}", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                IconButton({ onMove(-1) }, enabled = enabled && index > 0) { Icon(Icons.Default.ArrowUpward, "上移字段 ${index + 1}") }
                IconButton({ onMove(1) }, enabled = enabled && index < count - 1) { Icon(Icons.Default.ArrowDownward, "下移字段 ${index + 1}") }
                IconButton(onRemove, enabled = enabled && count > 1) { Icon(Icons.Default.DeleteOutline, "移除字段 ${index + 1}") }
            }
            OutlinedTextField(field.label, { onChange(field.copy(label = it.take(120))) }, Modifier.fillMaxWidth(),
                enabled = enabled, label = { Text("字段名称") }, singleLine = true)
            Box {
                OutlinedButton({ typesOpen = true }, enabled = enabled) {
                    Text("类型：${CollectionFieldKind.entries.firstOrNull { it.name == field.fieldType }?.label ?: "请选择"}")
                }
                DropdownMenu(typesOpen && enabled, { typesOpen = false }) {
                    CollectionFieldKind.entries.forEach { kind ->
                        DropdownMenuItem(text = { Text(kind.label) }, onClick = {
                            onChange(field.copy(fieldType = kind.name))
                            typesOpen = false
                        })
                    }
                }
            }
            Row(Modifier.fillMaxWidth().toggleable(field.required, enabled = enabled, role = Role.Switch,
                onValueChange = { onChange(field.copy(required = it)) }), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (field.required) "必填" else "选填", style = MaterialTheme.typography.bodyMedium)
                    Text(CollectionFieldKind.entries.firstOrNull { it.name == field.fieldType }?.hint.orEmpty(),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(field.required, null, enabled = enabled)
            }
        }
    }
}
