package com.haochat.mobile.document

import com.haochat.mobile.ui.NativeDocumentEditorState
import com.haochat.mobile.ui.NativeDocumentKind

internal data class DocumentPosition(val row: Int, val column: Int = 0)

internal fun NativeDocumentEditorState.position(row: String, column: String): DocumentPosition? {
    val table = kind == NativeDocumentKind.HAOCHAT_TABLE
    val r = row.toIntOrNull()?.takeIf { it in 1..(if (table) rows.size else blocks.size) } ?: return null
    val c = if (table) column.toIntOrNull()?.takeIf { it in 1..columns.size } ?: return null else 1
    return DocumentPosition(r - 1, c - 1)
}

internal fun NativeDocumentEditorState.matchPosition(index: Int, term: String): DocumentPosition? {
    val keyword = term.trim()
    if (keyword.isEmpty()) return null
    if (kind == NativeDocumentKind.HAOCHAT_RICH_TEXT) {
        return if (blocks.getOrNull(index)?.contains(keyword, true) == true) DocumentPosition(index) else null
    }
    val column = rows.getOrNull(index)?.indexOfFirst { it.contains(keyword, true) } ?: return null
    return if (column in columns.indices) DocumentPosition(index, column) else null
}

internal data class DocumentDifference(val location: String, val shown: String?, val other: String?)

internal data class DifferencePage(val changes: List<DocumentDifference>, val hasNext: Boolean)

internal const val DIFFERENCES_PER_PAGE = 20

/** Bounds retained data to a single page, including the last cells of a 5,000 by 50 sheet. */
internal fun documentDifferencePage(
    shown: NativeDocumentEditorState, other: NativeDocumentEditorState, page: Int,
): DifferencePage {
    require(page >= 0 && shown.fileId == other.fileId && shown.kind == other.kind)
    val differences = sequence {
        if (shown.title != other.title) yield(DocumentDifference("文档标题", shown.title, other.title))
        if (shown.kind == NativeDocumentKind.HAOCHAT_RICH_TEXT) {
            for (index in 0 until maxOf(shown.blocks.size, other.blocks.size)) {
                val a = shown.blocks.getOrNull(index)
                val b = other.blocks.getOrNull(index)
                if (a != b) yield(DocumentDifference("第 ${index + 1} 段", a, b))
            }
        } else {
            for (index in 0 until maxOf(shown.columns.size, other.columns.size)) {
                val a = shown.columns.getOrNull(index)
                val b = other.columns.getOrNull(index)
                if (a != b) yield(DocumentDifference("第 ${index + 1} 列名称", a, b))
            }
            for (row in 0 until maxOf(shown.rows.size, other.rows.size)) {
                val left = shown.rows.getOrNull(row)
                val right = other.rows.getOrNull(row)
                for (column in 0 until maxOf(left?.size ?: 0, right?.size ?: 0)) {
                    val a = left?.getOrNull(column)
                    val b = right?.getOrNull(column)
                    if (a != b) yield(DocumentDifference("第 ${row + 1} 行 · 第 ${column + 1} 列", a, b))
                }
            }
        }
    }
    val window = differences.drop(page * DIFFERENCES_PER_PAGE).take(DIFFERENCES_PER_PAGE + 1).toList()
    return DifferencePage(window.take(DIFFERENCES_PER_PAGE), window.size > DIFFERENCES_PER_PAGE)
}
