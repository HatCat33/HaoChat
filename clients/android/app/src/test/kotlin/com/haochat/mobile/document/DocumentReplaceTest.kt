package com.haochat.mobile.document

import com.haochat.mobile.ui.DocumentSaveState
import com.haochat.mobile.ui.NativeDocumentEditorState
import com.haochat.mobile.ui.NativeDocumentKind
import kotlinx.coroutines.*
import kotlin.test.*
import org.junit.Test

class DocumentReplaceTest {
    private val text = NativeDocumentEditorState("doc", "项目", NativeDocumentKind.HAOCHAT_RICH_TEXT, 2,
        blocks = listOf("项目项目", "项目.a+", "Done done"))
    private val table = NativeDocumentEditorState("t", "项目", NativeDocumentKind.HAOCHAT_TABLE, 3,
        columns = listOf("项目", "负责人"), rows = listOf(listOf("项目", "项目"), listOf("其他", "x")))
    private val request = ReplaceRequest("项目", "工程", true, null)

    @Test fun literalTextSkipsTitleAndSupportsSingleUndo() = runBlocking {
        val plan = text.planReplacement(request)
        assertEquals(3, plan.occurrences)
        assertEquals(2, plan.changedFields)
        assertEquals("项目", plan.updated.title)
        assertEquals("工程工程", plan.updated.blocks.first())
        val history = DocumentHistory()
        history.record(text.frame())
        assertEquals(text.frame(), history.move(plan.updated.frame(), false))
        assertEquals(plan.updated.frame(), history.move(text.frame(), true))
        val special = text.planReplacement(ReplaceRequest(".a+", "", true, null))
        assertEquals("项目", special.updated.blocks[1])
    }

    @Test fun caseInsensitiveCountsOnlyActualEdits() = runBlocking {
        val plan = text.planReplacement(ReplaceRequest("Done", "done", false, null))
        assertEquals(1, plan.occurrences)
        assertEquals("done done", plan.updated.blocks.last())
    }

    @Test fun isolatedColumnKeepsNamesAndReusesUnchangedRows() = runBlocking {
        val plan = table.planReplacement(ReplaceRequest("项目", "新", true, 1))
        assertEquals(listOf("项目", "新"), plan.updated.rows.first())
        assertSame(table.rows.last(), plan.updated.rows.last())
        assertEquals(table.columns, plan.updated.columns)
        assertEquals(DocumentPosition(0, 1), plan.examples.single().position)
    }

    @Test fun staleOrUnauthorizedStateCannotApplyPreview() = runBlocking {
        val plan = text.planReplacement(request)
        assertTrue(plan.applicable(text))
        for (state in listOf(text.copy(fileId = "other"), text.copy(baseVersion = 5),
            text.copy(revision = 4), text.copy(blocks = listOf("changed")), text.copy(editable = false),
            text.copy(savingVersion = true), text.copy(draftRecovered = true),
            text.copy(saveState = DocumentSaveState.CONFLICT))) assertFalse(plan.applicable(state))
    }

    @Test fun boundedPreviewHandlesMaximumDimensions() = runBlocking {
        val large = table.copy(columns = List(50) { "列$it" }, rows = List(5000) { List(50) { "A" } })
        val plan = large.planReplacement(ReplaceRequest("A", "B", true, 49))
        assertEquals(5000, plan.changedFields)
        assertEquals(6, plan.examples.size)
        assertEquals("B", plan.updated.rows.last().last())
        assertEquals("A", large.rows.last().last())
    }

    @Test fun noPartialEditsWhenInputOrResultExceedsLimits() {
        for (replace in listOf(ReplaceRequest("", "new", false, null), ReplaceRequest("项目", "项目", true, null),
            ReplaceRequest("项目", "new", true, 3), ReplaceRequest("项目", "a".repeat(501), true, null))) {
            assertFailsWith<IllegalArgumentException> { runBlocking { text.planReplacement(replace) } }
        }
        val huge = text.copy(blocks = listOf("a".repeat(10000)))
        assertFailsWith<IllegalArgumentException> {
            runBlocking { huge.planReplacement(ReplaceRequest("a", "bb", true, null)) }
        }
        val utf8 = text.copy(blocks = List(100) { "a".repeat(8000) })
        assertFailsWith<IllegalArgumentException> {
            runBlocking { utf8.planReplacement(ReplaceRequest("a", "汉", true, null)) }
        }
        assertEquals("项目项目", text.blocks.first())
    }

    @Test fun cancelledComputationNeverProducesAPlan() = runBlocking {
        var result: ReplacePlan? = null
        val job = launch {
            currentCoroutineContext().cancel()
            result = text.planReplacement(request)
        }
        job.join()
        assertNull(result)
    }
}
