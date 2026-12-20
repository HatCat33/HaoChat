package com.haochat.mobile.document

import com.haochat.mobile.model.DocumentContent
import com.haochat.mobile.model.DocumentSummary
import com.haochat.mobile.ui.DocumentSaveState
import org.junit.Assert.*
import org.junit.Test

class DocumentEditingTest {
    private val summary = DocumentSummary("one", "记录", "HAOCHAT_TABLE", "AVAILABLE", 2, "INTERNAL",
        "PERSONAL", null, null, false, setOf("PREVIEW", "EDIT_CONTENT", "CREATE_VERSION", "RENAME"))
    private val content = DocumentContent("one", 2, summary.kind,
        mapOf("columns" to listOf("姓名", "备注"), "rows" to listOf(listOf("张三", "甲\n乙\t丙"))), "", "")
    private val initial = documentEditor(documentItem(summary), content)

    @Test fun previewCannotRenameOrWriteWithPartialGrants() {
        val limited = documentItem(summary.copy(permissions = summary.permissions - "CREATE_VERSION"))
        assertFalse(documentEditor(limited, content).canRename)
        assertFalse(limited.canEdit)
        assertTrue(limited.canPreview)
        assertFalse(initial.canRestoreVersion)
    }

    @Test fun draftRoundTripPreservesCellsAndTitle() {
        val draft = Recovery(2, "草稿", initial.body())
        assertEquals(draft, Recovery.decode(draft.encode()))
        assertEquals(initial.rows, initial.withBody(draft.body).rows)
    }

    @Test fun receiptDoesNotReplaceNewEditsOrAnotherDocument() {
        val sent = initial.copy(title = "A").changed(false)
        val latest = sent.copy(title = "B", rows = listOf(listOf("1", "2"))).changed(true)
        val updated = latest.acknowledge(sent, 3, "A")
        assertEquals("B", updated.title)
        assertEquals("A", updated.originalTitle)
        assertEquals(3, updated.baseVersion)
        assertTrue(updated.bodyChanged)
        assertEquals(DocumentSaveState.DIRTY, updated.saveState)
        assertSame(latest, latest.acknowledge(sent.copy(fileId = "two"), 4, "X"))
        assertSame(updated, updated.acknowledge(sent, 4, "X"))
    }
}
