package com.haochat.mobile.group

import java.time.Instant

internal enum class GroupMuteState { NONE, ACTIVE, EXPIRED, UNKNOWN }

internal fun groupMuteState(until: String?, now: Instant = Instant.now()): GroupMuteState {
    if (until == null) return GroupMuteState.NONE
    val end = runCatching { Instant.parse(until) }.getOrNull() ?: return GroupMuteState.UNKNOWN
    return if (end.isAfter(now)) GroupMuteState.ACTIVE else GroupMuteState.EXPIRED
}

internal fun canManageMember(actorRole: String?, targetRole: String, isSelf: Boolean): Boolean =
    !isSelf && targetRole in setOf("ADMIN", "MEMBER") &&
        (actorRole == "OWNER" || actorRole == "ADMIN" && targetRole == "MEMBER")
