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
        assertEquals("可安全预览 · 可另存为", presentation.accessLabel)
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

    private fun file(permissions: Set<String>) = SecureFile(
        id = "file", displayName = "项目计划.pdf", mediaType = "application/pdf", sizeBytes = 2048,
        previewSupported = true, permissions = permissions, currentVersion = 3,
    )
}
