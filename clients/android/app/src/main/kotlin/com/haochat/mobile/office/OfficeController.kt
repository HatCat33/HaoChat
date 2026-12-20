package com.haochat.mobile.office

import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.ApiException
import java.time.YearMonth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Main dispatcher only. Navigation invalidates reads, never retries or cancels a submitted command. */
internal class OfficeController(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<MainUiState>,
    private val onFailure: (Throwable) -> Unit,
    private val approvals: Boolean,
    private val batch: (YearMonth, Boolean) -> OfficeBatch,
) {
    private var reader: Job? = null
    private var selection: Job? = null
    private var selectionId = 0L
    private var fullRead = false
    var generation = 0L
        private set

    private val MainUiState.open get() = if (approvals) approvalsOpen else attendanceOpen
    private val MainUiState.status get() = if (approvals) approvalStatus else attendanceStatus

    private fun status(update: OfficeStatus.() -> OfficeStatus) {
        val current = state.value
        val next = current.status.update()
        state.value = if (approvals) current.copy(approvalStatus = next) else current.copy(attendanceStatus = next)
    }

    fun leaveSelection() {
        selectionId++
        selection?.cancel()
        if (approvals && state.value.approvalOpening) state.value = state.value.copy(approvalOpening = false)
    }

    fun close() {
        leaveSelection()
        generation++
        reader?.cancel()
        fullRead = false
        status { copy(loading = false, receipt = null) }
    }

    fun refresh(periodOnly: Boolean = false) {
        val current = state.value
        val account = current.session ?: return
        if (!current.open) return
        val month = runCatching { YearMonth.parse(current.attendanceMonth) }.getOrDefault(YearMonth.now())
        val ticket = ++generation
        val partial = periodOnly && !fullRead
        fullRead = !partial
        reader?.cancel()
        status { copy(loading = true) }
        fun active() = generation == ticket && state.value.session === account && state.value.open
        reader = scope.launch {
            try {
                val patches = batch(month, partial).load()
                if (active()) state.value = patches.mergeInto(state.value, approvals)
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                if (active()) onFailure(failure)
            } finally {
                if (active()) {
                    fullRead = false
                    status { copy(loading = false) }
                }
            }
        }
    }

    fun <T> select(read: suspend () -> T, merge: MainUiState.(T) -> MainUiState) {
        val account = state.value.session ?: return
        if (!state.value.open || state.value.status.writing) return
        leaveSelection()
        val ticket = selectionId
        state.value = state.value.copy(approvalOpening = true)
        fun active() = selectionId == ticket && state.value.session === account && state.value.open
        selection = scope.launch {
            try {
                val value = read()
                if (active()) state.value = state.value.merge(value)
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                if (active()) onFailure(failure)
            } finally {
                if (active()) state.value = state.value.copy(approvalOpening = false)
            }
        }
    }

    fun <T> submit(
        success: String, action: suspend () -> T, reload: Boolean = true,
        merge: MainUiState.(T) -> MainUiState = { this },
    ) {
        val account = state.value.session ?: return
        if (!state.value.open || state.value.status.writing) return
        val ticket = selectionId
        status { copy(writing = true, receipt = null) }
        scope.launch {
            try {
                val response = action()
                if (state.value.session !== account) return@launch
                val current = state.value
                val next = if (current.open && ticket == selectionId) current.merge(response) else current
                state.value = next.copy(notice = success, error = null)
                status { copy(receipt = success, writing = false) }
                if (reload && state.value.open) refresh()
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                if (state.value.session !== account) return@launch
                if (failure is ApiException && failure.status in setOf(403, 404) && ticket == selectionId && approvals) {
                    state.value = state.value.copy(selectedApproval = null, selectedApprovalTaskId = null,
                        selectedApprovalDefinition = null, approvalDraftAttachments = emptyList())
                    refresh()
                }
                if (failure is java.io.IOException) {
                    status { copy(receipt = "未收到操作回执，请先刷新核对结果，避免重复提交。") }
                }
                onFailure(failure)
            } finally {
                if (state.value.session === account) status { copy(writing = false) }
            }
        }
    }
}
