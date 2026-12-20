package com.haochat.mobile.group

import com.haochat.mobile.model.ApiException
import com.haochat.mobile.model.Session
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class GroupTaskLink(val id: String, val title: String, val endsAt: String)
data class GroupTaskSummary(val activeCount: Int, val pendingForMeCount: Int, val latest: GroupTaskLink?)
data class GroupWorkspaceSummary(val groupId: String, val polls: GroupTaskSummary,
    val checkIns: GroupTaskSummary, val collections: GroupTaskSummary)

internal data class GroupSummaryContext(val account: Session, val groupId: String)
internal data class GroupSummaryState(
    val groupId: String? = null,
    val loading: Boolean = false,
    val summary: GroupWorkspaceSummary? = null,
    val error: String? = null,
)

/** A chat visit reads only the minimal projection, never full rosters or submitted materials. */
internal class GroupSummaryController(
    private val scope: CoroutineScope,
    private val context: () -> GroupSummaryContext?,
    private val load: suspend (String) -> GroupWorkspaceSummary,
    private val expired: (Throwable) -> Unit,
) {
    private val mutable = MutableStateFlow(GroupSummaryState())
    val state: StateFlow<GroupSummaryState> = mutable
    private var generation = 0L
    private var reader: Job? = null
    private var owner: GroupSummaryContext? = null

    fun close() {
        generation++
        reader?.cancel()
        reader = null
        owner = null
        mutable.value = GroupSummaryState()
    }

    /** Accept only the exact displayed response, including across a same-account re-login. */
    fun resolve(displayed: GroupSummaryState, task: GroupTaskShortcut, now: java.time.Instant): Boolean {
        val current = context() ?: return false
        return displayed === mutable.value && owner?.account === current.account &&
            current.groupId == displayed.groupId && displayed.summary?.shortcut(now) == task
    }

    fun refresh() {
        val start = context() ?: return close()
        if (mutable.value.loading && owner?.account === start.account && owner?.groupId == start.groupId) return
        close()
        owner = start
        val epoch = generation
        fun active(): Boolean {
            val current = context()
            return epoch == generation && current != null && current.account === start.account && current.groupId == start.groupId
        }
        mutable.value = GroupSummaryState(groupId = start.groupId, loading = true)
        reader = scope.launch {
            try {
                val summary = load(start.groupId)
                if (!active()) return@launch
                check(summary.groupId == start.groupId) { "Mismatched group summary" }
                mutable.value = GroupSummaryState(groupId = start.groupId, summary = summary)
            } catch (failure: Exception) {
                if (active()) {
                    mutable.value = GroupSummaryState(groupId = start.groupId, error = if (failure is CancellationException)
                        "摘要读取已中断，可刷新后继续。" else "协作摘要暂不可用，可刷新或从群详情进入。")
                    if (failure is ApiException && failure.status == 401) expired(failure)
                }
                if (failure is CancellationException) throw failure
            }
        }
    }
}
