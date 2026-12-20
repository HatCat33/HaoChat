package com.haochat.mobile.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.haochat.mobile.ConversationFilter

// Owned by the signed-in composition. Neither query nor row identity goes into saved state.
internal class InboxNavigation {
    val list = LazyListState()
    var query by mutableStateOf("")
    var folded by mutableStateOf(false)
    var reselect by mutableIntStateOf(0)
    var consumed = 0
    var previous: InboxKey? = null
    var displayed: Pair<ConversationFilter, String>? = null
}

internal fun ConversationListItem.belongsTo(filter: ConversationFilter) = when (filter) {
    ConversationFilter.ALL -> true
    ConversationFilter.PINNED -> pinned
    ConversationFilter.UNREAD -> unreadCount > 0
    ConversationFilter.DIRECT -> !group
    ConversationFilter.GROUP -> group
}

internal data class InboxKey(val group: Boolean, val id: String)
internal data class InboxJump(val key: InboxKey?, val index: Int, val expand: Boolean)

internal fun nextInboxJump(
    items: List<ConversationListItem>,
    previous: InboxKey?,
    folded: Boolean,
): InboxJump {
    val start = items.indexOfFirst { previous?.group == it.group && previous.id == it.id }
    for (offset in 1..items.size) {
        val index = (start + offset) % items.size
        val target = items[index]
        if (target.unreadCount <= 0) continue
        // buildConversationList places pins first. Both section labels occupy lazy rows.
        val pins = items.count { it.pinned }
        val row = when {
            pins == 0 -> index
            target.pinned -> index + 1
            folded -> index - pins + 2
            else -> index + 2
        }
        return InboxJump(InboxKey(target.group, target.id), row, folded && target.pinned)
    }
    return InboxJump(null, 0, false)
}

internal fun enterpriseSearchTerm(input: String) = input.trim().takeIf { it.length >= 2 }
