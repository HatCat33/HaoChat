package com.haochat.mobile

import com.haochat.mobile.model.Conversation
import com.haochat.mobile.model.DirectoryMember
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

internal fun DirectoryMember.canContact(user: String?) =
    user != null && id != user && status == "ACTIVE" && memberType in setOf("INTERNAL", "EXTERNAL", "VISITOR")

/** Directory browsing and detail actions are serialized on the UI dispatcher. */
internal class DirectoryController(
    private val state: MutableStateFlow<MainUiState>,
    private val scope: CoroutineScope,
    private val lookup: suspend (String?, String?) -> List<DirectoryMember>,
    private val save: suspend (String, Boolean, Boolean) -> DirectoryMember,
    private val create: suspend (String) -> Conversation,
    private val openChat: (Conversation) -> Unit,
    private val failure: (Throwable) -> Unit,
) {
    private var searchJob: Job? = null
    private var actionJob: Job? = null
    private var revision = 0L
    private var visit = 0L

    fun reset() {
        revision++
        visit++
        searchJob?.cancel()
        actionJob?.cancel()
    }

    // A home refresh must not replace newer results, a filtered directory or an in-flight edit.
    fun homeGuard(): () -> Boolean {
        val account = state.value.session
        val token = revision
        fun eligible() = with(state.value) {
            session === account && directoryQuery.isBlank() && directoryDepartmentId == null &&
                !directorySearching && !directoryActionPending && selectedDirectoryMember == null
        }
        val allowed = eligible()
        return { allowed && revision == token && eligible() }
    }

    fun search(input: String) = request(input.take(80), state.value.directoryDepartmentId, true)
    fun selectDepartment(id: String?) = request("", id, false)
    fun refresh() = request(state.value.directoryQuery, state.value.directoryDepartmentId, false)

    private fun request(input: String, department: String?, debounce: Boolean) {
        val account = state.value.session ?: return
        if (state.value.directoryActionPending) return
        val token = ++revision
        searchJob?.cancel()
        close()
        state.value = state.value.copy(directoryQuery = input, directoryDepartmentId = department,
            directory = emptyList(), directorySearching = true, directoryFailed = false)
        fun current() = token == revision && state.value.session === account
        searchJob = scope.launch {
            if (debounce) delay(300)
            if (!current()) return@launch
            try {
                val result = lookup(input.trim().ifEmpty { null }, department)
                if (current()) state.value = state.value.copy(directory = result, directorySearching = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (current()) {
                    state.value = state.value.copy(directorySearching = false, directoryFailed = true)
                    failure(e)
                }
            }
        }
    }

    fun fromSearch(query: String, visible: List<DirectoryMember>, member: DirectoryMember) {
        if (state.value.directoryActionPending || member !in visible || !member.canContact(state.value.session?.userId)) return
        revision++
        searchJob?.cancel()
        state.value = state.value.copy(directoryQuery = query, directoryDepartmentId = null,
            directory = visible, directorySearching = false, directoryFailed = false)
        show(member)
    }

    fun show(member: DirectoryMember) {
        val now = state.value
        if (now.directoryActionPending || now.directorySearching || member !in now.directory ||
            !member.canContact(now.session?.userId)) return
        visit++
        state.value = now.copy(selectedDirectoryMember = member)
    }

    fun close() {
        visit++
        state.value = state.value.copy(selectedDirectoryMember = null)
    }

    private fun selected(member: DirectoryMember): Boolean = with(state.value) {
        !directoryActionPending && !directorySearching && member == selectedDirectoryMember &&
            member in directory && member.canContact(session?.userId)
    }

    fun preference(member: DirectoryMember, favorite: Boolean, blocked: Boolean) {
        if (!selected(member)) return
        if (blocked != member.blocked && (member.memberType == "INTERNAL" || favorite != member.favorite)) return
        if (favorite == member.favorite && blocked == member.blocked) return
        perform({ save(member.id, favorite, blocked) }) { updated, visible ->
            if (updated.id != member.id) error("无法核对联系人，请刷新")
            val now = state.value
            state.value = now.copy(
                selectedDirectoryMember = if (visible && updated.canContact(now.session?.userId)) updated else null,
                directory = now.directory.map { if (it.id == updated.id) updated else it },
                conversations = now.conversations.map {
                    if (it.peerUserId == updated.id) it.copy(peerBlocked = updated.blocked) else it
                },
            )
        }
    }

    fun start(member: DirectoryMember) {
        if (!selected(member) || member.blocked) return
        val existing = state.value.conversations.firstOrNull { it.peerUserId == member.id }
        if (existing != null) {
            if (!existing.peerBlocked) {
                close()
                openChat(existing)
            } else failure(IllegalStateException("该联系人已拉黑，请刷新通讯录"))
            return
        }
        perform({ create(member.id) }) { result, visible ->
            if (result.peerUserId != member.id || result.peerBlocked) error("当前无法发起单聊，请刷新通讯录")
            if (visible) {
                close()
                state.value = state.value.copy(
                    conversations = listOf(result) + state.value.conversations.filterNot { it.id == result.id },
                )
                openChat(result)
            }
        }
    }

    private fun <T> perform(action: suspend () -> T, commit: (T, Boolean) -> Unit) {
        val account = state.value.session ?: return
        val page = visit
        val timeline = state.value.timelineVisit
        val token = ++revision
        state.value = state.value.copy(directoryActionPending = true)
        fun current() = token == revision && state.value.session === account
        actionJob = scope.launch {
            try {
                if (!current()) return@launch
                val result = action()
                if (current()) commit(result, page == visit && state.value.timelineVisit == timeline &&
                    state.value.selectedChat == null && state.value.section == HomeSection.DIRECTORY)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (current()) failure(e)
            } finally {
                if (current()) state.value = state.value.copy(directoryActionPending = false)
            }
        }
    }
}
