package com.haochat.mobile.files

import com.haochat.mobile.model.SecureFile
import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertEquals

class FileDocumentBoundaryTest {
    private val all = setOf("VIEW_METADATA", "PREVIEW", "DOWNLOAD", "COPY", "EDIT_CONTENT",
        "CREATE_VERSION", "VERSION_READ", "VERSION_RESTORE")

    @Test fun nativeFormatsKeepReadAccessButCannotUseBinaryMutations() {
        for (mime in listOf("application/vnd.haochat.richtext+json", "application/vnd.haochat.table+json",
            " APPLICATION/VND.HAOCHAT.RICHTEXT+JSON; charset=utf-8")) {
            val file = file(mime)
            assertTrue(file.isNativeDocument())
            assertTrue(file.canReadVersions())
            assertFalse(file.canUploadBinaryVersion())
            assertFalse(file.canCopyBinary())
            assertFalse(file.canRestoreVersion())
        }
    }

    @Test fun ordinaryJsonAndTextKeepTheirSeparatePermissions() {
        for (mime in listOf("text/plain", "application/json", "application/pdf")) {
            assertFalse(file(mime).isNativeDocument())
            assertTrue(file(mime).canUploadBinaryVersion())
            assertTrue(file(mime).canCopyBinary())
            assertTrue(file(mime).canRestoreVersion())
            assertFalse(file(mime).copy(permissions = all - "CREATE_VERSION").canUploadBinaryVersion())
            assertFalse(file(mime).copy(permissions = all - "COPY").canCopyBinary())
            assertFalse(file(mime).copy(permissions = all - "VERSION_READ").canRestoreVersion())
        }
    }

    @Test fun externalViewerRequiresPreviewDownloadAndMetadataTogether() {
        val binary = file("application/pdf").copy(previewSupported = true)
        assertTrue(binary.canOpenExternalViewer())
        for (permission in listOf("PREVIEW", "DOWNLOAD", "VIEW_METADATA")) {
            assertFalse(binary.copy(permissions = all - permission).canOpenExternalViewer())
        }
        assertFalse(binary.copy(mediaType = "application/vnd.haochat.richtext+json").canOpenExternalViewer())
    }

    @Test fun nativeExportNamesJsonDataWithoutRenamingBinaryFiles() {
        val native = file("application/vnd.haochat.table+json")
        assertEquals("native.txt.json", native.downloadFileName())
        assertEquals("application/json", native.downloadMediaType())
        assertEquals("table.JSON", native.copy(displayName = "table.JSON").downloadFileName())
        val ordinary = file("text/plain")
        assertEquals("native.txt", ordinary.downloadFileName())
        assertEquals("text/plain", ordinary.downloadMediaType())
    }

    private fun file(mime: String) = SecureFile("file", "native.txt", mime, 20, false, all, 2, "PERSONAL")
}
