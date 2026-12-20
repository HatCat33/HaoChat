package com.haochat.mobile

import com.haochat.mobile.model.GroupAnnouncement
import com.haochat.mobile.model.GroupConversation
import com.haochat.mobile.network.AnnouncementBatch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

data class AnnouncementKey(val groupId: String, val announcementId: String)

internal val GroupAnnouncement.key get() = AnnouncementKey(groupId, id)

internal class AnnouncementController(
    private val state: MutableStateFlow<MainUiState>,
    private val scope: CoroutineScope,
    private val fetch: suspend (List<GroupConversation>) -> AnnouncementBatch,
    private val acknowledge: suspend (String, String, String) -> GroupAnnouncement,
    private val failure: (Throwable) -> Unit,
) {
    private var epoch = 0L
    private var job: Job? = null

    fun reset() {
        epoch++
        job?.cancel()
        job = null
    }

    fun homeGuard(): () -> Boolean {
        val account = state.value.session
        val token = epoch
        val eligible = !state.value.announcementsOpen
        return { eligible && state.value.session === account && epoch == token && !state.value.announcementsOpen }
    }

    fun open(target: AnnouncementKey? = null) {
        if (state.value.session == null || state.value.announcementsOpen) return
        state.value = state.value.copy(announcementsOpen = true, announcementTarget = target)
        refresh()
    }

    fun showAll() {
        state.value = state.value.copy(announcementTarget = null)
    }

    fun close() {
        reset()
        state.value = state.value.copy(announcementsOpen = false, announcementTarget = null,
            announcementLoading = false, announcementSending = null, announcementIssue = null)
    }

    fun refresh() {
        val previous = state.value
        val account = previous.session ?: return
        if (!previous.announcementsOpen || previous.announcementSending != null) return
        reset()
        val token = epoch
        state.value = previous.copy(announcementLoading = true, announcementIssue = null, announcements = emptyList())
        fun current() = epoch == token && state.value.session === account && state.value.announcementsOpen
        job = scope.launch {
            try {
                if (!current()) return@launch
                val batch = fetch(previous.groups)
                if (!current()) return@launch
                val now = state.value
                val visibleGroups = now.groups.map { it.id }.toSet()
                val rows = batch.items.filter { it.groupId in visibleGroups }.distinctBy { it.groupId }
                val target = now.announcementTarget
                val missing = target != null && rows.none { it.key == target }
                state.value = now.copy(announcements = rows, announcementLoading = false,
                    announcementTarget = target.takeUnless { missing },
                    announcementIssue = when {
                        missing -> "指定公告已更新或暂不可见，已返回全部公告"
                        batch.failed > 0 -> "${batch.failed} 个群的公告暂时无法加载"
                        else -> null
                    })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (current()) {
                    state.value = state.value.copy(announcementLoading = false, announcementIssue = "公告加载失败")
                    failure(e)
                }
            }
        }
    }

    fun confirm(item: GroupAnnouncement) {
        val now = state.value
        val account = now.session ?: return
        if (!now.announcementsOpen || now.announcementLoading || now.announcementSending != null ||
            item.confirmedByMe || item !in now.announcements || now.groups.none { it.id == item.groupId } ||
            (now.announcementTarget != null && now.announcementTarget != item.key)) return
        val token = ++epoch
        state.value = now.copy(announcementSending = item.key)
        fun current() = epoch == token && state.value.session === account && state.value.announcementsOpen
        job = scope.launch {
            try {
                if (!current()) return@launch
                val result = acknowledge(item.groupId, item.groupName, item.id)
                if (!current()) return@launch
                check(result.key == item.key && result.confirmedByMe) { "公告确认结果不一致，请刷新" }
                val updated = state.value
                if (updated.groups.any { it.id == item.groupId }) {
                    state.value = updated.copy(announcements = updated.announcements.map {
                        if (it == item) result else it
                    })
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (current()) failure(e)
            } finally {
                if (current()) state.value = state.value.copy(announcementSending = null)
            }
        }
    }
}
