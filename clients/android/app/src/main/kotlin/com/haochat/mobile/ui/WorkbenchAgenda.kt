package com.haochat.mobile.ui

import com.haochat.mobile.key
import com.haochat.mobile.model.ApprovalTask
import com.haochat.mobile.model.GroupAnnouncement
import java.time.Instant

internal data class WorkbenchAgenda(
    val taskCount: Int,
    val announcementCount: Int,
    val tasks: List<ApprovalTask>,
    val bulletins: List<GroupAnnouncement>,
) {
    val count get() = taskCount + announcementCount
}

internal fun workbenchAgenda(
    tasks: List<ApprovalTask>, announcements: List<GroupAnnouncement>, groupIds: Set<String>,
): WorkbenchAgenda {
    val open = tasks.filter { it.status == "PENDING" }.distinctBy { it.id }
        .sortedBy { parseEventInstant(it.createdAt) ?: Instant.MAX }
    val pending = announcements.filter { !it.confirmedByMe && it.groupId in groupIds }.distinctBy { it.key }
        .sortedByDescending { parseEventInstant(it.publishedAt) ?: Instant.MIN }
    return WorkbenchAgenda(open.size, pending.size, open.take(3), pending.take(3))
}

internal fun agendaTitle(count: Int, loaded: Boolean, loading: Boolean, partial: Boolean): String = when {
    loading -> "正在更新今日工作"
    partial -> if (count > 0) "已加载 $count 项待办" else "部分工作暂不可用"
    !loaded -> "今日工作"
    count > 0 -> "$count 项待处理"
    else -> "当前没有待处理事项"
}
