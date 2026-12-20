package com.haochat.mobile.files

import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.ApiException
import com.haochat.mobile.model.SecureFile
import com.haochat.mobile.messaging.ForwardRecipient
import com.haochat.mobile.model.Session
import com.haochat.mobile.network.HaoChatApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** A file request belongs to an account, a visit, and (for details) a selection. */
internal class FileLibraryController(
    private val api: HaoChatApi,
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<MainUiState>,
    private val onExpired: (Throwable) -> Unit,
    private val afterSend: () -> Unit,
) {
    private var visit = 0L
    private var listing = 0L
    private var selection = 0L
    private var reader: Job? = null
    private var detail: Job? = null
    private var command: Job? = null
    private var commandOwner: Session? = null
    private var uncertainOwner: Session? = null

    /** Bind an external picker/location-style callback to the page that requested it. */
    fun transferGuard(): () -> Boolean {
        val account = state.value.session
        val epoch = visit
        val ticket = selection
        return { account != null && state.value.session === account && visit == epoch &&
            selection == ticket && state.value.fileLibraryOpen }
    }

    private fun writingFor(account: Session?) = account != null && commandOwner === account && command?.isActive == true

    private fun feedback(change: FileWorkspaceState.() -> FileWorkspaceState) {
        state.value = state.value.copy(fileWorkspace = state.value.fileWorkspace.change())
    }

    fun reset() {
        visit++
        listing++
        selection++
        reader?.cancel()
        detail?.cancel()
    }

    fun enter() {
        if (state.value.session == null) return
        if (uncertainOwner !== state.value.session) uncertainOwner = null
        reset()
        state.value = state.value.copy(fileLibraryOpen = true, fileLibraryReturnToApproval = false,
            selectedLibraryFile = null, fileVersions = emptyList(), fileVersionsLoading = false,
            fileLibrary = emptyList(), fileLibraryQuery = "", fileLibraryStatus = "AVAILABLE",
            fileLibraryLocation = "ALL", fileLibrarySearching = false,
            fileWorkspace = FileWorkspaceState(writing = writingFor(state.value.session),
                writeBlocked = uncertainOwner === state.value.session))
        refresh()
    }

    fun attachment(file: SecureFile) {
        if (state.value.session == null) return
        reset()
        state.value = state.value.copy(fileLibraryOpen = true, fileLibraryReturnToApproval = true,
            selectedLibraryFile = file, fileVersions = emptyList(), fileVersionsLoading = false,
            fileLibrary = emptyList(), fileLibrarySearching = false,
            fileWorkspace = FileWorkspaceState(writing = writingFor(state.value.session),
                writeBlocked = uncertainOwner === state.value.session))
        readVersions(file)
    }

    fun back() {
        val exit = state.value.fileLibraryReturnToApproval ||
            (state.value.selectedLibraryFile == null && !state.value.fileWorkspace.opening)
        selection++
        detail?.cancel()
        if (exit) reset()
        state.value = state.value.copy(fileLibraryOpen = !exit, fileLibraryReturnToApproval = false,
            selectedLibraryFile = null, fileVersions = emptyList(), fileVersionsLoading = false,
            fileLibrary = if (exit) emptyList() else state.value.fileLibrary,
            fileLibrarySearching = if (exit) false else state.value.fileLibrarySearching)
        feedback { copy(opening = false, error = null, versionsError = null, receipt = null,
            loading = if (exit) false else loading) }
    }

    /** Leave this visit before opening the native editor's own catalog and authorization flow. */
    fun leaveForDocumentCenter(): Boolean {
        val current = state.value
        if (current.session == null || !current.fileLibraryOpen || !current.fileWorkspace.canWrite ||
            current.selectedLibraryFile?.isNativeDocument() != true) return false
        reset()
        state.value = current.copy(fileLibraryOpen = false, fileLibraryReturnToApproval = false,
            selectedLibraryFile = null, fileVersions = emptyList(), fileVersionsLoading = false,
            fileLibrary = emptyList(), fileLibrarySearching = false, fileWorkspace = FileWorkspaceState())
        return true
    }

    fun status(status: String) {
        if (state.value.fileWorkspace.writing || status !in setOf("AVAILABLE", "DELETED") ||
            status == state.value.fileLibraryStatus) return
        selection++
        detail?.cancel()
        state.value = state.value.copy(fileLibraryStatus = status, fileLibraryQuery = "",
            fileLibraryLocation = "ALL", selectedLibraryFile = null, fileVersions = emptyList(),
            fileVersionsLoading = false)
        feedback { copy(opening = false, versionsError = null, receipt = null) }
        refresh()
    }

    fun query(query: String) {
        if (state.value.fileWorkspace.writing) return
        state.value = state.value.copy(fileLibraryQuery = query)
        refresh(debounce = true)
    }

    fun refresh(debounce: Boolean = false) {
        if (state.value.fileWorkspace.writing) return
        if (state.value.fileWorkspace.writeBlocked) {
            selection++
            detail?.cancel()
            state.value = state.value.copy(selectedLibraryFile = null, fileVersions = emptyList(), fileVersionsLoading = false)
        }
        val start = state.value
        if (!start.fileLibraryOpen || start.session == null) return
        val epoch = visit
        val ticket = ++listing
        reader?.cancel()
        val query = start.fileLibraryQuery.trim()
        fun active() = visit == epoch && listing == ticket && state.value.session === start.session &&
            state.value.fileLibraryOpen
        state.value = start.copy(fileLibrary = emptyList(), fileLibrarySearching = query.length >= 2)
        feedback { copy(loading = query.length != 1, error = null,
            versionsError = if (state.value.selectedLibraryFile == null) null else versionsError) }
        if (query.length == 1) {
            if (state.value.fileWorkspace.writeBlocked) feedback {
                copy(error = "请输入至少两个字，或清空搜索后刷新核对。")
            }
            return
        }
        reader = scope.launch {
            try {
                if (debounce) delay(300)
                if (!active()) return@launch
                val files = when {
                    start.fileLibraryStatus == "DELETED" -> api.fileLibrary("DELETED").filter {
                        query.isEmpty() || it.displayName.contains(query, ignoreCase = true)
                    }
                    query.isEmpty() -> api.fileLibrary()
                    else -> api.searchFiles(query)
                }
                if (active()) {
                    state.value = state.value.copy(fileLibrary = files.filter { it.status == start.fileLibraryStatus })
                    if (uncertainOwner === start.session) uncertainOwner = null
                    feedback { copy(writeBlocked = false) }
                }
            } catch (failure: Exception) {
                if (failure is CancellationException) {
                    if (active()) feedback { copy(writeBlocked = true, error = "文件列表读取已中断，请重新加载。") }
                    throw failure
                }
                if (!active()) return@launch
                if (failure is ApiException && failure.status == 401) onExpired(failure)
                else feedback { copy(writeBlocked = true, error = if (failure.denied()) "当前文件范围不可访问，请重新进入。"
                    else "文件列表未能刷新，请重试。") }
            } finally {
                if (active()) {
                    state.value = state.value.copy(fileLibrarySearching = false)
                    feedback { copy(loading = false) }
                }
            }
        }
    }

    fun open(id: String) {
        val start = state.value
        if (!start.fileLibraryOpen || start.session == null || start.fileWorkspace.writing) return
        val epoch = visit
        val ticket = ++selection
        detail?.cancel()
        state.value = start.copy(selectedLibraryFile = null, fileVersions = emptyList(), fileVersionsLoading = false)
        feedback { copy(opening = true, versionsError = null, error = null, receipt = null) }
        fun active() = visit == epoch && selection == ticket && state.value.session === start.session && state.value.fileLibraryOpen
        detail = scope.launch {
            var metadataRead = false
            try {
                if (!active()) return@launch
                val file = api.fileMetadata(id)
                if (!active()) return@launch
                state.value = state.value.copy(selectedLibraryFile = file)
                metadataRead = true
                feedback { copy(opening = false) }
                loadVersions(file, ::active)
            } catch (failure: Exception) {
                if (failure is CancellationException) {
                    if (active() && !metadataRead) feedback { copy(writeBlocked = true, error = "文件详情读取已中断，请重新加载。") }
                    throw failure
                }
                if (!active()) return@launch
                if (failure is ApiException && failure.status == 401) onExpired(failure)
                else feedback { copy(writeBlocked = true, error = if (failure.denied()) "文件已不可访问，请返回列表。" else "文件详情未能加载，请重试。") }
            } finally {
                if (active()) feedback { copy(opening = false) }
            }
        }
    }

    fun retryVersions() = state.value.selectedLibraryFile?.let(::readVersions) ?: Unit

    private fun readVersions(file: SecureFile) {
        val start = state.value
        val epoch = visit
        val ticket = ++selection
        detail?.cancel()
        detail = scope.launch {
            loadVersions(file) { visit == epoch && selection == ticket && state.value.session === start.session &&
                state.value.fileLibraryOpen && state.value.selectedLibraryFile?.id == file.id }
        }
    }

    private suspend fun loadVersions(file: SecureFile, active: () -> Boolean) {
        if (!active()) return
        state.value = state.value.copy(fileVersions = emptyList(), fileVersionsLoading = file.canReadVersions())
        feedback { copy(versionsError = null) }
        if (!file.canReadVersions()) return
        try {
            val versions = api.fileVersions(file.id)
            if (active()) state.value = state.value.copy(fileVersions = versions)
        } catch (failure: Exception) {
            if (failure is CancellationException) {
                if (active()) feedback { copy(versionsError = "版本历史读取已中断，请重新加载。") }
                throw failure
            }
            if (!active()) return
            if (failure is ApiException && failure.status == 401) onExpired(failure)
            else {
                if (failure.denied()) state.value = state.value.copy(selectedLibraryFile = null, fileLibrary = emptyList(), fileVersionsLoading = false)
                feedback { copy(versionsError = if (failure.denied()) "文件权限已变化，请重新打开核对。"
                    else "版本历史未能加载，请重试。") }
            }
        } finally {
            if (active()) state.value = state.value.copy(fileVersionsLoading = false)
        }
    }

    private fun selected(id: String, vararg rights: String): SecureFile? = state.value.selectedLibraryFile
        ?.takeIf { it.id == id && rights.all(it.permissions::contains) }

    fun upload(name: String, type: String, bytes: ByteArray) = write("文件已安全上传", {
        api.uploadFile(name, type, bytes)
    }, resetFilter = true)

    fun rename(id: String, name: String) {
        if (selected(id, "RENAME") == null || name.trim().isEmpty()) return
        write("文件已重命名", { api.renameFile(id, name.trim()) })
    }

    fun move(id: String, location: String) {
        if (selected(id, "MOVE") == null || location !in locations) return
        write("文件已移动", { api.moveFile(id, location) })
    }

    fun copy(id: String, name: String, location: String) {
        if (selected(id)?.canCopyBinary() != true || name.trim().isEmpty() || location !in locations) return
        write("副本已创建", { api.copyFile(id, name.trim(), location) })
    }

    fun delete(id: String) {
        if (selected(id, "DELETE") == null) return
        write("文件已移入回收站", { api.deleteFile(id); null })
    }

    fun restore(id: String) {
        if (state.value.fileLibraryStatus != "DELETED" || state.value.fileLibrary.none { it.id == id && it.canRestore }) return
        write("文件已恢复到我的文件", { api.restoreFile(id); null })
    }

    fun uploadVersion(id: String, name: String, type: String, bytes: ByteArray) {
        if (selected(id)?.canUploadBinaryVersion() != true) return
        write("新版本已上传", { api.uploadFileVersion(id, name, type, bytes) })
    }

    fun restoreVersion(id: String, version: Int) {
        val file = selected(id) ?: return
        if (!file.canRestoreVersion() || version == file.currentVersion || state.value.fileVersions.none { it.versionNo == version }) return
        write("历史版本已恢复为最新版本", { api.restoreFileVersion(id, version) })
    }

    fun send(file: SecureFile, recipient: ForwardRecipient) {
        if (!state.value.validFileRecipient(file, recipient)) return
        val target = recipient.key
        write("文件已发送到${if (target.group) "群聊" else "单聊"}", {
            api.sendFileMessage(target.id, target.group, file.id)
            null
        }, sent = true, stillAllowed = { state.value.validFileRecipient(file, recipient) })
    }

    private fun write(
        receipt: String, action: suspend () -> SecureFile?, resetFilter: Boolean = false, sent: Boolean = false,
        stillAllowed: () -> Boolean = { true },
    ) {
        val start = state.value
        if (!start.fileLibraryOpen || start.session == null || !start.fileWorkspace.canWrite ||
            writingFor(start.session) || uncertainOwner === start.session) return
        val epoch = visit
        val ticket = selection
        fun active() = visit == epoch && state.value.session === start.session && state.value.fileLibraryOpen
        listing++
        reader?.cancel()
        feedback { copy(writing = true, loading = false, error = null, receipt = null) }
        commandOwner = start.session
        command = scope.launch {
            try {
                if (!active() || ticket != selection) return@launch
                if (!stillAllowed()) {
                    feedback { copy(error = "文件或目标已变化，请重新选择") }
                    return@launch
                }
                val updated = action()
                if (!active()) return@launch
                // Commit acknowledgement precedes any optional read. A failed refresh must never replay a write.
                feedback { copy(receipt = receipt, writing = false) }
                if (ticket == selection) {
                    selection++
                    detail?.cancel()
                    state.value = state.value.copy(selectedLibraryFile = updated, fileVersions = emptyList(), fileVersionsLoading = false)
                }
                if (sent) {
                    reset()
                    state.value = state.value.copy(fileLibraryOpen = false, fileLibraryReturnToApproval = false, notice = receipt)
                    afterSend()
                } else {
                    if (resetFilter) state.value = state.value.copy(fileLibraryStatus = "AVAILABLE", fileLibraryQuery = "", fileLibraryLocation = "ALL")
                    refresh()
                    if (ticket + 1 == selection && updated != null) readVersions(updated)
                }
            } catch (failure: Exception) {
                if (failure is CancellationException) {
                    if (active()) {
                        uncertainOwner = start.session
                        feedback { copy(writeBlocked = true, error = "操作回执尚未确认，请刷新核对后再继续。") }
                    }
                    throw failure
                }
                if (!active()) return@launch
                if (failure is ApiException && failure.status == 401) onExpired(failure)
                else {
                    val invalid = failure is ApiException && failure.status == 400
                    if (!invalid) uncertainOwner = start.session
                    if (failure.denied()) state.value = state.value.copy(selectedLibraryFile = null, fileVersions = emptyList(), fileLibrary = emptyList())
                    feedback { copy(writeBlocked = !invalid, error = when {
                        failure.denied() -> "当前操作未获授权，请刷新核对权限。"
                        invalid -> "提交内容不符合要求，请修改后重试。"
                        failure is ApiException && failure.status == 409 -> "文件状态已变化，请刷新核对后再继续。"
                        else -> "未能确认操作结果，请刷新核对后再决定是否重试。"
                    }) }
                }
            } finally {
                if (state.value.session === start.session) {
                    feedback { copy(writing = false) }
                    if (!active() && state.value.fileLibraryOpen) refresh()
                }
            }
        }
    }

    private fun Exception.denied() = this is ApiException && status in setOf(403, 404)
    private companion object { val locations = setOf("PERSONAL", "TEAM", "CHAT") }
}
