package com.haochat.mobile.document

import com.haochat.mobile.ui.DocumentSaveState
import com.haochat.mobile.ui.NativeDocumentEditorState
import com.haochat.mobile.ui.NativeDocumentKind
import com.haochat.mobile.ui.reviewDifferences
import com.haochat.mobile.ui.validateNativeDocument
import org.junit.Assert.*
import org.junit.Test

class DocumentHistoryTest {
    private val table = NativeDocumentEditorState("doc", "标题", NativeDocumentKind.HAOCHAT_TABLE, 3,
        columns = listOf("名称", "备注"), rows = listOf(listOf("A", "1"), listOf("B", "2")), canRename = true)
    private val text = NativeDocumentEditorState("text", "说明", NativeDocumentKind.HAOCHAT_RICH_TEXT, 1,
        blocks = listOf("目录", "段落\n行内换行"))

    @Test fun historyBoundsPreviouslyVisibleFramesAndClearsRedoOnNewBranch() {
        val history = DocumentHistory(maxSteps = 2)
        val frames = (1..4).map { table.copy(title = "$it").frame() }
        frames.take(3).forEach(history::record)
        assertEquals(frames[2], history.move(frames[3], false))
        assertEquals(frames[1], history.move(frames[2], false))
        assertFalse(history.canUndo)
        assertEquals(frames[2], history.move(frames[1], true))
        history.record(frames[2])
        assertFalse(history.canRedo)
        history.clear()
        assertFalse(history.canUndo)
        val tiny = DocumentHistory(limit = 2)
        tiny.record(frames.first())
        assertFalse(tiny.canUndo)
    }

    @Test fun historyCannotRestorePermissionsTitleOrVersionMetadata() {
        val restricted = table.copy(canRename = false, title = "新标题", baseVersion = 8)
        assertEquals(restricted, table.frame().applyTo(restricted))
    }

    @Test fun rebaseUsesNewBodyForTitleOnlyAndNeverRevivesRevokedRenameRights() {
        val local = table.copy(title = "我的标题", saveState = DocumentSaveState.CONFLICT)
        val remote = table.copy(rows = emptyList(), baseVersion = 4)
        assertSame(remote, local.resolveAgainst(remote, false))
        val result = local.resolveAgainst(remote, true)
        assertEquals(4, result.baseVersion)
        assertEquals("我的标题", result.title)
        assertEquals(remote.rows, result.rows)
        assertFalse(result.bodyChanged)
        assertEquals(DocumentSaveState.DIRTY, result.saveState)
        val restricted = remote.copy(canRename = false)
        assertSame(restricted, local.resolveAgainst(restricted, true))
    }

    @Test fun conflictRequiresSameFileKindAndCurrentWriteRights() {
        val local = table.copy(bodyChanged = true, saveState = DocumentSaveState.CONFLICT)
        val remote = table.copy(baseVersion = 4, rows = emptyList())
        val rebased = local.resolveAgainst(remote, true)
        assertEquals(local.rows, rebased.rows)
        assertTrue(rebased.bodyChanged)
        assertNotEquals(local.commandId, rebased.commandId)
        assertSame(table, local.resolveAgainst(table, true))
        listOf(remote.copy(fileId = "different"), remote.copy(editable = false), remote.copy(baseVersion = 2),
            text.copy(fileId = table.fileId, baseVersion = 4)).forEach {
            assertThrows(IllegalArgumentException::class.java) { local.resolveAgainst(it, true) }
        }
    }

    @Test fun movingColumnsPreservesCellAssociationsAndInsertionUsesOriginalPositions() {
        val moved = StructureEdit(Axis.COLUMN, 0, StructureAction.LATER).apply(table)
        assertEquals(listOf("备注", "名称"), moved.columns)
        assertEquals(listOf(listOf("1", "A"), listOf("2", "B")), moved.rows)
        val inserted = StructureEdit(Axis.COLUMN, 0, StructureAction.AFTER).apply(moved)
        assertEquals(listOf("1", "", "A"), inserted.rows.first())
        assertEquals(moved, StructureEdit(Axis.COLUMN, 1, StructureAction.DELETE).apply(inserted))
        assertEquals(listOf("A", "1"), table.rows.first())
        assertEquals(4, reviewDifferences(moved, table))
    }

    @Test fun searchPreservesRowNumbersAndParagraphBreaks() {
        val position = table.matchingIndices(" b ").single()
        assertEquals(1, position)
        val moved = StructureEdit(Axis.ROW, position, StructureAction.EARLIER).apply(table)
        assertEquals(table.rows.reversed(), moved.rows)
        val inserted = StructureEdit(Axis.ROW, 0, StructureAction.BEFORE).apply(moved)
        assertEquals(listOf("", ""), inserted.rows.first())
        assertEquals(1, text.matchingIndices("行内").single())
        val paragraph = StructureEdit(Axis.PARAGRAPH, 1, StructureAction.AFTER).apply(text)
        assertEquals(text.blocks + "", paragraph.blocks)
        assertEquals(1, reviewDifferences(text, paragraph))
    }

    @Test fun structuralEditsAreBoundedAndCannotTouchReadOnlyOrConflictingContent() {
        val delete = StructureEdit(Axis.COLUMN, 0, StructureAction.DELETE)
        val last = delete.apply(table)
        listOf(last, table.copy(editable = false), table.copy(savingVersion = true),
            table.copy(saveState = DocumentSaveState.CONFLICT), text).forEach { assertSame(it, delete.apply(it)) }
        assertFalse(StructureEdit(Axis.ROW, -1, StructureAction.BEFORE).allowed(table))
        assertFalse(StructureEdit(Axis.ROW, 0, StructureAction.AFTER).allowed(table.copy(rows = List(5000) { table.rows[0] })))
        assertFalse(StructureEdit(Axis.COLUMN, 0, StructureAction.AFTER).allowed(table.copy(columns = List(50) { "列" })))
        assertFalse(StructureEdit(Axis.PARAGRAPH, 0, StructureAction.AFTER).allowed(text.copy(blocks = List(500) { "" })))
        assertNotNull(validateNativeDocument(table.copy(columns = listOf(" ", "列"))))
        assertNotNull(validateNativeDocument(table.copy(rows = listOf(listOf("a".repeat(10001), "")))))
        assertNull(validateNativeDocument(table.copy(rows = listOf(listOf("a".repeat(10000), "")))))
    }
}
