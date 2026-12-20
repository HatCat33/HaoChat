package com.haochat.mobile.files

import com.haochat.mobile.model.SecureFile
import org.junit.Test
import kotlin.test.*

class PreviewRulesTest {
    private val file = SecureFile("f", "说明.pdf", PDF, 1024, true, setOf("PREVIEW"))

    @Test fun previewAndDownloadAreIndependent() {
        assertTrue(file.canPreviewInternally())
        assertFalse(file.copy(permissions = setOf("DOWNLOAD", "FORWARD")).canPreviewInternally())
        assertFalse(file.copy(previewSupported = false).canPreviewInternally())
        assertFalse(file.copy(permissions = emptySet()).canPreviewInternally())
    }

    @Test fun acceptedTypesAreBoundedAndNotBasedOnExtension() {
        for (type in listOf("image/png", "image/jpeg", "image/webp", "image/gif", "APPLICATION/PDF")) {
            assertTrue(file.copy(mediaType = type).canPreviewInternally())
        }
        assertFalse(file.copy(mediaType = "text/html").canPreviewInternally())
        assertFalse(file.copy(mediaType = "image/svg+xml").canPreviewInternally())
        assertFalse(file.copy(sizeBytes = PREVIEW_LIMIT + 1).canPreviewInternally())
        assertFalse(file.copy(sizeBytes = 0).canPreviewInternally())
    }

    @Test fun mismatchedTransfersAreNotRendered() {
        assertTrue(file.matchesPreview("application/pdf; charset=binary", 1024))
        assertFalse(file.matchesPreview("image/jpeg", 1024))
        assertFalse(file.matchesPreview(PDF, 1023))
        assertFalse(file.copy(permissions = emptySet()).matchesPreview(PDF, 1024))
    }

    @Test fun pageDimensionsAreValidatedBeforeAllocation() {
        assertNull(renderSize(0, 1))
        assertNull(renderSize(Int.MAX_VALUE, 1))
        assertEquals(RenderSize(900, 1800), renderSize(500, 1000))
        assertEquals(RenderSize(1800, 1), renderSize(100000, 1))
        assertEquals(RenderSize(1800, 1800), renderSize(4000, 4000))
    }

    @Test fun pageBoundsPreventMissingOrExcessivePages() {
        assertFalse(validPreviewPage(0, 0))
        assertFalse(validPreviewPage(-1, 2))
        assertTrue(validPreviewPage(1, 2))
        assertFalse(validPreviewPage(2, 2))
        assertFalse(validPreviewPage(0, MAX_RENDER_PAGES + 1))
    }
}
