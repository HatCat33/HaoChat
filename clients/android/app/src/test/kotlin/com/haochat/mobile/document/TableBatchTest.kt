package com.haochat.mobile.document

import com.haochat.mobile.ui.DocumentSaveState
import com.haochat.mobile.ui.NativeDocumentEditorState
import com.haochat.mobile.ui.NativeDocumentKind
import kotlinx.coroutines.runBlocking
import kotlin.test.*
import org.junit.Test

class TableBatchTest {
    private val table = NativeDocumentEditorState("sheet", "记录", NativeDocumentKind.HAOCHAT_TABLE, 9,
        columns = listOf("数量", "编号"), rows = listOf("10", " ", "2", "-0.25", " +2.0 ", "")
            .mapIndexed { i, v -> listOf(v, "id$i") })
    private val sort = TableAction.Sort(0, true, false)
    private val paste = TableAction.Paste(0, 1, "新\t\r\n=1+1\t  保留  \r\n")

    @Test fun stableNumericSortKeepsRowsAndEmptyValuesLast() = runBlocking {
        for (desc in listOf(false, true)) {
            val plan = table.previewBatch(TableAction.Sort(0, true, desc))
            val expected = if (desc) listOf(0, 2, 4, 3, 1, 5) else listOf(3, 2, 4, 0, 1, 5)
            assertEquals(expected.map { table.rows[it] }, plan.rows)
            assertTrue(plan.applicable(table))
        }
    }

    @Test fun numberDoesNotLosePrecision() = runBlocking {
        val state = table.copy(rows = listOf(listOf("9007199254740993", "a"), listOf("9007199254740992", "b")))
        assertEquals("b", state.previewBatch(sort).rows.first().last())
    }

    @Test fun invalidNumberIsNeverSilentlyTreatedAsZero() = runBlocking {
        for (s in listOf("1,000", "1e10", "-", "1".repeat(129), "NaN")) {
            assertFailsWith<IllegalArgumentException> { table.copy(rows = listOf(listOf(s, "x"))).previewBatch(sort) }
        }
    }

    @Test fun textComparisonAndNoOp() = runBlocking {
        val action = TableAction.Sort(0, false, false)
        val sorted = table.previewBatch(action).rows
        assertEquals(listOf(" +2.0 ", "-0.25", "10", "2", " ", ""), sorted.map { it.first() })
        assertFailsWith<IllegalArgumentException> { table.copy(rows = sorted).previewBatch(action) }
        Unit
    }

    @Test fun pasteKeepsWhitespaceLiteralFormulaAndTrailingEmptyCell() = runBlocking {
        val plan = table.previewBatch(paste)
        assertEquals(listOf("新", ""), plan.rows[1])
        assertEquals(listOf("=1+1", "  保留  "), plan.rows[2])
        assertEquals(table.rows.drop(3), plan.rows.drop(3))
        assertEquals("id1", table.rows[1][1])
        assertTrue(plan.summary.contains("清空 1 格"))
        assertEquals(4, plan.examples.size)
    }

    @Test fun rangeAndContentAreValidatedBeforeWriting() = runBlocking {
        for (action in listOf(TableAction.Paste(1, 0, "a\tb"), TableAction.Paste(0, 5, "a\nb"),
            TableAction.Paste(0, -1, "a"), TableAction.Paste(0, 0, "a\nb\tc"), TableAction.Sort(2, true, true)) +
            listOf("", "10", "\u0000", "a".repeat(10001), "\t".repeat(MAX_PASTE + 1)).map { TableAction.Paste(0, 0, it) }) {
            assertFailsWith<IllegalArgumentException> { table.previewBatch(action) }
        }
    }

    @Test fun staleOrReadOnlyPreviewsCannotApply() = runBlocking {
        for (action in listOf(sort, paste)) {
            val plan = table.previewBatch(action)
            for (invalid in listOf(table.copy(editable = false), table.copy(savingVersion = true),
                table.copy(draftRecovered = true), table.copy(saveState = DocumentSaveState.CONFLICT),
                table.copy(saveState = DocumentSaveState.AUTO_SAVING))) {
                assertFalse(plan.applicable(invalid))
                assertFailsWith<IllegalArgumentException> { invalid.previewBatch(action) }
            }
            for (stale in listOf(table.copy(commandId = "new"), table.copy(fileId = "other"), table.copy(revision = 2),
                table.copy(baseVersion = 12), table.copy(rows = table.rows.reversed()))) assertFalse(plan.applicable(stale))
        }
    }

    @Test fun largestShapeAndSerializedByteBoundary() = runBlocking {
        val columns = List(50) { "列$it" }
        val rows = List(5000) { i -> List(50) { if (it == 0) (5000 - i).toString() else "" } }
        val large = table.copy(columns = columns, rows = rows)
        val plan = large.previewBatch(sort)
        assertEquals("1", plan.rows.first().first())
        assertEquals("5000", plan.rows.last().first())
        assertEquals(6, plan.examples.size)
        val full = table.copy(rows = List(69) { listOf("汉".repeat(10000), "") })
        assertTrue(full.previewBatch(TableAction.Paste(1, 0, "正常")).applicable(full))
        val overflow = TableAction.Paste(1, 0, "汉".repeat(10000))
        val failure = assertFailsWith<IllegalArgumentException> { full.previewBatch(overflow) }
        assertTrue(failure.message.orEmpty().contains("2 MiB"))
        Unit
    }

    @Test fun wholeBatchUndoesInOneStep() = runBlocking {
        for (action in listOf(sort, paste)) {
            val history = DocumentHistory()
            history.record(table.frame())
            val edited = table.copy(rows = table.previewBatch(action).rows).frame()
            assertEquals(table.frame(), history.move(edited, false))
            assertFalse(history.canUndo)
            assertEquals(edited, history.move(table.frame(), true))
        }
    }
}
