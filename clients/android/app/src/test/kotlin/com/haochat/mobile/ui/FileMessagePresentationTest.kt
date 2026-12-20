package com.haochat.mobile.ui

import com.haochat.mobile.model.SecureFile
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class FileMessagePresentationTest {
    @Test
    fun `preview and download actions follow explicit server permissions`() {
        val presentation = fileMessagePresentation(file(setOf("PREVIEW", "DOWNLOAD")))

        assertEquals(listOf("PREVIEW", "DOWNLOAD"), presentation.actions)
        assertEquals("PDF · 2.0 KB · v3 · 受控访问", presentation.metadata)
        assertEquals("可外部预览 · 可另存为", presentation.accessLabel)
    }

    @Test
    fun `unsupported preview never creates a fake preview action`() {
        val presentation = fileMessagePresentation(
            file(setOf("PREVIEW", "DOWNLOAD")).copy(previewSupported = false),
        )

        assertEquals(listOf("DOWNLOAD"), presentation.actions)
        assertEquals("仅可另存为", presentation.accessLabel)
    }

    @Test
    fun `missing actions stay explicit and metadata normalizes invalid values`() {
        val presentation = fileMessagePresentation(
            file(setOf("VIEW_METADATA")).copy(sizeBytes = -1, currentVersion = 0),
        )

        assertEquals(emptyList(), presentation.actions)
        assertEquals("PDF · 0 B · v1 · 受控访问", presentation.metadata)
        assertEquals("当前无可执行的文件操作", presentation.accessLabel)
        assertFalse(presentation.accessibilityLabel.contains("token", ignoreCase = true))
    }

    @Test fun previewOnlyAttachmentDoesNotOfferAnExternalViewer() {
        val presentation = fileMessagePresentation(file(setOf("PREVIEW")))
        assertEquals(emptyList(), presentation.actions)
        assertEquals("仅限应用内预览，不能交给外部应用", presentation.accessLabel)
    }

    @Test fun nativeAttachmentUsesDocumentEntryAndJsonDataLabel() {
        val native = file(setOf("VIEW_METADATA", "PREVIEW", "DOWNLOAD"))
            .copy(mediaType = "application/vnd.haochat.richtext+json")
        assertEquals(listOf("DOCUMENT", "DOWNLOAD"), fileMessagePresentation(native).actions)
        assertEquals("查看文档详情 · 保存 JSON 数据", fileMessagePresentation(native).accessLabel)
        assertFalse(fileMessagePresentation(native).actions.contains("PREVIEW"))
        assertEquals(listOf("DOWNLOAD"), fileMessagePresentation(native.copy(permissions = setOf("DOWNLOAD"))).actions)
        assertEquals(emptyList(), fileMessagePresentation(native.copy(permissions = setOf("PREVIEW"))).actions)
    }

    private fun file(permissions: Set<String>) = SecureFile(
        id = "file", displayName = "项目计划.pdf", mediaType = "application/pdf", sizeBytes = 2048,
        previewSupported = true, permissions = permissions + "VIEW_METADATA", currentVersion = 3,
    )
}
