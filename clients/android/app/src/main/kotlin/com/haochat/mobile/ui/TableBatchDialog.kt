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
import com.haochat.mobile.document.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class TableTool(val label: String) { SORT("整行排序"), PASTE("批量粘贴") }

@Composable
internal fun TableBatchDialog(
    state: NativeDocumentEditorState, tool: TableTool, initialColumn: Int, dismiss: () -> Unit, apply: (TablePlan) -> Unit,
) {
    val paste = tool == TableTool.PASTE
    var column by remember(initialColumn) { mutableStateOf((initialColumn + 1).toString()) }
    var row by remember { mutableStateOf("1") }
    var input by remember { mutableStateOf("") }
    var numeric by remember { mutableStateOf(false) }
    var descending by remember { mutableStateOf(false) }
    var reviewing by remember { mutableStateOf<TablePlan?>(null) }
    var busy by remember { mutableStateOf(false) }
    var issue by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val plan = reviewing
    val index = (column.toIntOrNull() ?: 0) - 1
    fun preview() {
        if (busy) return
        val action = if (paste) TableAction.Paste(index, (row.toIntOrNull() ?: 0) - 1, input)
            else TableAction.Sort(index, numeric, descending)
        busy = true
        issue = null
        scope.launch {
            try {
                reviewing = withContext(Dispatchers.Default) { state.previewBatch(action) }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (invalid: IllegalArgumentException) {
                issue = invalid.message ?: "请核对输入"
            } catch (_: Exception) {
                issue = "无法生成预览，请检查表格内容"
            } finally {
                busy = false
            }
        }
    }
    AlertDialog(onDismissRequest = dismiss, title = { Text(tool.label + if (plan == null) "" else "预览") },
        text = {
            key(plan) {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (plan != null) {
                        Text(plan.summary, style = MaterialTheme.typography.titleSmall)
                        if (!paste) Text(sortLabel(numeric, descending))
                        Text("变化示例（最多 6 项，长内容节选）")
                        plan.examples.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                        HorizontalDivider()
                        Text("确认后修改当前草稿，可一次撤销。")
                    } else {
                        if (paste) NumberInput("起始行（1–${state.rows.size}）", row, busy) { row = it }
                        NumberInput(if (paste) "起始列" else "排序列", column, busy) { column = it }
                        Text(state.columns.getOrNull(index)?.take(60) ?: "可选列号 1–${state.columns.size}")
                        if (paste) {
                            Text("按制表符分列、换行分行。空单元格会清空对应内容。请勿粘贴含引号转义或格内换行的表格。")
                            OutlinedTextField(input, { input = it }, minLines = 3, maxLines = 6, enabled = !busy,
                                isError = input.length > MAX_PASTE, label = { Text("在此粘贴纯文本") },
                                supportingText = { Text("${input.length} / $MAX_PASTE") })
                        } else {
                            FilterChip(numeric, { numeric = !numeric }, { Text("按十进制数字比较") }, enabled = !busy)
                            FilterChip(descending, { descending = !descending }, { Text("降序") }, enabled = !busy)
                            Text(sortLabel(numeric, descending))
                            Text("忽略首尾空白，空值排最后，同值保持原顺序。表头不参与排序。")
                        }
                        if (busy) LinearProgressIndicator()
                        issue?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        },
        confirmButton = {
            if (plan == null) TextButton(::preview, enabled = !busy && (!paste || input.length in 1..MAX_PASTE)) { Text("预览") }
            else TextButton({ apply(plan) }, enabled = plan.applicable(state)) { Text("确认修改") }
        },
        dismissButton = {
            TextButton({ if (plan == null) dismiss() else reviewing = null }) { Text(if (plan == null) "取消" else "返回调整") }
        })
}

private fun sortLabel(numeric: Boolean, descending: Boolean) =
    (if (numeric) "数字" else "文本（区分大小写，按字符编码）") + if (descending) "降序" else "升序"

@Composable
private fun NumberInput(label: String, value: String, busy: Boolean, update: (String) -> Unit) {
    OutlinedTextField(value, { if (it.length <= 4 && it.all(Char::isDigit)) update(it) },
        enabled = !busy, singleLine = true, label = { Text(label) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
}
