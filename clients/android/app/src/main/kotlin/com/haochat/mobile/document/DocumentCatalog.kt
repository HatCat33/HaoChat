package com.haochat.mobile.document

import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.DocumentFolder
import com.haochat.mobile.model.DocumentTemplate
import com.haochat.mobile.network.HaoChatApi
import com.haochat.mobile.network.section
import com.haochat.mobile.ui.DocumentAction
import com.haochat.mobile.ui.DocumentCenterItemUi
import com.haochat.mobile.ui.DocumentCenterView
import com.haochat.mobile.ui.DocumentScopeUi
import com.haochat.mobile.ui.NativeDocumentKind
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

data class DocumentCatalog(
    val groups: List<DocumentScopeUi> = emptyList(),
    val spaces: List<DocumentScopeUi> = emptyList(),
    val folders: List<DocumentFolder> = emptyList(),
    val templates: List<DocumentTemplate> = emptyList(),
    val unavailable: List<String> = emptyList(),
) {
    fun scopes(view: DocumentCenterView): List<DocumentScopeUi> = when (view) {
        DocumentCenterView.GROUP -> groups
        DocumentCenterView.BUSINESS_SPACE -> spaces
        else -> emptyList()
    }

    internal fun destination(view: DocumentCenterView, scopeId: String?, folderId: String?): DocumentDestination? {
        if (view == DocumentCenterView.TRASH) return null
        if (view == DocumentCenterView.GROUP || view == DocumentCenterView.BUSINESS_SPACE) {
            val scope = scopes(view).singleOrNull { it.id == scopeId } ?: return null
            if (folderId != null) return null
            val label = if (view == DocumentCenterView.GROUP) "群文件" else "业务空间"
            return DocumentDestination(view.name, scope.id, null, "$label / ${scope.label}")
        }
        if (scopeId != null) return null
        if (folderId == null) return DocumentDestination("PERSONAL", null, null, "个人空间")
        if (view != DocumentCenterView.MINE && view != DocumentCenterView.RECENT) return null
        val folder = folders.singleOrNull { it.id == folderId && it.isPersonalFolder() } ?: return null
        return DocumentDestination("PERSONAL", null, folder.id, "个人空间 / ${folder.name}")
    }
}

internal data class DocumentDestination(val type: String, val scope: String?, val folder: String?, val label: String)

internal fun DocumentFolder.isPersonalFolder() = spaceType == "PERSONAL" && spaceId == null && status == "ACTIVE"

internal fun DocumentTemplate.usable() = active && NativeDocumentKind.entries.any { it.name == kind }

internal fun DocumentCenterItemUi.allows(action: DocumentAction): Boolean = when (action) {
    DocumentAction.DELETE -> !deleted && "DELETE" in permissions
    DocumentAction.RESTORE -> deleted && canRestore && "RESTORE" in permissions
    DocumentAction.FAVORITE -> !deleted && "VIEW_METADATA" in permissions
}

internal fun MainUiState.inSameCatalog(other: MainUiState): Boolean = session != null && session === other.session &&
    documentCenterOpen && other.documentCenterOpen && documentCenterView == other.documentCenterView &&
    documentScopeId == other.documentScopeId && documentFolderId == other.documentFolderId && documentQuery == other.documentQuery

internal suspend fun loadCatalog(api: HaoChatApi): DocumentCatalog = coroutineScope {
    val folders = async { section { api.documentFolders().filter { it.isPersonalFolder() } } }
    val templates = async { section { api.documentTemplates().filter { it.usable() } } }
    val groups = async { section { api.groups().map { DocumentScopeUi(it.id, it.title) } } }
    val spaces = async { section {
        api.businessSpaces().filter { it.status == "ACTIVE" && it.membershipStatus == "MEMBER" }
            .map { DocumentScopeUi(it.id, it.name) }
    } }
    val failed = mutableListOf<String>()
    fun <T> Result<List<T>>.items(label: String) = getOrElse { failed.add(label); emptyList() }
    DocumentCatalog(groups.await().items("群"), spaces.await().items("业务空间"), folders.await().items("个人文件夹"),
        templates.await().items("模板"), failed.toList())
}
