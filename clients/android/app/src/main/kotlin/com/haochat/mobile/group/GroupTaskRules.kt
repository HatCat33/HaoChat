package com.haochat.mobile.group

import com.haochat.mobile.model.CollectionTask
import com.haochat.mobile.model.GroupCheckIn
import com.haochat.mobile.model.GroupPoll
import java.time.Instant

internal enum class GroupTaskPhase(val label: String) {
    ACTIVE("进行中"), UPCOMING("未开始"), FINISHED("已截止"), CLOSED("已关闭"),
    REFRESH_REQUIRED("请刷新核对"), UNKNOWN("状态待核对"),
}

internal enum class GroupTaskFilter(val label: String) {
    ALL("全部"), MINE("待我处理"), ACTIVE("进行中"), UPCOMING("未开始"), FINISHED("已结束"),
}

/** A local presentation guard, never a replacement for server authorization or server time. */
internal data class GroupTaskView(
    val id: String,
    val title: String,
    val description: String,
    val phase: GroupTaskPhase,
    val needsMyAction: Boolean,
) {
    fun matches(filter: GroupTaskFilter, query: String): Boolean {
        val term = query.trim()
        if (term.isNotEmpty() && !title.contains(term, ignoreCase = true) && !description.contains(term, ignoreCase = true)) return false
        return when (filter) {
            GroupTaskFilter.ALL -> true
            GroupTaskFilter.MINE -> needsMyAction
            GroupTaskFilter.ACTIVE -> phase == GroupTaskPhase.ACTIVE
            GroupTaskFilter.UPCOMING -> phase == GroupTaskPhase.UPCOMING
            GroupTaskFilter.FINISHED -> phase in setOf(GroupTaskPhase.FINISHED, GroupTaskPhase.CLOSED)
        }
    }
}

private fun taskPhase(status: String, endText: String, now: Instant, startText: String? = null): GroupTaskPhase {
    if (status == "CLOSED") return GroupTaskPhase.CLOSED
    if (status == "EXPIRED") return GroupTaskPhase.FINISHED
    if (status != "OPEN" && !(status == "PENDING" && startText != null)) return GroupTaskPhase.UNKNOWN
    val end = runCatching { Instant.parse(endText) }.getOrNull() ?: return GroupTaskPhase.UNKNOWN
    val start = startText?.let { runCatching { Instant.parse(it) }.getOrNull() ?: return GroupTaskPhase.UNKNOWN }
    if (start != null && !end.isAfter(start)) return GroupTaskPhase.UNKNOWN
    if (!now.isBefore(end)) return GroupTaskPhase.FINISHED
    if (start != null && now.isBefore(start)) return GroupTaskPhase.UPCOMING
    // A previously pending server projection must be refreshed before accepting location.
    if (status == "PENDING") return GroupTaskPhase.REFRESH_REQUIRED
    return GroupTaskPhase.ACTIVE
}

internal fun GroupPoll.taskView(now: Instant): GroupTaskView {
    val phase = taskPhase(status, closesAt, now)
    return GroupTaskView(id, title, description, phase, phase == GroupTaskPhase.ACTIVE && options.none { it.selectedByMe })
}

internal fun CollectionTask.taskView(now: Instant): GroupTaskView {
    val phase = taskPhase(status, dueAt, now)
    return GroupTaskView(id, title, description, phase, phase == GroupTaskPhase.ACTIVE && mySubmission == null)
}

internal fun GroupCheckIn.taskView(now: Instant): GroupTaskView {
    val phase = taskPhase(status, endsAt, now, startsAt)
    val needsAction = !signedByMe && (phase == GroupTaskPhase.ACTIVE ||
        (phase in setOf(GroupTaskPhase.FINISHED, GroupTaskPhase.CLOSED) && canRequestMakeup(now)))
    return GroupTaskView(id, title, purposeNotice, phase, needsAction)
}
