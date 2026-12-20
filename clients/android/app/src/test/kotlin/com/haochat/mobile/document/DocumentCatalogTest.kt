package com.haochat.mobile.document

import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.DocumentFolder
import com.haochat.mobile.model.DocumentTemplate
import com.haochat.mobile.model.Session
import com.haochat.mobile.ui.DocumentAction
import com.haochat.mobile.ui.DocumentCenterItemUi
import com.haochat.mobile.ui.DocumentCenterView
import com.haochat.mobile.ui.DocumentScopeUi
import kotlin.test.*
import org.junit.Test

class DocumentCatalogTest {
    private val catalog = DocumentCatalog(groups = listOf(DocumentScopeUi("g", "讨论")),
        spaces = listOf(DocumentScopeUi("s", "协作")), folders = listOf(
            DocumentFolder("mine", null, "PERSONAL", null, "周报", "ACTIVE"),
            DocumentFolder("old", null, "PERSONAL", null, "旧", "DELETED"),
            DocumentFolder("team", null, "GROUP", "g", "团队", "ACTIVE")))

    @Test fun scopedCreationNeverFallsBackToPersonalOrKeepsAnOldFolder() {
        assertNull(catalog.destination(DocumentCenterView.GROUP, null, null))
        assertNull(catalog.destination(DocumentCenterView.GROUP, "s", null))
        assertNull(catalog.destination(DocumentCenterView.BUSINESS_SPACE, "s", "mine"))
        assertNull(catalog.destination(DocumentCenterView.MINE, null, "team"))
        assertNull(catalog.destination(DocumentCenterView.RECENT, null, "old"))
        assertNull(catalog.destination(DocumentCenterView.TRASH, null, null))
        assertNull(catalog.destination(DocumentCenterView.SEARCH, null, "mine"))
        assertEquals("GROUP", catalog.destination(DocumentCenterView.GROUP, "g", null)?.type)
        assertEquals("s", catalog.destination(DocumentCenterView.BUSINESS_SPACE, "s", null)?.scope)
        assertEquals("个人空间 / 周报", catalog.destination(DocumentCenterView.MINE, null, "mine")?.label)
        assertEquals("PERSONAL", catalog.destination(DocumentCenterView.FAVORITES, null, null)?.type)
    }

    @Test fun receiptBelongsOnlyToSameVisitAccountAndFilter() {
        val session = Session("tenant", "me", "", "MEMBER", "", "", "", "")
        val current = MainUiState(session = session, documentCenterOpen = true)
        assertTrue(current.inSameCatalog(current.copy(documentWriting = true)))
        assertFalse(current.inSameCatalog(current.copy(session = session.copy())))
        assertFalse(current.inSameCatalog(current.copy(documentCenterOpen = false)))
        assertFalse(current.inSameCatalog(current.copy(documentScopeId = "g")))
        assertFalse(current.inSameCatalog(current.copy(documentFolderId = "mine")))
        assertFalse(current.inSameCatalog(current.copy(documentQuery = "new")))
        assertFalse(current.inSameCatalog(current.copy(documentCenterView = DocumentCenterView.TRASH)))
    }

    @Test fun creationOnlyUsesAvailableTemplatesAndValidNames() {
        val template = DocumentTemplate("t", "例会", "HAOCHAT_RICH_TEXT", emptyMap(), true)
        assertTrue(template.usable())
        assertFalse(template.copy(active = false).usable())
        assertFalse(template.copy(kind = "EXTERNAL_OFFICE").usable())
        assertTrue(validCatalogName("周报"))
        listOf(" ", "a/b", "a\\b", "\n", "名".repeat(161)).forEach { assertFalse(validCatalogName(it)) }
        assertTrue(validCatalogName("名".repeat(255), 255))
    }

    @Test fun actionsRequireAnExplicitRightAndMatchingLifecycle() {
        val file = DocumentCenterItemUi("id", "name", "HAOCHAT_TABLE", 1, "INTERNAL", "PERSONAL", false,
            false, true, true, true, true)
        DocumentAction.entries.forEach { assertFalse(file.allows(it)) }
        val permitted = file.copy(permissions = setOf("VIEW_METADATA", "DELETE", "RESTORE"))
        assertTrue(permitted.allows(DocumentAction.FAVORITE))
        assertTrue(permitted.allows(DocumentAction.DELETE))
        assertFalse(permitted.allows(DocumentAction.RESTORE))
        val trashed = permitted.copy(deleted = true)
        assertTrue(trashed.allows(DocumentAction.RESTORE))
        assertFalse(trashed.allows(DocumentAction.DELETE))
        assertFalse(trashed.allows(DocumentAction.FAVORITE))
    }
}
