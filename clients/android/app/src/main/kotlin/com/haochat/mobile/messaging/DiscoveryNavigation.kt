package com.haochat.mobile.messaging

import com.haochat.mobile.MainUiState
import com.haochat.mobile.MessageDiscoveryView
import com.haochat.mobile.canContact
import com.haochat.mobile.model.DirectoryMember
import com.haochat.mobile.model.GroupConversation
import com.haochat.mobile.model.UnifiedSearchResults
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow

internal enum class MatchKind(val label: String) {
    CONTACT("联系人"), GROUP("群聊"), FILE("文件"),
}

internal data class DiscoveryMatch(val kind: MatchKind, val id: String, val title: String, val subtitle: String)

internal fun UnifiedSearchResults.matches(user: String): List<DiscoveryMatch> = buildList<DiscoveryMatch> {
    contacts.filter { it.canContact(user) }.forEach {
        val label = when (it.memberType) {
            "VISITOR" -> "访客"
            "EXTERNAL" -> "外部联系人"
            else -> "企业成员"
        }
        add(DiscoveryMatch(MatchKind.CONTACT, it.id, it.displayName, "$label · 查看资料"))
    }
    groups.forEach { add(DiscoveryMatch(MatchKind.GROUP, it.id, it.title, "${it.memberCount} 人 · 进入群聊")) }
    files.forEach { add(DiscoveryMatch(MatchKind.FILE, it.id, it.displayName, "版本 ${it.currentVersion} · 查看详情")) }
}.filter { it.id.isNotBlank() }.distinctBy { it.kind to it.id }

internal class DiscoveryNavigation(
    private val state: MutableStateFlow<MainUiState>,
    private val contacts: suspend (String) -> List<DirectoryMember>,
    private val groups: suspend () -> List<GroupConversation>,
    private val showContact: (String, List<DirectoryMember>, DirectoryMember) -> Unit,
    private val showGroup: (GroupConversation) -> Unit,
    private val showFile: (String) -> Unit,
    private val failure: (Throwable) -> Unit,
) {
    suspend fun open(snapshot: UnifiedSearchResults, match: DiscoveryMatch) {
        val before = state.value
        val account = before.session ?: return
        val query = before.messageDiscoveryQuery.trim()
        fun current() = with(state.value) {
            session === account && messageDiscoveryOpen && !messageDiscoverySearching &&
                messageDiscoveryView == MessageDiscoveryView.SEARCH && messageDiscoveryConversationId == null &&
                messageDiscoveryQuery.trim() == query && query.length >= 2 && unifiedSearchResults === snapshot &&
                timelineVisit == before.timelineVisit && selectedChat?.id == before.selectedChat?.id
        }
        fun allowed(): Boolean {
            if (!current()) return false
            val now = state.value
            if (now.messageSending || now.mediaSending || now.voiceRecording || now.voiceDraft != null ||
                now.voiceSending || now.directoryActionPending) {
                state.value = now.copy(error = "请先完成当前操作或处理语音草稿")
                return false
            }
            return true
        }
        if (!allowed() || match !in snapshot.matches(account.userId)) return
        try {
            when (match.kind) {
                MatchKind.CONTACT -> {
                    val list = contacts(query)
                    currentCoroutineContext().ensureActive()
                    if (!allowed()) return
                    val member = list.singleOrNull { it.id == match.id && it.canContact(account.userId) }
                        ?: error("联系人当前不可见")
                    showContact(query, list, member)
                }
                MatchKind.GROUP -> {
                    val visible = groups()
                    currentCoroutineContext().ensureActive()
                    if (!allowed()) return
                    val group = visible.singleOrNull { it.id == match.id }
                        ?: error("群聊当前不可见")
                    val local = state.value.groups.singleOrNull { it.id == group.id }
                        ?: error("请刷新群聊列表")
                    showGroup(group.copy(draft = local.draft))
                }
                MatchKind.FILE -> showFile(match.id)
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (current()) failure(e)
        }
    }
}
