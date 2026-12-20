package com.haochat.mobile.document

import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.ApiException
import com.haochat.mobile.model.DocumentTemplate
import com.haochat.mobile.model.Session
import com.haochat.mobile.network.HaoChatApi
import com.haochat.mobile.ui.DocumentAction
import com.haochat.mobile.ui.DocumentCenterItemUi
import com.haochat.mobile.ui.DocumentCenterView
import com.haochat.mobile.ui.NativeDocumentKind
import com.haochat.mobile.ui.documentCenterGuidance
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Resources belong to a center visit; listing and mutation receipts also belong to a specific filter. */
internal class DocumentCenterController(
    private val api: HaoChatApi,
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<MainUiState>,
    private val onFailure: (Throwable) -> Unit,
    private val openEditor: (DocumentCenterItemUi) -> Unit,
    private val openFile: (String) -> Unit,
    private val invalidateOpen: () -> Unit,
) {
    private var visit = 0L
    private var request = 0L
    private var search: Job? = null
    private var reader: Job? = null
    private var catalogReader: Job? = null
    private val pending = mutableListOf<Session>()
    private var uncertainOwner: Session? = null

    private fun writingFor(account: Session?) = account != null && pending.any { it === account }

    fun reset() {
        visit++
        request++
        search?.cancel()
        reader?.cancel()
        catalogReader?.cancel()
    }

    fun enter() {
        if (state.value.session == null || state.value.documentCenterOpen) return
        if (uncertainOwner !== state.value.session) uncertainOwner = null
        reset()
        state.value = state.value.copy(documentCenterOpen = true, documentEditor = null, documentError = null,
            documentNotice = null, documentQuery = "", documentScopeId = null, documentFolderId = null,
            documentCenterView = DocumentCenterView.RECENT, documents = emptyList(), documentCatalog = DocumentCatalog(),
            documentWriting = writingFor(state.value.session), documentResourcesLoading = false,
            documentWriteBlocked = uncertainOwner === state.value.session)
        resources()
        reload()
    }

    fun exit() {
        reset()
        state.value = state.value.copy(documentCenterOpen = false, documentLoading = false, documents = emptyList(),
            documentCatalog = DocumentCatalog(), documentResourcesLoading = false, documentWriting = false,
            documentWriteBlocked = false,
            documentScopeId = null, documentFolderId = null, documentQuery = "", documentError = null, documentNotice = null)
    }

    private fun browsing() = state.value.run {
        documentCenterOpen && session != null && !documentWriting && documentEditor == null
    }

    private fun filter(next: MainUiState, debounce: Boolean = false) {
        if (!browsing()) return
        // An A -> B -> A filter change must not resurrect the first A's pending open.
        invalidateOpen()
        search?.cancel()
        val ticket = ++request
        state.value = next.copy(documents = emptyList(), documentNotice = null,
            documentError = if (next.documentWriteBlocked) "请完成有效列表刷新，核对上一操作结果。" else null,
            documentLoading = debounce && next.documentQuery.trim().length >= 2)
        if (!debounce) return reload()
        search = scope.launch {
            delay(300)
            if (ticket == request && next.inSameCatalog(state.value)) reload()
        }
    }

    fun view(view: DocumentCenterView) = filter(state.value.copy(documentCenterView = view, documentFolderId = null,
        documentScopeId = null, documentQuery = if (view == DocumentCenterView.SEARCH) state.value.documentQuery else ""))

    fun selectScope(id: String) {
        val current = state.value
        if (current.documentCatalog.scopes(current.documentCenterView).any { it.id == id }) {
            filter(current.copy(documentScopeId = id, documentFolderId = null))
        }
    }

    fun folder(id: String?) {
        val current = state.value
        if (current.documentCenterView !in setOf(DocumentCenterView.RECENT, DocumentCenterView.MINE)) return
        if (id == null || current.documentCatalog.folders.any { it.id == id }) filter(current.copy(documentFolderId = id))
    }

    fun query(text: String) {
        if (state.value.documentCenterView == DocumentCenterView.SEARCH) filter(state.value.copy(documentQuery = text), true)
    }

    fun reload() {
        val current = state.value
        if (!current.documentCenterOpen || current.session == null || current.documentWriting || writingFor(current.session)) return
        val ticket = ++request
        reader?.cancel()
        val view = current.documentCenterView
        if (documentCenterGuidance(view, current.documentScopeId, current.documentQuery) != null) {
            state.value = current.copy(documents = emptyList(), documentLoading = false,
                documentError = if (current.documentWriteBlocked) "请完成有效列表刷新，核对上一操作结果。" else null)
            return
        }
        fun active() = ticket == request && current.inSameCatalog(state.value)
        state.value = current.copy(documentLoading = true, documentError = null, documents = emptyList())
        reader = scope.launch {
            try {
                if (!active()) return@launch
                val list = api.documentCenter(view.name, current.documentScopeId, current.documentFolderId,
                    current.documentQuery.trim().takeIf { view == DocumentCenterView.SEARCH })
                if (active()) {
                    if (uncertainOwner === current.session) uncertainOwner = null
                    state.value = state.value.copy(documents = list.map(::documentItem), documentLoading = false,
                        documentWriteBlocked = false)
                }
            } catch (failure: Exception) {
                if (failure is CancellationException) {
                    if (active()) state.value = state.value.copy(documentWriteBlocked = true,
                        documentError = "文档列表读取已中断，请重新加载。")
                    throw failure
                }
                if (!active()) return@launch
                if (failure is ApiException && failure.status == 401) return@launch onFailure(failure)
                state.value = state.value.copy(documents = emptyList(), documentLoading = false, documentWriteBlocked = true,
                    documentError = if (failure is ApiException && failure.status in setOf(403, 404))
                        "当前范围不可访问，请重新选择。" else if (state.value.documentNotice != null)
                        "操作已成功，但文档列表未能刷新；请核对，勿重复提交。" else "文档列表未能刷新，请重试。")
            } finally {
                if (active()) state.value = state.value.copy(documentLoading = false)
            }
        }
    }

    fun resources() {
        val current = state.value
        if (!browsing() || current.documentResourcesLoading || writingFor(current.session)) return
        val epoch = visit
        fun active() = epoch == visit && state.value.session === current.session && state.value.documentCenterOpen
        state.value = current.copy(documentResourcesLoading = true)
        catalogReader = scope.launch {
            try {
                if (!active()) return@launch
                val catalog = loadCatalog(api)
                if (!active()) return@launch
                val latest = state.value.copy(documentCatalog = catalog, documentResourcesLoading = false)
                state.value = latest
                if ((latest.documentScopeId != null || latest.documentFolderId != null) &&
                    catalog.destination(latest.documentCenterView, latest.documentScopeId, latest.documentFolderId) == null) {
                    view(latest.documentCenterView)
                }
            } catch (failure: Exception) {
                if (failure is CancellationException) {
                    if (active()) state.value = state.value.copy(documentError = "文档目录读取已中断，请重试资源加载。")
                    throw failure
                }
                if (active()) {
                    state.value = state.value.copy(documentResourcesLoading = false)
                    onFailure(failure)
                }
            } finally {
                if (active()) state.value = state.value.copy(documentResourcesLoading = false)
            }
        }
    }

    fun open(item: DocumentCenterItemUi) {
        if (!browsing() || state.value.documentLoading || state.value.documentWriteBlocked || item !in state.value.documents || item.deleted) return
        if (item.canPreview && "PREVIEW" in item.permissions && NativeDocumentKind.entries.any { it.name == item.kind }) {
            openEditor(item)
        } else if ("VIEW_METADATA" in item.permissions && (item.canPreview || item.canDownload)) {
            exit()
            openFile(item.id)
        }
    }

    private fun <T> write(message: String, submit: suspend () -> T, success: (T) -> Unit) {
        if (!browsing() || state.value.documentLoading || state.value.documentResourcesLoading ||
            state.value.documentWriteBlocked || writingFor(state.value.session)) return
        val current = state.value
        val account = current.session ?: return
        if (uncertainOwner === account) return
        val ticket = ++request
        fun active() = ticket == request && current.inSameCatalog(state.value)
        pending.add(account)
        reader?.cancel()
        state.value = current.copy(documentWriting = true, documentNotice = null, documentError = null)
        scope.launch {
            var published = false
            try {
                if (!active()) return@launch
                val result = submit()
                if (!active()) return@launch
                pending.removeAll { it === account }
                state.value = state.value.copy(documentWriting = false, documentNotice = message)
                published = true
                success(result)
            } catch (failure: Exception) {
                val invalid = failure is ApiException && failure.status == 400
                if (!invalid && state.value.session === account) uncertainOwner = account
                if (active()) {
                    val denied = failure is ApiException && failure.status in setOf(403, 404)
                    state.value = state.value.copy(documentWriting = false, documentWriteBlocked = !invalid,
                        documents = if (denied) emptyList() else state.value.documents,
                        documentError = when {
                            failure is CancellationException -> "操作回执尚未确认，请刷新列表核对。"
                            denied -> "文档或目标不可用，请刷新核对权限。"
                            invalid -> "输入不符合要求，请修正后重试。"
                            else -> "操作结果未确认，请先刷新核对，避免重复提交。"
                        })
                    if (failure is ApiException && failure.status == 401) onFailure(failure)
                }
                if (failure is CancellationException) throw failure
            } finally {
                pending.removeAll { it === account }
                if (state.value.session === account && state.value.documentCenterOpen) {
                    state.value = state.value.copy(documentWriting = writingFor(account))
                    if (!published && !active() && !writingFor(account)) {
                        resources()
                        reload()
                    }
                }
            }
        }
    }

    fun createFolder(name: String) {
        val clean = name.trim().takeIf(::validCatalogName) ?: return
        write("个人文件夹已创建", { api.createDocumentFolder(clean) }) { resources() }
    }

    fun createTemplate(name: String, table: Boolean) {
        if (state.value.session?.role != "TENANT_ADMIN") return
        val clean = name.trim().takeIf(::validCatalogName) ?: return
        write("模板已创建", { api.createDocumentTemplate(clean, kind(table), emptyContent(table)) }) { resources() }
    }

    fun create(title: String, table: Boolean, template: DocumentTemplate?) {
        val current = state.value
        val clean = title.trim().takeIf { validCatalogName(it, 255) } ?: return
        val target = current.documentCatalog.destination(current.documentCenterView, current.documentScopeId,
            current.documentFolderId) ?: return
        if (template != null && (!template.usable() || template.kind != kind(table) ||
            template !in current.documentCatalog.templates)) return
        write("文档已创建", {
            api.createNativeDocument(clean, kind(table), template?.content ?: emptyContent(table), template?.id,
                target.type, target.scope, target.folder)
        }) { document ->
            val item = documentItem(document)
            reload()
            if (!item.deleted && item.canPreview && item.kind == kind(table)) openEditor(item)
        }
    }

    fun update(item: DocumentCenterItemUi, action: DocumentAction) {
        if (item !in state.value.documents || !item.allows(action)) return
        write(action.success, {
            when (action) {
                DocumentAction.RESTORE -> api.restoreFile(item.id)
                DocumentAction.DELETE -> api.deleteFile(item.id)
                DocumentAction.FAVORITE -> api.setDocumentFavorite(item.id, !item.favorite)
            }
        }) { reload() }
    }

    private fun kind(table: Boolean) = if (table) "HAOCHAT_TABLE" else "HAOCHAT_RICH_TEXT"
    private fun emptyContent(table: Boolean): Map<String, Any?> = if (table)
        mapOf("columns" to listOf("列1"), "rows" to emptyList<List<String>>()) else mapOf("blocks" to listOf(""))
}

internal fun validCatalogName(name: String, limit: Int = 160) = name.trim().length in 1..limit &&
    name.none { it == '/' || it == '\\' || it.isISOControl() }
