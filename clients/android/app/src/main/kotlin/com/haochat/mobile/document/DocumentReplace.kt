package com.haochat.mobile.document

import com.haochat.mobile.ui.DocumentSaveState
import com.haochat.mobile.ui.NativeDocumentEditorState
import com.haochat.mobile.ui.NativeDocumentKind
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONObject

internal class ReplaceRequest(
    val find: String, val replacement: String, val matchCase: Boolean, val column: Int?,
)

internal class ReplaceExample(val position: DocumentPosition, val before: String, val after: String)

internal class ReplacePlan(
    private val original: NativeDocumentEditorState,
    val updated: NativeDocumentEditorState,
    val occurrences: Int,
    val changedFields: Int,
    val examples: List<ReplaceExample>,
) {
    fun applicable(current: NativeDocumentEditorState) = current.canReplace() &&
        current.fileId == original.fileId && current.baseVersion == original.baseVersion &&
        current.kind == original.kind && current.revision == original.revision && current.frame() == original.frame()
}

private fun NativeDocumentEditorState.canReplace() =
    editable && !savingVersion && !draftRecovered && saveState != DocumentSaveState.CONFLICT

internal suspend fun NativeDocumentEditorState.planReplacement(request: ReplaceRequest): ReplacePlan {
    require(canReplace()) { "当前文档不可编辑" }
    require(request.find.isNotEmpty() && request.find.length <= 100 && request.replacement.length <= 500) {
        "请输入查找内容（最多 100 字符），替换内容最多 500 字符"
    }
    val table = kind == NativeDocumentKind.HAOCHAT_TABLE
    require(request.column == null || table && request.column in columns.indices) { "指定列不可用" }
    val context = currentCoroutineContext()
    val examples = mutableListOf<ReplaceExample>()
    var occurrences = 0
    var fields = 0
    var total = 0L
    fun account(text: String) {
        total += text.length
        require(total <= 2_097_152L) { "替换后文档超过大小限制" }
    }
    fun replace(text: String, row: Int, column: Int): String {
        if (request.column != null && column != request.column) {
            account(text)
            return text
        }
        var start = 0
        var found = 0
        var first = -1
        while (start < text.length) {
            val offset = text.indexOf(request.find, start, ignoreCase = !request.matchCase)
            if (offset < 0) break
            if (!text.regionMatches(offset, request.replacement, 0, request.replacement.length) ||
                request.find.length != request.replacement.length) {
                if (first < 0) first = offset
                found++
            }
            start = offset + request.find.length
        }
        if (found == 0) {
            account(text)
            return text
        }
        val length = text.length.toLong() + found.toLong() * (request.replacement.length - request.find.length)
        require(length <= 10_000) { "替换后单个段落或单元格超过 10000 字符" }
        val changed = text.replace(request.find, request.replacement, ignoreCase = !request.matchCase)
        account(changed)
        if (text == changed) return text
        fields++
        occurrences += found
        if (examples.size < 6) {
            val from = (first - 25).coerceAtLeast(0)
            examples += ReplaceExample(DocumentPosition(row, column), text.drop(from).take(120), changed.drop(from).take(120))
        }
        return changed
    }
    val result = if (table) copy(rows = rows.mapIndexed { r, row ->
        context.ensureActive()
        require(row.size == columns.size) { "行列结构已变化，请重新读取" }
        var changed: MutableList<String>? = null
        row.forEachIndexed { c, text ->
            val next = replace(text, r, c)
            if (text != next) {
                val values = changed ?: row.toMutableList().also { changed = it }
                values[c] = next
            }
        }
        changed ?: row
    }) else copy(blocks = blocks.mapIndexed { i, text ->
        context.ensureActive()
        replace(text, i, 0)
    })
    require(fields > 0) { "没有需要替换的内容" }
    context.ensureActive()
    require(JSONObject(result.body()).toString().toByteArray(Charsets.UTF_8).size <= 2_097_152) {
        "替换后文档超过 2 MiB"
    }
    return ReplacePlan(this, result, occurrences, fields, examples)
}
