package com.haochat.mobile.ui

import com.haochat.mobile.model.GroupMember

internal fun filterMentionMembers(
    members: List<GroupMember>,
    currentUserId: String?,
    query: String,
): List<GroupMember> {
    val value = query.trim()
    return members.asSequence()
        .filter { it.userId != currentUserId }
        .filter {
            value.isEmpty() || it.displayName.contains(value, ignoreCase = true) ||
                it.username.contains(value, ignoreCase = true)
        }
        .sortedWith(compareBy<GroupMember>({ mentionRoleOrder(it.role) }, { it.displayName }))
        .toList()
}

internal fun mentionSummary(members: List<GroupMember>, selected: Set<String>): String =
    members.filter { it.userId in selected }.joinToString("、") { it.displayName }

private fun mentionRoleOrder(role: String): Int = when (role) {
    "OWNER" -> 0
    "ADMIN" -> 1
    else -> 2
}
