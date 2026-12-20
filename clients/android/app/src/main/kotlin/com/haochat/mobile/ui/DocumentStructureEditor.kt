package com.haochat.mobile.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.platform.LocalDensity
import com.haochat.mobile.document.DocumentPosition
import com.haochat.mobile.document.matchPosition
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.haochat.mobile.document.Axis
import com.haochat.mobile.document.batchAllowed
import com.haochat.mobile.document.StructureAction
import com.haochat.mobile.document.StructureEdit
import com.haochat.mobile.document.matchingIndices

@Composable
internal fun DocumentStructureEditor(
    state: NativeDocumentEditorState,
    editable: Boolean,
    onBlocks: (List<String>) -> Unit,
    onTable: (List<String>, List<List<String>>) -> Unit,
    onBatch: (com.haochat.mobile.document.TablePlan) -> Boolean,
    modifier: Modifier,
) {
    val table = state.kind == NativeDocumentKind.HAOCHAT_TABLE
    val axis = if (table) Axis.ROW else Axis.PARAGRAPH
    val count = if (table) state.rows.size else state.blocks.size
    var search by remember(state.fileId) { mutableStateOf<String?>(null) }
    var pending by remember(state.fileId, state.revision, editable) { mutableStateOf<StructureEdit?>(null) }
    var target by remember(state.fileId) { mutableStateOf<Int?>(null) }
    var locate by remember(state.fileId) { mutableStateOf(false) }
    var coordinate by remember(state.fileId) { mutableStateOf<DocumentPosition?>(null) }
    var replace by remember(state.fileId, state.baseVersion, state.revision, editable) { mutableStateOf(false) }
    if (replace && editable) DocumentReplaceDialog(state, search.orEmpty(), { replace = false }) { plan ->
        if (plan.applicable(state)) {
            replace = false
            search = null
            val updated = plan.updated
            if (table) onTable(updated.columns, updated.rows) else onBlocks(updated.blocks)
            coordinate = plan.examples.firstOrNull()?.position
        }
    }
    var reading by remember(state.fileId, state.baseVersion, state.revision, state.commandId, editable) {
        mutableStateOf<Int?>(null)
    }
    var initialColumn by remember { mutableIntStateOf(0) }
    val batchEnabled = editable && state.batchAllowed()
    var tool by remember(state.commandId, state.fileId, state.revision, state.baseVersion, batchEnabled) {
        mutableStateOf<TableTool?>(null)
    }
    if (batchEnabled) tool?.let { selected ->
        TableBatchDialog(state, selected, initialColumn, { tool = null }) { plan ->
            tool = null
            if (onBatch(plan)) coordinate = plan.destination
        }
    }
    val density = LocalDensity.current
    BackHandler(search != null) { search = null }
    if (locate) DocumentPositionDialog(state, { locate = false }) {
        locate = false
        search = null
        coordinate = it
    }
    val visible = remember(state.blocks, state.rows, search) { state.matchingIndices(search.orEmpty()) }
    reading?.let { row ->
        TableReadingDialog(state, visible, row, { reading = null }) { cell ->
            reading = null
            search = null
            coordinate = cell
        }
    }
    val listState = rememberLazyListState()
    val horizontal = rememberScrollState()
    val filter = !search.isNullOrBlank()
    fun apply(edit: StructureEdit) {
        if (!editable || !edit.allowed(state)) return
        val next = edit.apply(state)
        if (table) onTable(next.columns, next.rows) else onBlocks(next.blocks)
        if (edit.action != StructureAction.DELETE) {
            search = null
            if (edit.axis != Axis.COLUMN) target = when (edit.action) {
                StructureAction.EARLIER -> edit.index - 1
                StructureAction.LATER, StructureAction.AFTER -> edit.index + 1
                else -> edit.index
            }
        }
    }
    val request: (StructureEdit) -> Unit = {
        if (it.action == StructureAction.DELETE) pending = it else apply(it)
    }
    LaunchedEffect(coordinate, count, search) {
        val destination = coordinate ?: return@LaunchedEffect
        if (destination.row in 0 until count && !filter) {
            listState.scrollToItem(destination.row)
            if (table) horizontal.scrollTo(with(density) { (192 * destination.column).dp.roundToPx() })
        }
        coordinate = null
    }
    LaunchedEffect(search, target, count) {
        val destination = target
        if (destination != null && destination in 0 until count) {
            listState.scrollToItem(destination)
            target = null
        } else if (filter && visible.isNotEmpty()) listState.scrollToItem(0)
    }
    pending?.let { edit ->
        AlertDialog(onDismissRequest = { pending = null },
            title = { Text("删除第 ${edit.index + 1} ${edit.axis.label()}？") },
            text = { Text("该范围的内容也会被删除。保存前可以撤销。") },
            confirmButton = { TextButton({ pending = null; apply(edit) }, enabled = edit.allowed(state)) { Text("确认删除") } },
            dismissButton = { TextButton({ pending = null }) { Text("取消") } })
    }
    Column(modifier.fillMaxWidth()) {
        if (search != null) {
            OutlinedTextField(search.orEmpty(), { search = it.take(100) }, Modifier.fillMaxWidth(),
                singleLine = true, label = { Text(if (table) "在行内查找" else "查找段落") },
                trailingIcon = { IconButton({ search = null }) { Icon(Icons.Default.Close, "关闭查找") } },
                supportingText = { Text("匹配 ${visible.size} / $count · 点击序号返回原文") })
            if (filter) Row {
                if (editable) TextButton({ replace = true }) { Text("查找并替换") }
                if (table && visible.isNotEmpty()) TextButton({ reading = visible.first() }) { Text("逐行查看结果") }
            }
        } else Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ search = "" }) { Icon(Icons.Default.Search, "在文档内查找") }
            TextButton({ locate = true }) { Text("定位") }
            if (editable) TextButton({ replace = true }) { Text("替换") }
            if (table && visible.isNotEmpty()) TextButton({
                reading = visible.getOrNull(listState.firstVisibleItemIndex) ?: visible.first()
            }) { Text("逐行查看") }
            if (table && editable) TableTool.entries.forEach { action ->
                TextButton({ initialColumn = 0; tool = action }, enabled = batchEnabled) { Text(action.label) }
            }
            Text(if (table) "$count 行 × ${state.columns.size} 列" else "$count 段 · ${state.blocks.sumOf { it.length }} 字符",
                style = MaterialTheme.typography.labelMedium)
            if (editable) {
                val add = StructureEdit(axis, count, StructureAction.BEFORE)
                TextButton({ apply(add) }, enabled = add.allowed(state)) { Text("＋${axis.label()}") }
                if (table) {
                    val column = StructureEdit(Axis.COLUMN, state.columns.size, StructureAction.BEFORE)
                    TextButton({ apply(column) }, enabled = column.allowed(state)) { Text("＋列") }
                }
            }
        }
        if (filter && visible.isEmpty()) Text("没有找到匹配内容", Modifier.padding(12.dp))
        val width = if (table) Modifier.horizontalScroll(horizontal).width((64 + state.columns.size * 192).dp)
            else Modifier.fillMaxWidth()
        Column(width.weight(1f)) {
            if (table) Row(verticalAlignment = Alignment.CenterVertically) {
                Text("行号", Modifier.width(64.dp).padding(start = 8.dp))
                state.columns.forEachIndexed { i, name ->
                    OutlinedTextField(name, { newName -> onTable(state.columns.replaced(i, newName), state.rows) },
                        Modifier.width(192.dp), readOnly = !editable || filter, singleLine = true,
                        label = { Text("第 ${i + 1} 列") }, trailingIcon = {
                            if (editable && !filter) StructureMenu(state, Axis.COLUMN, i, request, batchEnabled) {
                                initialColumn = i
                                tool = TableTool.SORT
                            }
                        })
                }
            }
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                items(visible, key = { it }) { i ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        when {
                            filter -> TextButton({
                                coordinate = state.matchPosition(i, search.orEmpty())
                                search = null
                            }, Modifier.width(64.dp)) { Text("${i + 1}") }
                            table && editable -> StructureMenu(state, axis, i, request, true) { reading = i }
                            table -> TextButton({ reading = i }, Modifier.width(64.dp), contentPadding = PaddingValues(0.dp)) {
                                Text("${i + 1}")
                            }
                            editable -> StructureMenu(state, axis, i, request)
                            else -> Text("${i + 1}", Modifier.width(64.dp).padding(start = 8.dp))
                        }
                        if (table) state.rows[i].forEachIndexed { c, text ->
                            OutlinedTextField(text, { value ->
                                onTable(state.columns, state.rows.replaced(i, state.rows[i].replaced(c, value)))
                            }, Modifier.width(192.dp), readOnly = !editable || filter, maxLines = 5,
                                label = { Text("${state.columns[c]} · ${i + 1}", maxLines = 1) })
                        } else OutlinedTextField(state.blocks[i], { value ->
                            onBlocks(state.blocks.replaced(i, value))
                        }, Modifier.weight(1f), readOnly = !editable || filter, placeholder = { Text("第 ${i + 1} 段") })
                    }
                }
            }
        }
    }
}

