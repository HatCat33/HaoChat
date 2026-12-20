package com.haochat.mobile.ui

import com.haochat.mobile.model.DirectoryMember

internal fun filterApprovalCandidates(
    directory: List<DirectoryMember>,
    query: String,
): List<DirectoryMember> {
    val value = query.trim()
    return directory.asSequence()
        .filter { it.status == "ACTIVE" }
        .filter { value.isEmpty() || it.displayName.contains(value, true) || it.username.contains(value, true) }
        .sortedBy { it.displayName }
        .toList()
}

internal fun selectedApprovalCandidate(visible: List<DirectoryMember>, id: String?): DirectoryMember? =
    visible.singleOrNull { it.id == id && it.status == "ACTIVE" }
