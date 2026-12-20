package com.haochat.mobile.document

import com.haochat.mobile.network.DocumentDraft
import com.haochat.mobile.ui.NativeDocumentEditorState
import com.haochat.mobile.ui.NativeDocumentKind
import kotlinx.coroutines.runBlocking
import org.junit.Test
import kotlin.test.*

class DraftReconciliationTest {
    private val editor = NativeDocumentEditorState("doc", "标题", NativeDocumentKind.HAOCHAT_RICH_TEXT, 3,
        blocks = listOf("正式"), canRename = true)
    private val cloud = DraftSnapshot.observed(DocumentDraft(3, mapOf("blocks" to listOf("草稿")), "new"))

    @Test fun missingLegacyKeyAndUnknownReadAreNotConfirmedAbsence() {
        val absent = DraftSnapshot.observed(null)
        val local = Recovery(3, null, editor.body())
        assertNull(Recovery.decode(local.encode()).draftKey)
        assertFalse(absent.matches(local))
        assertFalse(DraftSnapshot.unknown.matches(local))
        assertEquals("", absent.key)
        assertTrue(absent.matches(local.copy(draftKey = "")))
        assertFalse(cloud.matches(local.copy(draftKey = "")))
        assertFalse(DraftSnapshot.observed(DocumentDraft(3, editor.body(), null)).matches(local))
    }

    @Test fun concurrentDevicesAtSameVersionRequireReconciliation() {
        val local = Recovery(3, "改名", editor.body(), "old")
        assertSame(local, cloud.candidate(editor, local))
        assertFalse(cloud.matches(local))
        assertTrue(cloud.matches(local.copy(draftKey = "new")))
        val identical = local.copy(body = checkNotNull(cloud.cloud).body)
        assertTrue(cloud.matches(identical))
        assertFalse(cloud.matches(identical.copy(version = 2)))
        assertSame(cloud.cloud, cloud.candidate(editor, local.copy(title = editor.title)))
    }

    @Test fun cloudResolutionRebasesBodyOnlyAndPreservesCurrentAuthorization() {
        val current = editor.copy(canRename = false)
        val old = editor.copy(title = "旧标题", baseVersion = 2, blocks = listOf("修改"))
        val next = current.fromCloud(old)
        assertTrue(next.bodyChanged)
        assertFalse(next.canRename)
        assertEquals(current.title, next.title)
        assertEquals(current.baseVersion, next.baseVersion)
        assertEquals(old.blocks, next.blocks)
        assertFailsWith<IllegalArgumentException> { current.fromCloud(old.copy(fileId = "other")) }
        assertFailsWith<IllegalArgumentException> { current.fromCloud(old.copy(baseVersion = 4)) }
    }

    @Test fun localExitNeedsActualWriteAndRoundTripsConfirmedKey() = runBlocking {
        var stored: String? = null
        assertTrue(persistRecovery(editor, "prior") { stored = it })
        assertEquals(Recovery(3, editor.title, editor.body(), "prior"), Recovery.decode(checkNotNull(stored)))
        assertFalse(persistRecovery(editor, null) { error("partition changed") })
        var attempted = false
        assertFalse(persistRecovery(editor.copy(blocks = listOf("x".repeat(350_001))), "") { attempted = true })
        assertFalse(attempted)
    }
}
