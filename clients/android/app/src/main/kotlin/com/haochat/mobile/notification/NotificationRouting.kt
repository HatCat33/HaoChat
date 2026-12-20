package com.haochat.mobile.notification

import com.haochat.mobile.messaging.MessageHistory
import com.haochat.mobile.model.AppNotification
import com.haochat.mobile.model.GroupConversation
import java.util.UUID

private fun isCanonicalId(id: String): Boolean = runCatching {
    UUID.fromString(id).toString().equals(id, ignoreCase = true)
}.getOrDefault(false)

internal fun AppNotification.isGroupMention() = resourceType == "MESSAGE" &&
    (type == "GROUP_MENTION" || type == "GROUP_MENTION_ALL")

internal fun AppNotification.historyTarget(groups: List<GroupConversation>): MessageHistory? {
    val id = groupId ?: return null
    if (!isGroupMention() || !isCanonicalId(id) || !isCanonicalId(resourceId)) return null
    val title = groups.firstOrNull { it.id == id }?.title ?: "群消息"
    return MessageHistory(id, true, resourceId, title)
}

/** Do not retain superseded bodies while waiting for an online membership check. */
internal fun List<AppNotification>.invalidateMentions(chatId: String?, membershipChanged: Boolean): List<AppNotification> =
    map { item ->
        if (item.isGroupMention() && (chatId == null || item.groupId == null || item.groupId == chatId)) {
            item.copy(bodyPreview = null, groupId = if (membershipChanged) null else item.groupId)
        } else item
    }
