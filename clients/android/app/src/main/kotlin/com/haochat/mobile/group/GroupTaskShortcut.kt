package com.haochat.mobile.group

import java.time.Instant

/** Only the server-selected task for each category may be offered here. */
internal data class GroupTaskShortcut(
    val kind: GroupWorkspaceKind,
    val link: GroupTaskLink,
    val pending: Boolean,
    val deadline: Instant,
)

internal fun GroupWorkspaceSummary.shortcut(now: Instant): GroupTaskShortcut? =
    listOf(GroupWorkspaceKind.POLL to polls, GroupWorkspaceKind.CHECK_IN to checkIns,
        GroupWorkspaceKind.COLLECTION to collections).mapNotNull { (kind, summary) ->
        val link = summary.latest ?: return@mapNotNull null
        if (summary.activeCount <= 0 || summary.pendingForMeCount !in 0..summary.activeCount ||
            link.id.isBlank() || link.title.isBlank()) return@mapNotNull null
        val end = runCatching { Instant.parse(link.endsAt) }.getOrNull() ?: return@mapNotNull null
        if (!end.isAfter(now)) return@mapNotNull null
        GroupTaskShortcut(kind, link, summary.pendingForMeCount > 0, end)
    }.minWithOrNull(compareByDescending<GroupTaskShortcut> { it.pending }.thenBy { it.deadline })

internal enum class GroupTaskFocus { LIST, FOUND, UNAVAILABLE }

/** Never substitute an adjacent task or match a title when an old link no longer resolves. */
internal fun taskFocus(target: String?, items: List<GroupTaskView>): GroupTaskFocus = when {
    target == null -> GroupTaskFocus.LIST
    target.isNotBlank() && items.singleOrNull { it.id == target } != null -> GroupTaskFocus.FOUND
    else -> GroupTaskFocus.UNAVAILABLE
}
