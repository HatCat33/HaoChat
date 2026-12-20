package com.haochat.mobile.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.haochat.mobile.document.DocumentPosition
import com.haochat.mobile.document.position

@Composable
internal fun DocumentPositionDialog(
    state: NativeDocumentEditorState,
    dismiss: () -> Unit,
    go: (DocumentPosition) -> Unit,
) {
    val table = state.kind == NativeDocumentKind.HAOCHAT_TABLE
    val size = if (table) state.rows.size else state.blocks.size
    var row by remember { mutableStateOf("") }
    var column by remember { mutableStateOf("1") }
    val position = state.position(row, column)
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(if (table) "定位单元格" else "定位段落") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (size == 0) Text(if (table) "当前表格没有数据行" else "当前文档没有段落")
                else {
                    NumberEntry(if (table) "行号" else "段号", size, row) { row = it }
                    if (table) NumberEntry("列号", state.columns.size, column) { column = it }
                    if (row.isNotEmpty() && position == null) Text("请输入范围内的序号", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = { Button({ position?.let(go) }, enabled = position != null) { Text("定位") } },
        dismissButton = { TextButton(dismiss) { Text("取消") } },
    )
}

@Composable
private fun NumberEntry(label: String, max: Int, value: String, change: (String) -> Unit) {
    OutlinedTextField(value, { if (it.length <= 6 && it.all { c -> c in '0'..'9' }) change(it) },
        modifier = Modifier.fillMaxWidth(), label = { Text("$label · 1 至 $max") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
}
