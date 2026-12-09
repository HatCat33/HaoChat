package com.haochat.mobile.ui

import com.haochat.mobile.model.DirectoryMember
import java.text.Collator
import java.util.Locale

internal data class GroupCandidateSelectionSummary(
    val members: List<DirectoryMember>,
    val visibleNames: List<String>,
    val overflowCount: Int,
) {
    val total: Int get() = members.size
}

internal fun groupCandidateSelectionSummary(
    selected: Collection<DirectoryMember>,
    visibleLimit: Int = 3,
): GroupCandidateSelectionSummary {
    require(visibleLimit > 0)
    val names = Collator.getInstance(Locale.SIMPLIFIED_CHINESE)
    val normalized = selected
        .distinctBy { it.id }
        .sortedWith { left, right ->
            val displayOrder = names.compare(left.displayName, right.displayName)
            if (displayOrder != 0) displayOrder else left.username.compareTo(right.username, ignoreCase = true)
        }
    return GroupCandidateSelectionSummary(
        members = normalized,
        visibleNames = normalized.take(visibleLimit).map { it.displayName },
        overflowCount = (normalized.size - visibleLimit).coerceAtLeast(0),
    )
}

internal fun groupCandidateSelectionHeadline(summary: GroupCandidateSelectionSummary): String = when {
    summary.total == 0 -> "尚未选择同事"
    summary.overflowCount > 0 ->
        "已选择 ${summary.total} 人：${summary.visibleNames.joinToString("、")} 等 ${summary.overflowCount} 人"
    else -> "已选择 ${summary.total} 人：${summary.visibleNames.joinToString("、")}"
}

internal fun groupCandidateConfirmationText(
    groupName: String?,
    selected: Collection<DirectoryMember>,
    inviting: Boolean,
): String {
    val summary = groupCandidateSelectionSummary(selected, visibleLimit = 5)
    val names = summary.visibleNames.joinToString("、") +
        if (summary.overflowCount > 0) " 等 ${summary.overflowCount} 人" else ""
    return if (inviting) {
        val target = groupName?.trim()?.takeIf(String::isNotEmpty)?.let { "“$it”" } ?: "当前群聊"
        "将邀请 $names 共 ${summary.total} 人加入$target。服务端会再次校验群管理权限和成员资格。"
    } else {
        "将创建“${groupName?.trim().orEmpty()}”，首批邀请 $names 共 ${summary.total} 人。"
    }
}