private fun Axis.label() = when (this) {
    Axis.COLUMN -> "列"
    Axis.ROW -> "行"
    Axis.PARAGRAPH -> "段落"
}

private fun <T> List<T>.replaced(index: Int, value: T) = toMutableList().apply { set(index, value) }

@Composable
private fun StructureMenu(
    state: NativeDocumentEditorState, axis: Axis, index: Int, request: (StructureEdit) -> Unit,
    extraEnabled: Boolean = false, extra: (() -> Unit)? = null,
) {
    var expanded by remember(state.revision, axis, index) { mutableStateOf(false) }
    val column = axis == Axis.COLUMN
    Box {
        if (column) IconButton({ expanded = true }) { Icon(Icons.Default.MoreVert, "第 ${index + 1} 列操作") }
        else TextButton({ expanded = true }, Modifier.width(64.dp), contentPadding = PaddingValues(0.dp)) {
            Text("${index + 1}")
            Icon(Icons.Default.MoreVert, "第 ${index + 1} ${axis.label()}操作", Modifier.size(16.dp))
        }
        DropdownMenu(expanded, { expanded = false }) {
            if (extra != null) DropdownMenuItem(text = { Text(if (column) "按此列排序" else "逐行查看") },
                enabled = extraEnabled, onClick = { expanded = false; extra() })
            StructureAction.entries.forEach { action ->
                val edit = StructureEdit(axis, index, action)
                val label = when (action) {
                    StructureAction.BEFORE -> if (column) "左侧插入" else "上方插入"
                    StructureAction.AFTER -> if (column) "右侧插入" else "下方插入"
                    StructureAction.EARLIER -> if (column) "左移" else "上移"
                    StructureAction.LATER -> if (column) "右移" else "下移"
                    StructureAction.DELETE -> "删除${axis.label()}"
                }
                DropdownMenuItem(text = { Text(label) }, enabled = edit.allowed(state),
                    onClick = { expanded = false; request(edit) })
            }
        }
    }
}
