package com.haochat.mobile.document

import com.haochat.mobile.ui.NativeDocumentEditorState
import com.haochat.mobile.ui.NativeDocumentKind
import kotlin.test.*
import org.junit.Test

class TableReadingTest {
    private val table = NativeDocumentEditorState("id", "明细", NativeDocumentKind.HAOCHAT_TABLE, 4,
        columns = listOf("项目", "责任人", "状态"), editable = false,
        rows = listOf(listOf("项目一", "小林", "待审核"), listOf("项目二", "小青", ""),
            listOf("项目三", "小林", "Done")))

    @Test fun readOnlySearchKeepsActualRowAndColumnNumbers() {
        val visible = table.matchingIndices("小林")
        val first = assertNotNull(table.readRow(visible, 0, "责任"))
        assertNull(first.previous)
        assertEquals(2, first.next)
        assertEquals(listOf(1), first.fields)
        val last = assertNotNull(table.readRow(visible, 2, " done "))
        assertEquals(0, last.previous)
        assertNull(last.next)
        assertEquals(2, last.position)
        assertEquals(2, last.total)
        assertEquals(listOf(2), last.fields)
        assertEquals(2, last.row)
    }

    @Test fun deletedHiddenOrMalformedRowsNeverResolve() {
        assertNull(table.readRow(listOf(0, 2), 1, ""))
        assertNull(table.readRow(emptyList(), 0, ""))
        assertNull(table.readRow(listOf(3), 3, ""))
        assertNull(table.copy(columns = listOf("一")).readRow(listOf(0), 0, ""))
        assertNull(table.copy(kind = NativeDocumentKind.HAOCHAT_RICH_TEXT).readRow(listOf(0), 0, ""))
    }

    @Test fun blankValueStillHasAReachableFieldAndFilteringNeverChangesData() {
        val before = table.frame()
        assertEquals(listOf(0, 1, 2), table.readRow(listOf(1), 1, "")?.fields)
        assertEquals(emptyList(), table.readRow(listOf(1), 1, "无匹配")?.fields)
        assertEquals(before, table.frame())
    }

    @Test fun lastFieldOfLastRowRemainsAddressable() {
        val wide = table.copy(columns = List(50) { "列$it" }, rows = List(5000) { List(50) { "" } })
        val last = assertNotNull(wide.readRow(wide.rows.indices.toList(), 4999, "列49"))
        assertEquals(5000, last.position)
        assertEquals(listOf(49), last.fields)
    }
}
