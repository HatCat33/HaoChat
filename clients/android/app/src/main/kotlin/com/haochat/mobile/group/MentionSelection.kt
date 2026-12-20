package com.haochat.mobile.group

import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.GroupMember

internal data class MentionSelection(
    val people: Set<String> = emptySet(),
    val everyone: Boolean = false,
) {
    fun toggle(id: String): MentionSelection = MentionSelection(if (id in people) people - id else people + id)

    fun toggleAll(): MentionSelection = MentionSelection(everyone = !everyone)

    fun issue(members: List<GroupMember>, self: String?, canMentionAll: Boolean): String? = when {
        everyone && people.isNotEmpty() -> "提醒所有人和指定成员不能同时选择"
        everyone && !canMentionAll -> "当前角色不能提醒所有人，请重新选择"
        people.isEmpty() -> null
        self == null || self in people || !members.mapTo(mutableSetOf()) { it.userId }.containsAll(people) ->
            "部分成员暂不可见，请重新选择或清空提及"
        else -> null
    }
}

internal fun MainUiState.mentionIssue(selection: MentionSelection, id: String, visit: Long): String? {
    if (session == null || timelineVisit != visit || selectedChat?.group != true || selectedChat.id != id) {
        return "当前群聊已变化，请重新选择"
    }
    val group = groups.firstOrNull { it.id == id } ?: return "当前群聊不可用，请刷新"
    return selection.issue(groupMembers, session.userId, group.role == "ADMIN" || group.role == "OWNER")
}

internal fun MainUiState.addMention(member: GroupMember, id: String, visit: Long): MentionSelection? {
    if (!groupInfoOpen || mentionAll || member !in groupMembers) return null
    val next = MentionSelection(mentionedUserIds + member.userId)
    return next.takeIf { mentionIssue(it, id, visit) == null }
}
