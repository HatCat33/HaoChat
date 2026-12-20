package com.haochat.mobile.document

import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.ApiException
import com.haochat.mobile.model.Session
import com.haochat.mobile.network.HaoChatApi
import com.haochat.mobile.storage.PrivateWorkspace
import com.haochat.mobile.ui.DocumentCenterItemUi
import com.haochat.mobile.ui.DocumentSaveState
import com.haochat.mobile.ui.NativeDocumentEditorState
import com.haochat.mobile.ui.validateNativeDocument
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal interface EditorDraftStorage {
    suspend fun read(): String?
    suspend fun write(raw: String?)
}

internal fun PrivateWorkspace.forDocument(account: Session, fileId: String): EditorDraftStorage {
    val partition = bind(account)
    val slot = "draft:$fileId"
    return object : EditorDraftStorage {
        override suspend fun read(): String? = partition.read(slot)
        override suspend fun write(raw: String?) { partition.write(slot, raw, 86400) }
    }
}

/** Serializes writes and keeps responses scoped to a single open editor. */
internal class DocumentEditorController(
    private val api: HaoChatApi, private val scope: CoroutineScope, private val state: MutableStateFlow<MainUiState>,
    private val storage: (Session, String) -> EditorDraftStorage, private val onFailure: (Throwable) -> Unit,
    private val refresh: () -> Unit,
) {
    private var generation = 0L
    private var debounce: Job? = null
    private var recovery: Recovery? = null
    private var opened = DraftSnapshot.unknown
    private var draftKey: String? = null
    private var reviewedKey: String? = null
    private val writes = Mutex()
    private var selected: DocumentCenterItemUi? = null
    private val history = DocumentHistory()
    private var baseline: DocumentFrame? = null
    private var reviewRequest = 0L

    fun close() {
        generation++
        debounce?.cancel()
        recovery = null
        opened = DraftSnapshot.unknown
        draftKey = null
        selected = null
        baseline = null
        history.clear()
        dismissReview()
    }

    fun open(item: DocumentCenterItemUi) {
        val account = state.value.session ?: return
        if (!state.value.documentCenterOpen || item.deleted || !item.canPreview || "PREVIEW" !in item.permissions) return
        close()
        selected = item
        val epoch = generation
        fun active() = generation == epoch && state.value.session === account && state.value.documentCenterOpen
        scope.launch {
            if (!active()) return@launch
            state.value = state.value.copy(documentLoading = true, documentError = null, documentNotice = null,
                documentEditor = null, documentVersions = emptyList())
            try {
                val metadata = api.fileMetadata(item.id)
                if (!active()) return@launch
                val rights = metadata.permissions.intersect(item.permissions)
                if (metadata.id != item.id || "PREVIEW" !in rights) return@launch revoke(item.id)
                val fresh = item.copy(name = metadata.displayName, version = metadata.currentVersion, permissions = rights,
                    canEdit = item.canEdit && rights.containsAll(setOf("EDIT_CONTENT", "CREATE_VERSION")))
                selected = fresh
                val content = api.documentContent(item.id)
                if (!active()) return@launch
                val editor = documentEditor(fresh, content)
                var notice: String? = null
                val snapshot = if (editor.editable) try {
                    DraftSnapshot.observed(api.readDocumentDraft(item.id))
                } catch (failure: Exception) {
                    if (failure is CancellationException || failure is ApiException && failure.status in setOf(401, 403, 404)) throw failure
                    notice = "暂时无法读取云端草稿，联网核对后才能保存正文。"
                    DraftSnapshot.unknown
                } else DraftSnapshot.unknown
                if (!active()) return@launch
                val local = if (editor.editable) try {
                    storage(account, item.id).read()?.let(Recovery::decode)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    notice = "本机草稿读取失败，请核对后再编辑。"
                    null
                } else null
                if (!active()) return@launch
                opened = snapshot
                recovery = snapshot.candidate(editor, local)
                draftKey = snapshot.key.takeIf { recovery == null }
                if (recovery?.let(snapshot::matches) == false) {
                    notice = "发现本机草稿，请恢复并核对云端内容后再保存。"
                }
                baseline = editor.frame()
                state.value = state.value.copy(documentEditor = editor.copy(draftRecovered = recovery != null),
                    documentVersions = emptyList(), documentLoading = false, documentNotice = notice)
                if ("VERSION_READ" in fresh.permissions) {
                    val versions = api.documentVersions(item.id)
                    if (active() && state.value.documentEditor?.baseVersion == editor.baseVersion) {
                        state.value = state.value.copy(documentVersions = versions)
                    }
                }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                if (active()) {
                    if (failure is ApiException && failure.status in setOf(403, 404)) {
                        revoke(item.id)
                        return@launch
                    }
                    state.value = state.value.copy(documentLoading = false, documentError = "无法读取文档或历史版本，请重试")
                    onFailure(failure)
                }
            }
        }
    }

    fun recover() {
        val draft = recovery ?: return
        val editor = state.value.documentEditor?.takeIf { it.editable && it.draftRecovered && !it.savingVersion } ?: return
        val restored = editor.withBody(draft.body).copy(title = draft.title?.takeIf { editor.canRename } ?: editor.title)
            .changed(draft.body != editor.body())
        history.record(editor.frame())
        draftKey = opened.key.takeIf { opened.matches(draft) }
        state.value = state.value.copy(documentEditor = if (draft.version == editor.baseVersion && draftKey != null)
            restored.copy(canUndo = true) else
            restored.copy(saveState = DocumentSaveState.CONFLICT, baseVersion = draft.version,
                conflictMessage = "草稿或正式版本可能已变化，请核对后继续。"))
        recovery = null
    }

    fun change(content: Boolean, update: (NativeDocumentEditorState) -> NativeDocumentEditorState) {
        val current = state.value.documentEditor ?: return
        if (!current.editable || current.savingVersion || current.draftRecovered || (!content && !current.canRename) ||
            current.saveState == DocumentSaveState.CONFLICT) return
        val next = update(current)
        if (next.frame() == current.frame() || state.value.documentReview != null) return
        history.record(current.frame())
        applyChange(next, content)
    }

    fun applyBatch(plan: TablePlan): Boolean {
        val current = state.value.documentEditor ?: return false
        if (!plan.applicable(current) || state.value.documentReview != null || baseline == null) return false
        change(true) { editor -> if (editor === current) editor.copy(rows = plan.rows) else editor }
        return state.value.documentEditor?.rows === plan.rows
    }

    fun undo(redo: Boolean = false) {
        val current = state.value.documentEditor ?: return
        if (!current.editable || current.savingVersion || current.saveState == DocumentSaveState.CONFLICT ||
            state.value.documentReview != null) return
        val frame = history.move(current.frame(), redo) ?: return
        applyChange(frame.applyTo(current), true)
    }

    private fun applyChange(updated: NativeDocumentEditorState, content: Boolean) {
        val original = baseline ?: return
        val dirty = if (content) updated.body() != original.applyTo(updated).body() else updated.bodyChanged
        val next = updated.changed(content).copy(bodyChanged = dirty, canUndo = history.canUndo, canRedo = history.canRedo)
        state.value = state.value.copy(documentEditor = next, documentNotice = null, documentError = null)
        schedule(next)
    }

    private fun revoke(fileId: String) {
        val account = state.value.session ?: return
        val local = storage(account, fileId)
        close()
        state.value = state.value.copy(documentEditor = null, documentVersions = emptyList(), documentLoading = false,
            documents = state.value.documents.filterNot { it.id == fileId }, documentNotice = null,
            documentError = "文档不可用或权限已变更，已关闭编辑器。请刷新授权列表。")
        scope.launch { writes.withLock { runCatching { local.write(null) } } }
    }

    fun dismissReview() {
        reviewRequest++
        reviewedKey = null
        if (state.value.documentReview != null) state.value = state.value.copy(documentReview = null)
    }

    fun review(version: Int? = null) {
        val item = selected ?: return
        val account = state.value.session ?: return
        val editor = state.value.documentEditor ?: return
        if (editor.fileId != item.id || editor.savingVersion) return
        if (version == null && editor.saveState != DocumentSaveState.CONFLICT) return
        if (version != null && ("VERSION_READ" !in item.permissions ||
                state.value.documentVersions.none { it.versionNo == version })) return
        val ticket = ++reviewRequest
        fun active() = reviewRequest == ticket && state.value.session === account &&
            state.value.documentEditor?.fileId == item.id && state.value.documentCenterOpen
        val loading = DocumentReview(version == null, version)
        state.value = state.value.copy(documentReview = loading)
        scope.launch {
            try {
                val metadata = api.fileMetadata(item.id)
                if (!active()) return@launch
                val rights = metadata.permissions.intersect(item.permissions)
                val canEdit = rights.containsAll(setOf("EDIT_CONTENT", "CREATE_VERSION", "PREVIEW"))
                if (metadata.id != item.id || "PREVIEW" !in rights || editor.editable && !canEdit ||
                    version != null && "VERSION_READ" !in rights) return@launch revoke(item.id)
                val content = api.documentContent(item.id, version)
                if (!active()) return@launch
                check(content.version == (version ?: metadata.currentVersion))
                val fresh = item.copy(name = metadata.displayName, version = metadata.currentVersion,
                    permissions = rights, canEdit = canEdit)
                val preview = documentEditor(fresh, content)
                check(validateNativeDocument(preview) == null)
                val snapshot = if (version == null) DraftSnapshot.observed(api.readDocumentDraft(item.id)) else null
                if (!active()) return@launch
                if (snapshot != null) check(snapshot.key != null)
                val cloud = snapshot?.cloud?.let { draft ->
                    check(draft.version in 1..preview.baseVersion)
                    preview.withBody(draft.body).copy(baseVersion = draft.version).also {
                        check(validateNativeDocument(it) == null)
                    }
                }
                reviewedKey = snapshot?.key
                state.value = state.value.copy(documentReview = loading.copy(preview = preview, cloud = cloud))
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                if (!active()) return@launch
                when ((failure as? ApiException)?.status) {
                    401 -> onFailure(failure)
                    403, 404 -> revoke(item.id)
                    else -> state.value = state.value.copy(documentReview = loading.copy(error = "版本暂不可用，请重试"))
                }
            }
        }
    }

    fun resolve(choice: Resolution) {
        val current = state.value.documentEditor ?: return
        val review = state.value.documentReview?.takeIf { it.latest } ?: return
        val latest = review.preview ?: return
        val confirmed = reviewedKey ?: return
        if (current.saveState != DocumentSaveState.CONFLICT || current.fileId != latest.fileId ||
            !latest.editable || latest.baseVersion < current.baseVersion) return
        val next = when (choice) {
            Resolution.CLOUD -> latest.fromCloud(review.cloud ?: return)
            else -> current.resolveAgainst(latest, choice == Resolution.MINE)
        }
        draftKey = confirmed
        debounce?.cancel()
        dismissReview()
        baseline = latest.frame()
        history.clear()
        recovery = null
        val dirty = next.saveState == DocumentSaveState.DIRTY
        state.value = state.value.copy(documentEditor = next, documentError = null,
            documentNotice = if (dirty) "已载入所选修改，请核对正文后手动保存新版本。"
                else "已载入正式版本。原恢复草稿不会自动发布。")
        if (dirty && choice == Resolution.MINE) schedule(next)
    }

    fun startFresh() {
        val editor = state.value.documentEditor ?: return
        if (!editor.editable || editor.savingVersion || !editor.draftRecovered) return
        recovery = null
        draftKey = opened.key
        state.value = state.value.copy(documentEditor = editor.copy(draftRecovered = false),
            documentNotice = "已选择正式版本。继续修改会替换原草稿。")
    }

    fun keepAndLeave() {
        val account = state.value.session ?: return
        val editor = state.value.documentEditor ?: return
        val id = editor.fileId ?: return
        if (!editor.editable || editor.savingVersion || editor.draftRecovered || state.value.documentReview != null) return
        val epoch = generation
        val local = storage(account, id)
        val pending = editor.copy(savingVersion = true)
        fun active() = generation == epoch && state.value.session === account && state.value.documentEditor === pending
        debounce?.cancel()
        state.value = state.value.copy(documentEditor = pending, documentError = null)
        scope.launch {
            writes.withLock {
                if (!active()) return@withLock
                val persisted = persistRecovery(editor, draftKey) { raw ->
                    check(active())
                    local.write(raw)
                }
                if (!active()) return@withLock
                if (persisted) {
                    close()
                    state.value = state.value.copy(documentEditor = null, documentVersions = emptyList(),
                        documentNotice = "已保存本机草稿，24 小时内可在本设备恢复。")
                } else {
                    state.value = state.value.copy(documentEditor = editor.copy(saveState =
                        if (editor.saveState == DocumentSaveState.AUTO_SAVING) DocumentSaveState.DIRTY else editor.saveState),
                        documentError = "本机草稿未保存，请检查内容大小和存储空间后重试。")
                }
            }
        }
    }

    private fun schedule(snapshot: NativeDocumentEditorState) {
        debounce?.cancel()
        val epoch = generation
        debounce = scope.launch {
            delay(650)
            if (epoch == generation && state.value.documentEditor === snapshot && !snapshot.savingVersion) {
                write(draftOnly = true)
            }
        }
    }

    fun write(draftOnly: Boolean = false, restore: Int? = null) {
        val account = state.value.session ?: return
        val editor = state.value.documentEditor ?: return
        val id = editor.fileId ?: return
        if (!editor.editable || editor.savingVersion || editor.draftRecovered || editor.saveState == DocumentSaveState.CONFLICT ||
            !draftOnly && state.value.documentReview != null) return
        if (restore != null && (!editor.canRestoreVersion || editor.bodyChanged || editor.title != editor.originalTitle ||
                state.value.documentVersions.none { it.versionNo == restore } || restore == editor.baseVersion)) return
        if (validateNativeDocument(editor) != null || editor.title.isBlank()) return
        val epoch = generation
        val local = storage(account, id)
        fun current() = state.value.documentEditor?.takeIf { epoch == generation && state.value.session === account && it.fileId == id }
        if (!draftOnly) debounce?.cancel()
        state.value = state.value.copy(documentEditor = editor.copy(savingVersion = !draftOnly,
            saveState = DocumentSaveState.AUTO_SAVING, conflictMessage = null))
        scope.launch {
            writes.withLock {
                val now = current() ?: return@withLock
                if (draftOnly && (now.savingVersion || now.revision != editor.revision)) return@withLock
                var persisted = false
                var title = editor.originalTitle
                suspend fun persist() = persistRecovery(editor, draftKey) { raw ->
                    check(current() != null)
                    local.write(raw)
                }
                try {
                    if (restore == null) {
                        persisted = persist()
                        if (current() == null) return@withLock
                    }
                    val expected = draftKey
                    if (restore == null && expected == null && (editor.bodyChanged || draftOnly && editor.title == title)) {
                        throw ApiException(409, "DOCUMENT_DRAFT_CONFLICT", "请先核对云端草稿")
                    }
                    if (draftOnly) {
                        if (editor.bodyChanged || editor.title == editor.originalTitle) {
                            val key = api.saveDocumentDraft(id, editor.baseVersion, editor.body(),
                                "draft:${editor.commandId}", checkNotNull(expected))
                            if (current() == null) return@withLock
                            draftKey = key
                            persisted = persist()
                        }
                        val latest = current() ?: return@withLock
                        if (latest.revision == editor.revision && !latest.savingVersion) {
                            val status = when {
                                editor.title == title && !editor.bodyChanged -> DocumentSaveState.CLEAN
                                editor.title == title && editor.bodyChanged -> DocumentSaveState.CLOUD_DRAFT
                                persisted -> DocumentSaveState.OFFLINE_DRAFT
                                else -> DocumentSaveState.DIRTY
                            }
                            state.value = state.value.copy(documentEditor = latest.copy(saveState = status))
                        }
                        return@withLock
                    }
                    if (editor.canRename && editor.title.trim() != title) {
                        title = api.renameFile(id, editor.title.trim()).displayName
                    }
                    if (current() == null) return@withLock
                    val result = when {
                        restore != null -> api.restoreDocumentVersion(id, restore,
                            java.util.UUID.nameUUIDFromBytes("${editor.commandId}:restore:$restore".toByteArray()).toString(),
                            expectedVersion = editor.baseVersion)
                        editor.bodyChanged -> api.saveDocument(id, editor.baseVersion, editor.body(), "MANUAL_SAVE",
                            editor.commandId, checkNotNull(expected))
                        else -> null
                    }
                    if (current() == null) return@withLock
                    if (result != null) check(result.fileId == id && result.kind == editor.kind.name &&
                        result.version == editor.baseVersion + 1)
                    if (result != null && restore == null) draftKey = ""
                    if (current()?.revision == editor.revision) runCatching { local.write(null) }
                    val latest = current() ?: return@withLock
                    val acknowledged = latest.acknowledge(editor, result?.version ?: editor.baseVersion, title)
                    val saved = (result?.let { editor.withBody(it.content) } ?: editor).copy(title = title)
                    baseline = saved.frame()
                    history.clear()
                    val updated = (if (restore != null && latest.revision == editor.revision)
                        saved.frame().applyTo(acknowledged) else acknowledged).copy(canUndo = false, canRedo = false)
                    state.value = state.value.copy(documentEditor = updated, documentReview = null,
                        documentNotice = if (restore != null) "已从 v$restore 恢复为 v${updated.baseVersion}" else null)
                    if (updated.saveState == DocumentSaveState.DIRTY) schedule(updated)
                    refresh()
                    if (selected?.permissions?.contains("VERSION_READ") == true) {
                        runCatching { api.documentVersions(id) }.onSuccess { versions ->
                            if (current() != null) state.value = state.value.copy(documentVersions = versions)
                        }.onFailure {
                            if (it is CancellationException || it is ApiException && it.status in setOf(401, 403, 404)) throw it
                            if (current() != null) state.value = state.value.copy(documentVersions = emptyList(),
                                documentNotice = "保存成功，版本列表暂未刷新")
                        }
                    }
                } catch (failure: Exception) {
                    if (failure is CancellationException) throw failure
                    val latest = current() ?: return@withLock
                    if (failure is ApiException && failure.status == 401) return@withLock onFailure(failure)
                    if (failure is ApiException && failure.status in setOf(403, 404)) return@withLock revoke(id)
                    if (draftOnly && (latest.revision != editor.revision || latest.savingVersion)) return@withLock
                    val status = when {
                        failure is ApiException && failure.status == 409 -> DocumentSaveState.CONFLICT
                        persisted && failure is java.io.IOException -> DocumentSaveState.OFFLINE_DRAFT
                        else -> DocumentSaveState.FAILED
                    }
                    state.value = state.value.copy(documentEditor = latest.copy(originalTitle = title,
                        savingVersion = false, saveState = status, conflictMessage = when (status) {
                            DocumentSaveState.CONFLICT -> if (title != editor.originalTitle)
                                "标题已保存，请核对正式版本与云端草稿。" else "请核对正式版本与云端草稿后继续。"
                            DocumentSaveState.OFFLINE_DRAFT -> if (title != editor.originalTitle) "标题已更改，正文仅保存在本机。"
                                else "网络不可用，恢复连接后请再次保存。"
                            else -> if (title != editor.originalTitle) "标题已更改，正文未保存" else "未能保存，请检查网络和权限"
                        }))
                }
            }
        }
    }
}
