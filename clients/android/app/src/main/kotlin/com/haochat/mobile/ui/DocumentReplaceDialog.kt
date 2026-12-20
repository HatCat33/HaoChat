package com.haochat.mobile.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.haochat.mobile.document.ReplacePlan
import com.haochat.mobile.document.ReplaceRequest
import com.haochat.mobile.document.planReplacement
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun DocumentReplaceDialog(
    state: NativeDocumentEditorState, initial: String, dismiss: () -> Unit, apply: (ReplacePlan) -> Unit,
) {
    val table = state.kind == NativeDocumentKind.HAOCHAT_TABLE
    var find by remember { mutableStateOf(initial) }
    var replacement by remember { mutableStateOf("") }
    var exact by remember { mutableStateOf(true) }
    var column by remember { mutableStateOf("") }
    var reviewing by remember { mutableStateOf<ReplacePlan?>(null) }
    var busy by remember { mutableStateOf(false) }
    var issue by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val plan = reviewing
    fun preview() {
        if (busy || find.isEmpty()) return
        val index = column.toIntOrNull()?.takeIf { it in 1..state.columns.size }?.minus(1)
        if (column.isNotEmpty() && index == null) {
            issue = "请输入现有列号"
            return
        }
        val request = ReplaceRequest(find, replacement, exact, index)
        busy = true
        issue = null
        scope.launch {
            try {
                reviewing = withContext(Dispatchers.Default) { state.planReplacement(request) }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (invalid: IllegalArgumentException) {
                issue = invalid.message
            } catch (_: Exception) {
                issue = "无法生成预览，请检查文档内容"
            } finally { busy = false }
        }
    }
    fun back() { if (plan != null) reviewing = null else dismiss() }
    AlertDialog(
        onDismissRequest = ::back,
        title = { Text(if (plan == null) "查找并替换" else "核对替换内容") },
        text = {
            key(plan) {
                Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (plan == null) {
                        Text(if (table) "仅处理单元格正文，不改变列名" else "仅处理段落正文，不改变标题")
                        OutlinedTextField(find, { if (it.length <= 100) find = it }, label = { Text("查找内容") },
                            enabled = !busy, maxLines = 3)
                        OutlinedTextField(replacement, { if (it.length <= 500) replacement = it },
                            label = { Text("替换为（留空将删除）") }, enabled = !busy, maxLines = 3)
                        if (table) OutlinedTextField(column, { column = it.filter(Char::isDigit).take(3) },
                            label = { Text("列号 1–${state.columns.size}（留空为所有列）") },
                            enabled = !busy, singleLine = true)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(exact, { exact = it }, enabled = !busy)
                            Text("区分大小写")
                        }
                        issue?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    } else {
                        Text("将修改 ${plan.changedFields} ${if (table) "个单元格" else "个段落"}，共 ${plan.occurrences} 处")
                        Text(if (replacement.isEmpty()) "删除全部匹配内容" else "替换为「$replacement」",
                            color = if (replacement.isEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                        Text("以下为前 ${plan.examples.size} 项局部预览。应用后可撤销，正式版需另行保存。")
                        plan.examples.forEach { example ->
                            val row = example.position.row + 1
                            HorizontalDivider()
                            Text(if (table) "第 $row 行 · 第 ${example.position.column + 1} 列" else "第 $row 段")
                            Text("原文  ${example.before}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("修改  ${example.after.ifEmpty { "（空）" }}", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (plan == null) Button(::preview, enabled = !busy && find.isNotEmpty()) {
                Text(if (busy) "正在核对…" else "预览改动")
            } else Button({ if (reviewing === plan) { reviewing = null; apply(plan) } },
                enabled = plan.applicable(state)) { Text(if (replacement.isEmpty()) "确认删除" else "应用替换") }
        },
        dismissButton = { TextButton(::back) { Text(if (plan == null) "取消" else "返回修改") } },
    )
}
