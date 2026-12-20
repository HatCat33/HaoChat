package com.haochat.mobile.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.haochat.mobile.group.CollectionFieldKind
import com.haochat.mobile.group.GroupWorkspaceState
import com.haochat.mobile.group.collectionValueProblem
import com.haochat.mobile.group.editableAnswers
import com.haochat.mobile.group.reviewAnswers
import com.haochat.mobile.model.CollectionField
import com.haochat.mobile.model.CollectionTask
import java.time.LocalDate

@Composable
internal fun CollectionSubmissionDialog(task: CollectionTask, user: String, status: GroupWorkspaceState, canSubmit: Boolean,
    changed: Boolean, onReload: () -> Unit,
    onRetry: () -> Unit, onDismiss: () -> Unit, onSubmit: (Map<String, String>) -> Unit) {
    val values = remember(task.id) { mutableStateMapOf<String, String>().apply {
        task.editableAnswers(user)?.forEach { (key, value) -> put(key, value) }
    } }
    val answers = task.reviewAnswers(values, user)
    var review by remember(canSubmit, status.ready, answers) { mutableStateOf(false) }
    if (review && answers != null && canSubmit && status.ready) {
        AlertDialog(onDismissRequest = { review = false }, title = { Text("核对资料") }, text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(task.title, style = MaterialTheme.typography.titleMedium)
                if (task.mySubmission != null) Text("提交后将更新本人上次填写的内容。")
                task.fields.sortedBy { it.sortOrder }.forEach { field ->
                    Column {
                        Text(field.label, style = MaterialTheme.typography.labelMedium)
                        Text(answers[field.fieldKey].orEmpty().ifBlank { "未填写" })
                    }
                }
            }
        }, confirmButton = { Button({ if (review) { review = false; onSubmit(answers) } }) { Text("确认提交") } },
            dismissButton = { TextButton({ review = false }) { Text("返回修改") } })
        return
    }
    AlertDialog(onDismissRequest = { if (!status.writing) onDismiss() }, title = { Text("填写资料") }, text = {
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(task.title, style = MaterialTheme.typography.titleSmall)
            if (task.description.isNotBlank()) Text(task.description, style = MaterialTheme.typography.bodySmall)
            task.fields.sortedBy { it.sortOrder }.forEach { field ->
                key(field.fieldKey) {
                    CollectionValueField(field, values[field.fieldKey].orEmpty(), enabled = !status.writing && canSubmit,
                        onChange = { values[field.fieldKey] = it })
                }
            }
            status.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (status.blocked) TextButton(onRetry, enabled = !status.loading && !status.writing) { Text("刷新核对") }
            if (changed && !status.loading) {
                Text("表单或本人提交内容已变化。重新载入将舍弃本页修改。", color = MaterialTheme.colorScheme.error)
                TextButton(onReload, enabled = status.ready) { Text("放弃修改并载入最新内容") }
            } else if (!canSubmit && !status.loading) Text("该任务当前不可提交，已有输入暂留在本页供核对。", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }, confirmButton = { Button({ review = true }, enabled = status.ready && canSubmit && answers != null) {
        Text(if (status.writing) "正在提交…" else "核对资料")
    } },
        dismissButton = { TextButton(onDismiss, enabled = !status.writing) { Text("取消") } })
}

@Composable
internal fun CollectionValueField(field: CollectionField, value: String, enabled: Boolean, onChange: (String) -> Unit) {
    val kind = CollectionFieldKind.entries.firstOrNull { it.name == field.fieldType }
    val problem = collectionValueProblem(field, value)
    val showProblem = value.isNotBlank() || kind == null
    var dateOpen by remember(field.fieldKey) { mutableStateOf(false) }
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedTextField(value, { onChange(it.take(kind?.maxLength ?: 500)) }, Modifier.fillMaxWidth(),
            enabled = enabled && kind != null, readOnly = kind == CollectionFieldKind.DATE,
            label = { Text(field.label + if (field.required) " *" else "（选填）") },
            minLines = if (kind == CollectionFieldKind.LONG_TEXT) 3 else 1,
            singleLine = kind != CollectionFieldKind.LONG_TEXT,
            isError = showProblem && problem != null,
            supportingText = { Text(if (showProblem && problem != null) problem else kind?.hint.orEmpty()) },
            keyboardOptions = KeyboardOptions(keyboardType = if (kind == CollectionFieldKind.NUMBER) KeyboardType.Decimal else KeyboardType.Text))
        if (kind == CollectionFieldKind.DATE) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton({ dateOpen = true }, enabled = enabled) { Text("选择日期") }
            if (!field.required && value.isNotBlank()) TextButton({ onChange("") }, enabled = enabled) { Text("清空") }
        }
    }
    if (dateOpen && enabled) DisposableEffect(context, field.fieldKey) {
        val selected = runCatching { LocalDate.parse(value) }.getOrDefault(LocalDate.now())
        val dialog = DatePickerDialog(context, { _, year, month, day ->
            onChange(LocalDate.of(year, month + 1, day).toString())
            dateOpen = false
        }, selected.year, selected.monthValue - 1, selected.dayOfMonth)
        dialog.setOnDismissListener { dateOpen = false }
        dialog.show()
        onDispose { dialog.dismiss() }
    }
}
