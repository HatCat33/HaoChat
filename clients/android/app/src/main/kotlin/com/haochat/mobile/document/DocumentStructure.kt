package com.haochat.mobile.document

import com.haochat.mobile.ui.DocumentSaveState
import com.haochat.mobile.ui.NativeDocumentEditorState
import com.haochat.mobile.ui.NativeDocumentKind

internal enum class Axis { ROW, COLUMN, PARAGRAPH }

internal enum class StructureAction { BEFORE, AFTER, EARLIER, LATER, DELETE }

internal data class StructureEdit(val axis: Axis, val index: Int, val action: StructureAction) {
    fun allowed(state: NativeDocumentEditorState): Boolean {
        if (!state.editable || state.savingVersion || state.saveState == DocumentSaveState.CONFLICT) return false
        if ((state.kind == NativeDocumentKind.HAOCHAT_TABLE) == (axis == Axis.PARAGRAPH)) return false
        val (size, limit) = when (axis) {
            Axis.ROW -> state.rows.size to 5000
            Axis.COLUMN -> state.columns.size to 50
            Axis.PARAGRAPH -> state.blocks.size to 500
        }
        if (action == StructureAction.BEFORE) return index in 0..size && size < limit
        if (index !in 0 until size) return false
        return when (action) {
            StructureAction.AFTER -> size < limit
            StructureAction.EARLIER -> index > 0
            StructureAction.LATER -> index + 1 < size
            StructureAction.DELETE -> axis != Axis.COLUMN || size > 1
            StructureAction.BEFORE -> false
        }
    }

    fun apply(state: NativeDocumentEditorState): NativeDocumentEditorState {
        if (!allowed(state)) return state
        return when (axis) {
            Axis.COLUMN -> state.copy(
                columns = transform(state.columns) { "列${state.columns.size + 1}" },
                rows = state.rows.map { row -> transform(row) { "" } },
            )
            Axis.ROW -> state.copy(rows = transform(state.rows) { List(state.columns.size) { "" } })
            Axis.PARAGRAPH -> state.copy(blocks = transform(state.blocks) { "" })
        }
    }

    private fun <T> transform(values: List<T>, blank: () -> T) = values.toMutableList().apply {
        when (action) {
            StructureAction.BEFORE -> add(index, blank())
            StructureAction.AFTER -> add(index + 1, blank())
            StructureAction.EARLIER -> add(index - 1, removeAt(index))
            StructureAction.LATER -> add(index + 1, removeAt(index))
            StructureAction.DELETE -> removeAt(index)
        }
    }
}

/** Match indices, never copies of the filtered rows: edits target the original document. */
internal fun NativeDocumentEditorState.matchingIndices(search: String): List<Int> {
    val term = search.trim()
    return when (kind) {
        NativeDocumentKind.HAOCHAT_RICH_TEXT -> blocks.indices.filter { term.isEmpty() || blocks[it].contains(term, true) }
        NativeDocumentKind.HAOCHAT_TABLE -> rows.indices.filter { i ->
            term.isEmpty() || rows[i].any { it.contains(term, true) }
        }
    }
}
