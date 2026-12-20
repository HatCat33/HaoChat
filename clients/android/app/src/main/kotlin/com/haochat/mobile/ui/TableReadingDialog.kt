package com.haochat.mobile.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.haochat.mobile.document.DocumentPosition
import com.haochat.mobile.document.readRow

@Composable
internal fun TableReadingDialog(
    state: NativeDocumentEditorState, visible: List<Int>, initialRow: Int, dismiss: () -> Unit,
    locate: (DocumentPosition) -> Unit,
) {
    var row by remember(initialRow) { mutableIntStateOf(initialRow) }
    var filter by remember { mutableStateOf("") }
    val page = remember(row, filter, state.rows, state.columns, visible) { state.readRow(visible, row, filter) }
    if (page == null) {
        LaunchedEffect(Unit) { dismiss() }
        return
    }
    AlertDialog(onDismissRequest = dismiss, title = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("第 ${page.row + 1} 行", Modifier.weight(1f))
            Text("${page.position} / ${page.total}", style = MaterialTheme.typography.labelLarge)
        }
    }, text = {
        key(row, filter) {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 440.dp)) {
                item {
                    Text("${page.fields.size} 个字段 · 点按返回对应单元格", style = MaterialTheme.typography.labelLarge)
                }
                if (page.fields.isEmpty()) item { Text("本行没有匹配字段", Modifier.padding(vertical = 18.dp)) }
                items(page.fields, key = { it }) { column ->
                    Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "定位到原表格") {
                        locate(DocumentPosition(row, column))
                    }.padding(vertical = 12.dp)) {
                        Text("${column + 1} · ${state.columns[column]}", style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(5.dp))
                        val value = state.rows[row][column]
                        Text(value.ifEmpty { "（空单元格）" }, style = MaterialTheme.typography.bodyLarge)
                    }
                    HorizontalDivider()
                }
            }
        }
    }, confirmButton = {
        Column(Modifier.fillMaxWidth()) {
            OutlinedTextField(filter, { filter = it.take(100) }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("筛选列名或内容") }, trailingIcon = {
                    if (filter.isNotEmpty()) TextButton({ filter = "" }) { Text("清空") }
                })
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton({ page.previous?.let { row = it } }, enabled = page.previous != null) { Text("上一行") }
                TextButton({ page.next?.let { row = it } }, enabled = page.next != null) { Text("下一行") }
                TextButton(dismiss) { Text("关闭") }
            }
        }
    })
}
