package com.haochat.mobile.document

import com.haochat.mobile.ui.NativeDocumentEditorState
import com.haochat.mobile.ui.NativeDocumentKind
import org.junit.Test
import kotlin.test.*

class DocumentNavigationTest {
    private val table = NativeDocumentEditorState("d", "月报", NativeDocumentKind.HAOCHAT_TABLE, 2,
        columns = listOf("项目", "进展"), rows = listOf(listOf("一", ""), listOf("二", "Ready")), editable = false)
    private val text = NativeDocumentEditorState("d", "说明", NativeDocumentKind.HAOCHAT_RICH_TEXT, 2,
        blocks = listOf("一", "二", "三"))

    @Test fun oneBasedJumpWorksReadOnlyWithoutMutations() {
        assertEquals(DocumentPosition(1, 1), table.position("2", "2"))
        assertEquals(DocumentPosition(0), text.position("1", ""))
        assertNull(table.position("0", "1"))
        assertNull(table.position("1", "3"))
        assertNull(table.position("1", ""))
        assertNull(table.copy(rows = emptyList()).position("1", "1"))
        assertNull(text.position("2147483648", "1"))
    }

    @Test fun filteredResultFindsFirstMatchingOriginalColumn() {
        assertEquals(DocumentPosition(1, 1), table.matchPosition(1, " ready "))
        assertNull(table.matchPosition(0, "ready"))
        assertNull(table.matchPosition(1, " "))
        assertNull(table.matchPosition(2, "ready"))
        assertEquals(DocumentPosition(2), text.matchPosition(2, "三"))
    }

    @Test fun missingCellDiffersFromBlankCellAndNamesAreCompared() {
        val right = table.copy(columns = listOf("名称"), rows = listOf(listOf("一"), listOf("二")))
        val data = documentDifferencePage(table, right, 0)
        assertEquals(4, data.changes.size)
        assertEquals(DocumentDifference("第 1 行 · 第 2 列", "", null), data.changes[2])
        assertEquals(DocumentDifference("第 2 行 · 第 2 列", "Ready", null), data.changes.last())
        assertFalse(data.hasNext)
    }

    @Test fun includesTitleChangesAndRemovedParagraphsOnBothSides() {
        val right = text.copy(title = "新标题", blocks = text.blocks.take(2))
        val changes = documentDifferencePage(right, text, 0).changes
        assertEquals(listOf(DocumentDifference("文档标题", "新标题", "说明"),
            DocumentDifference("第 3 段", null, "三")), changes)
        assertTrue(documentDifferencePage(text, text, 0).changes.isEmpty())
    }

    @Test fun pagingDoesNotLoseBoundaryEntriesOrAddPhantomPages() {
        val rows = List(41) { "$it" }
        val a = text.copy(blocks = rows)
        val b = text.copy(blocks = emptyList())
        val pages = (0..2).map { documentDifferencePage(a, b, it) }
        assertEquals(rows, pages.flatMap { it.changes }.map { it.shown })
        assertEquals(listOf(true, true, false), pages.map { it.hasNext })
        assertFalse(documentDifferencePage(a.copy(blocks = rows.take(40)), b, 1).hasNext)
    }

    @Test fun largeSheetFindsLastCellAndRejectsCrossDocumentComparison() {
        val row = List(50) { "" }
        val sheet = table.copy(columns = List(50) { "列$it" }, rows = List(5000) { row })
        val other = sheet.copy(rows = sheet.rows.dropLast(1) + listOf(row.dropLast(1) + "尾部"))
        assertEquals("第 5000 行 · 第 50 列", documentDifferencePage(sheet, other, 0).changes.single().location)
        assertEquals(DocumentPosition(4999, 49), other.matchPosition(4999, "尾部"))
        assertFailsWith<IllegalArgumentException> { documentDifferencePage(text, table, 0) }
        assertFailsWith<IllegalArgumentException> { documentDifferencePage(text, text.copy(fileId = "x"), 0) }
    }
}
