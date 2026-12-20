package com.haochat.mobile.document

import com.haochat.mobile.ui.NativeDocumentEditorState
import com.haochat.mobile.ui.NativeDocumentKind

internal class TableReading(
    val row: Int, val previous: Int?, val next: Int?, val position: Int, val total: Int, val fields: List<Int>,
)

/** Visible is the ordered list of original row indices, including when search is active. */
internal fun NativeDocumentEditorState.readRow(visible: List<Int>, row: Int, filter: String): TableReading? {
    if (kind != NativeDocumentKind.HAOCHAT_TABLE || row !in rows.indices || rows[row].size != columns.size) return null
    val position = visible.binarySearch(row)
    if (position < 0) return null
    val query = filter.trim()
    val fields = columns.indices.filter { c ->
        query.isEmpty() || columns[c].contains(query, true) || rows[row][c].contains(query, true)
    }
    return TableReading(row, visible.getOrNull(position - 1), visible.getOrNull(position + 1),
        position + 1, visible.size, fields)
}
