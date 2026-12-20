package com.haochat.mobile.ui


import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.haochat.mobile.*
import com.haochat.mobile.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import kotlinx.coroutines.CancellationException

@Composable
internal fun ApprovalSubmissionDialog(
    definition: ApprovalDefinition,
    attachments: List<SecureFile>,
    writing: Boolean,
    receipt: String?,
    onDismiss: () -> Unit,
    onUploadAttachment: (String, String, ByteArray) -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onError: (String) -> Unit,
    onSubmit: (String, Map<String, String>) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by remember(definition.id) { mutableStateOf("") }
    var values by remember(definition.id) { mutableStateOf(emptyMap<String, String>()) }
    val unsupported = definition.fields.any { it.type !in setOf("TEXT", "NUMBER", "DATE", "SELECT") }
    var pending by remember { mutableStateOf<ApprovalUpload?>(null) }
    var choosing by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }
    var review by remember(title, values, attachments, writing) { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    val busy = choosing || reading || writing
    fun dismiss() {
        if (busy) return
        if (approvalDraftChanged(title, values, attachments.size)) leaving = true else onDismiss()
    }
    val attachmentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (!choosing) return@rememberLauncherForActivityResult
        choosing = false
        if (uri != null && !writing && canAddApprovalAttachment(attachments.size)) {
            reading = true
            scope.launch {
                try {
                    pending = withContext(Dispatchers.IO) {
                        val type = context.contentResolver.getType(uri) ?: "application/octet-stream"
                        val name = queryDisplayName(context, uri)
                        val bytes = context.contentResolver.openInputStream(uri)?.use(::readLimited)
                            ?: error("无法读取所选文件")
                        ApprovalUpload(name, type, bytes)
                    }
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    onError("文件读取失败，请选择可访问且不超过 10 MB 的非空文件")
                } finally {
                    reading = false
                }
            }
        }
    }
    if (leaving) {
        AlertDialog(onDismissRequest = { leaving = false }, title = { Text("放弃本次申请？") },
            text = { Text("表单修改将丢失，已上传的文件仍保留在安全文件库。") },
            confirmButton = { TextButton(onDismiss) { Text("放弃申请") } },
            dismissButton = { TextButton({ leaving = false }) { Text("继续填写") } })
        return
    }
    pending?.let { upload ->
        AlertDialog(onDismissRequest = { pending = null }, title = { Text("上传审批附件？") },
            text = { Text("${upload.name} · ${formatBytes(upload.bytes.size.toLong())}\n将上传到安全文件库并加入「${definition.name}」。移除附件不会删除原文件。") },
            confirmButton = {
                Button({
                    if (pending === upload) {
                        pending = null
                        onUploadAttachment(upload.name, upload.type, upload.bytes)
                    }
                }, enabled = !busy && canAddApprovalAttachment(attachments.size)) { Text("确认上传") }
            },
            dismissButton = { TextButton({ pending = null }) { Text("取消") } })
        return
    }
    if (review) {
        AlertDialog(onDismissRequest = { review = false }, title = { Text("核对申请") },
            text = {
                LazyColumn(Modifier.heightIn(max = 440.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    item { Text(definition.name, color = MaterialTheme.colorScheme.primary) }
                    item { Text(title.trim(), fontWeight = FontWeight.SemiBold) }
                    items(definition.fields) { field ->
                        Column {
                            Text(field.label, style = MaterialTheme.typography.labelMedium)
                            Text(values[field.key].orEmpty().trim().ifEmpty { "未填写" })
                        }
                    }
                    item { Text("附件 ${attachments.size} 份 · 参与者可预览") }
                    items(attachments) { Text("${it.displayName} · ${formatBytes(it.sizeBytes)}") }
                }
            },
            confirmButton = { Button({ if (review) { review = false; onSubmit(title, values) } },
                enabled = !busy) { Text("确认提交") } },
            dismissButton = { TextButton({ review = false }) { Text("返回修改") } })
        return
    }
    AlertDialog(
        onDismissRequest = ::dismiss,
        title = { Text(definition.name) },
        text = {
            LazyColumn(Modifier.heightIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (definition.description.isNotBlank()) item {
                    Text(definition.description, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                item {
                    OutlinedTextField(title, { title = it.take(200) }, Modifier.fillMaxWidth(),
                        label = { Text("申请标题 *") }, singleLine = true,
                        supportingText = { Text("${title.length}/200") })
                }
                items(definition.fields, key = { it.key }) { field ->
                    ApprovalFieldInput(field, values[field.key].orEmpty()) { value ->
                        values = values + (field.key to value)
                    }
                }
                if (unsupported) item {
                    Text("该审批包含当前客户端暂不支持的字段，请使用 Web 入口提交。",
                        color = MaterialTheme.colorScheme.error)
                }
                item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("审批附件 ${attachments.size}/10", fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f))
                        TextButton(
                            onClick = {
                                choosing = true
                                try { attachmentLauncher.launch(arrayOf("*/*")) }
                                catch (_: Exception) { choosing = false; onError("无法打开文件选择器") }
                            },
                            enabled = !busy && canAddApprovalAttachment(attachments.size),
                        ) { Text(if (reading) "读取中…" else "添加文件") }
                    }
                    Text("文件先进入安全文件库；提交后仅向当前审批参与者授予预览权限。",
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                items(attachments, key = { it.id }) { file ->
                    ListItem(
                        headlineContent = { Text(file.displayName, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(formatBytes(file.sizeBytes)) },
                        leadingContent = { Icon(fileMediaIcon(file.mediaType), null) },
                        trailingContent = {
                            IconButton({ onRemoveAttachment(file.id) }, enabled = !busy) { Icon(Icons.Default.Close, "移除附件") }
                        },
                    )
                }
            }
        },
        confirmButton = {
            Column {
                receipt?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                val problem = validateApprovalForm(definition.fields, values)
                if (problem != null) Text(problem, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error)
                Button({ review = true }, enabled = !busy && title.isNotBlank() && problem == null && !unsupported) {
                    Text(if (writing) "处理中…" else "核对申请")
                }
            }
        },
        dismissButton = { TextButton(::dismiss, enabled = !busy) { Text("取消") } },
    )
}

private class ApprovalUpload(val name: String, val type: String, val bytes: ByteArray)

internal fun canAddApprovalAttachment(count: Int): Boolean = count in 0..9

@Composable
private fun ApprovalFieldInput(field: ApprovalFormField, value: String, onValue: (String) -> Unit) {
    if (field.type == "SELECT") {
        var expanded by remember(field.key) { mutableStateOf(false) }
        Column {
            Text("${field.label}${if (field.required) " *" else ""}", fontSize = 12.sp)
            Box {
                OutlinedButton({ expanded = true }, Modifier.fillMaxWidth()) {
                    Text(value.ifBlank { "请选择" }, Modifier.weight(1f))
                    Icon(Icons.Default.ArrowDropDown, null)
                }
                DropdownMenu(expanded, { expanded = false }) {
                    field.options.forEach { option ->
                        DropdownMenuItem(text = { Text(option) }, onClick = { expanded = false; onValue(option) })
                    }
                }
            }
        }
    } else {
        OutlinedTextField(
            value = value,
            trailingIcon = if (field.type == "DATE") ({ FormCalendar(field.label, value, onValue) }) else null,
            onValueChange = { onValue(it.take(2000)) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("${field.label}${if (field.required) " *" else ""}") },
            placeholder = { Text(approvalFieldHint(field.type)) },
            minLines = if (field.type == "TEXT") 2 else 1,
            maxLines = if (field.type == "TEXT") 5 else 1,
            singleLine = field.type != "TEXT",
        )
    }
}

internal fun approvalFieldHint(type: String): String = when (type) {
    "NUMBER" -> "请输入数字"
    "DATE" -> "请输入日期，例如 2026-12-06"
    "TEXT" -> "请输入内容"
    else -> type
}

