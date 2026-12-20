package com.haochat.mobile.messaging

import com.haochat.mobile.MainUiState
import com.haochat.mobile.MessageDiscoveryView
import com.haochat.mobile.SelectedChat
import com.haochat.mobile.model.DirectoryMember
import com.haochat.mobile.model.FileLibraryItem
import com.haochat.mobile.model.GroupConversation
import com.haochat.mobile.model.MessageDiscoveryItem
import com.haochat.mobile.model.UnifiedSearchResults
import com.haochat.mobile.network.section
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

internal data class DiscoveryRequest(
    val query: String,
    val favorites: Boolean,
    val id: String?,
    val group: Boolean?,
) {
    init {
        require((id == null) == (group == null) && id?.isBlank() != true)
    }

    fun accepts(item: MessageDiscoveryItem): Boolean = id == null ||
        (item.conversationId == id && item.group == group)
}

internal data class DiscoveryResponse(val data: UnifiedSearchResults, val unavailable: List<String>)

internal class DiscoveryLoader(
    private val direct: suspend (String, String?) -> List<MessageDiscoveryItem>,
    private val group: suspend (String, String?) -> List<MessageDiscoveryItem>,
    private val directStars: suspend (String?) -> List<MessageDiscoveryItem>,
    private val groupStars: suspend (String?) -> List<MessageDiscoveryItem>,
    private val directory: suspend (String) -> List<DirectoryMember>,
    private val files: suspend (String) -> List<FileLibraryItem>,
) {
    suspend fun fetch(request: DiscoveryRequest, groups: List<GroupConversation>): DiscoveryResponse = coroutineScope {
        val global = !request.favorites && request.id == null
        val directHits = async { section {
            when {
                request.group == true -> emptyList()
                request.favorites -> directStars(request.id)
                else -> direct(request.query, request.id)
            }
        } }
        val groupHits = async { section {
            when {
                request.group == false -> emptyList()
                request.favorites -> groupStars(request.id)
                else -> group(request.query, request.id)
            }
        } }
        val people = async { section { if (global) directory(request.query) else emptyList() } }
        val documents = async { section { if (global) files(request.query) else emptyList() } }
        val failed = mutableListOf<String>()
        fun <T> Result<List<T>>.items(label: String): List<T> = getOrElse { failed.add(label); emptyList() }
        val messages = (directHits.await().items("单聊") + groupHits.await().items("群聊"))
            .filter(request::accepts).sortedByDescending { it.timestamp }
        val matches = if (global) groups.filter { it.title.contains(request.query, ignoreCase = true) } else emptyList()
        val result = UnifiedSearchResults(people.await().items("联系人"), matches, messages, documents.await().items("文件"))
        DiscoveryResponse(result, failed)
    }
}

/** One request owns the visible tab. Changing query, account, scope or tab invalidates it. */
internal class DiscoveryController(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<MainUiState>,
    private val fetch: suspend (DiscoveryRequest, List<GroupConversation>) -> DiscoveryResponse,
    private val expired: (Throwable) -> Unit,
) {
    private var generation = 0L
    private var pending: Job? = null

    fun open(chat: SelectedChat? = null) {
        close()
        state.value = state.value.copy(
            messageDiscoveryOpen = true,
            messageDiscoveryConversationId = chat?.id,
            messageDiscoveryConversationGroup = chat?.group,
            messageDiscoveryScopeTitle = chat?.title,
        )
    }

    fun close() {
        generation++
        pending?.cancel()
        pending = null
        state.value = state.value.copy(
            messageDiscoveryOpen = false, messageDiscoverySearching = false, messageDiscoveryQuery = "",
            messageDiscoveryView = MessageDiscoveryView.SEARCH, messageDiscoveryWarning = null,
            messageDiscoveryConversationId = null, messageDiscoveryConversationGroup = null,
            messageDiscoveryScopeTitle = null, messageSearchResults = emptyList(),
            unifiedSearchResults = null, favoriteMessages = emptyList(),
        )
    }

    fun clearScope() {
        state.value = state.value.copy(messageDiscoveryConversationId = null,
            messageDiscoveryConversationGroup = null, messageDiscoveryScopeTitle = null)
        refresh()
    }

    fun select(view: MessageDiscoveryView) {
        if (state.value.messageDiscoveryView == view) return
        state.value = state.value.copy(messageDiscoveryView = view)
        refresh()
    }

    fun search(input: String) {
        state.value = state.value.copy(messageDiscoveryQuery = input.take(100))
        refresh(debounce = true)
    }

    fun refresh(debounce: Boolean = false) {
        val current = state.value
        val account = current.session ?: return
        if (!current.messageDiscoveryOpen) return
        val ticket = ++generation
        pending?.cancel()
        val request = DiscoveryRequest(current.messageDiscoveryQuery.trim(),
            current.messageDiscoveryView == MessageDiscoveryView.FAVORITES,
            current.messageDiscoveryConversationId, current.messageDiscoveryConversationGroup)
        val load = request.favorites || request.query.length >= 2
        state.value = current.copy(messageDiscoverySearching = load, messageDiscoveryWarning = null,
            messageSearchResults = emptyList(), favoriteMessages = emptyList(), unifiedSearchResults = null)
        if (!load) return
        fun active() = ticket == generation && state.value.session === account && state.value.messageDiscoveryOpen
        pending = scope.launch {
            if (debounce) delay(300)
            try {
                val response = fetch(request, current.groups)
                if (!active()) return@launch
                val data = response.data
                val warning = response.unavailable.takeIf { it.isNotEmpty() }?.joinToString("、", postfix = "暂时不可用")
                val next = state.value.copy(messageDiscoverySearching = false, messageDiscoveryWarning = warning)
                state.value = if (request.favorites) {
                    val found = data.messages.mapTo(mutableSetOf()) { it.messageId }
                    val ids = if (request.id == null && warning == null) found else next.favoriteMessageIds + found
                    next.copy(favoriteMessages = data.messages, favoriteMessageIds = ids)
                } else next.copy(messageSearchResults = data.messages, unifiedSearchResults = data)
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                if (active()) {
                    state.value = state.value.copy(messageDiscoverySearching = false, messageDiscoveryWarning = "加载失败")
                    expired(failure)
                }
            }
        }
    }
}
