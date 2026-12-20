package com.haochat.mobile.document

import com.haochat.mobile.ui.DocumentSaveState
import com.haochat.mobile.ui.NativeDocumentEditorState
import com.haochat.mobile.ui.NativeDocumentKind
import com.haochat.mobile.ui.validateNativeDocument
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONObject
import java.math.BigDecimal

internal sealed interface TableAction {
    val column: Int
    class Sort(override val column: Int, val numeric: Boolean, val descending: Boolean) : TableAction
    class Paste(override val column: Int, val row: Int, val text: String) : TableAction
}

internal fun NativeDocumentEditorState.batchAllowed() = kind == NativeDocumentKind.HAOCHAT_TABLE &&
    editable && !draftRecovered && !savingVersion && saveState != DocumentSaveState.CONFLICT &&
    saveState != DocumentSaveState.AUTO_SAVING && rows.isNotEmpty() && columns.isNotEmpty()

internal class TablePlan(
    private val source: NativeDocumentEditorState,
    val rows: List<List<String>>,
    val summary: String,
    val destination: DocumentPosition,
    val examples: List<String>,
) {
    fun applicable(state: NativeDocumentEditorState) = state.batchAllowed() &&
        state.commandId == source.commandId && state.fileId == source.fileId &&
        state.baseVersion == source.baseVersion && state.revision == source.revision &&
        state.frame() == source.frame()
}

internal suspend fun NativeDocumentEditorState.previewBatch(action: TableAction): TablePlan {
    require(batchAllowed() && action.column in columns.indices) { "请检查列号和编辑状态" }
    validateNativeDocument(this)?.let { throw IllegalArgumentException(it) }
    val plan = when (action) {
        is TableAction.Sort -> sortRows(action)
        is TableAction.Paste -> pasteCells(action)
    }
    currentCoroutineContext().ensureActive()
    require(JSONObject(copy(rows = plan.rows).body()).toString().toByteArray().size <= 2_097_152) {
        "操作后的文档超过 2 MiB"
    }
    return plan
}

private class SortKey(val index: Int, val value: String, val number: BigDecimal?)
private val decimal = Regex("""[+-]?(?:[0-9]+(?:\.[0-9]*)?|\.[0-9]+)""")

private suspend fun NativeDocumentEditorState.sortRows(action: TableAction.Sort): TablePlan {
    val context = currentCoroutineContext()
    val keys = rows.mapIndexed { i, row ->
        context.ensureActive()
        val value = row[action.column].trim()
        val number = if (action.numeric && value.isNotEmpty()) {
            require(value.length <= 128 && decimal.matches(value)) { "第 ${i + 1} 行需要普通十进制数（最多 128 字符）" }
            value.toBigDecimal()
        } else null
        SortKey(i, value, number)
    }.sortedWith { a, b ->
        context.ensureActive()
        when {
            a.value.isEmpty() || b.value.isEmpty() -> a.value.isEmpty().compareTo(b.value.isEmpty())
            action.descending -> compareKeys(b, a)
            else -> compareKeys(a, b)
        }
    }
    val moved = keys.indices.filter { keys[it].index != it }
    require(moved.isNotEmpty()) { "已经是所选顺序" }
    return TablePlan(this, keys.map { rows[it.index] }, "第 ${action.column + 1} 列 · ${moved.size} 行移动",
        DocumentPosition(moved.first(), action.column), moved.take(6).map { target ->
            val key = keys[target]
            "原第 ${key.index + 1} 行 → 第 ${target + 1} 行  ${key.value.sample()}"
        })
}

private fun compareKeys(a: SortKey, b: SortKey) = if (a.number != null && b.number != null)
    a.number.compareTo(b.number) else a.value.compareTo(b.value)

private fun String.sample() = ifEmpty { "（空）" }.take(45).replace('\n', ' ').replace('\r', ' ')

internal const val MAX_PASTE = 65_536

private suspend fun NativeDocumentEditorState.pasteCells(action: TableAction.Paste): TablePlan {
    require(action.row in rows.indices) { "请输入现有行号" }
    require(action.text.length in 1..MAX_PASTE && '\u0000' !in action.text) { "请粘贴 1 至 65536 个有效字符" }
    val lines = action.text.replace("\r\n", "\n").replace('\r', '\n').removeSuffix("\n")
        .split('\n', limit = rows.size - action.row + 1)
    require(lines.size <= rows.size - action.row) { "超出表格底部，请先添加行" }
    val width = lines.first().count { it == '\t' } + 1
    require(width <= columns.size - action.column) { "超出表格右侧，请先添加列" }
    val output = rows.toMutableList()
    val examples = mutableListOf<String>()
    var changes = 0
    var cleared = 0
    lines.forEachIndexed { offset, line ->
        currentCoroutineContext().ensureActive()
        val r = action.row + offset
        val fields = line.split('\t', limit = width + 1)
        require(fields.size == width) { "粘贴内容第 ${offset + 1} 行的列数不一致" }
        val row = rows[r].toMutableList()
        fields.forEachIndexed { i, value ->
            val c = action.column + i
            require(value.length <= 10_000) { "单元格不能超过 10000 字符" }
            if (row[c] != value) {
                if (examples.size < 6) examples += "${r + 1} 行 ${c + 1} 列  ${row[c].sample()} → ${value.sample()}"
                row[c] = value
                changes++
                if (value.isEmpty()) cleared++
            }
        }
        output[r] = row
    }
    require(changes > 0) { "范围内的内容没有变化" }
    val range = "第 ${action.row + 1}–${action.row + lines.size} 行，第 ${action.column + 1}–${action.column + width} 列"
    return TablePlan(this, output, "$range\n更改 $changes 格，其中清空 $cleared 格",
        DocumentPosition(action.row, action.column), examples)
}
