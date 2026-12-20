package com.haochat.mobile.group

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

internal enum class PollResultRule(val label: String, val explanation: String) {
    ALWAYS("始终可见", "所有群成员都能查看选项票数。"),
    AFTER_VOTE("投票后可见", "本人投票后可查看；结束后所有群成员可见。"),
    AFTER_CLOSE("结束后可见", "提前关闭或截止后才可查看选项票数。"),
}

internal fun pollDeadlineProblem(deadline: Instant, now: Instant = Instant.now()): String? =
    groupDeadlineProblem(deadline, now, 90)

internal fun localPollDeadline(date: LocalDate, time: LocalTime, zone: ZoneId): Instant? {
    val local = date.atTime(time)
    val offset = zone.rules.getValidOffsets(local).firstOrNull() ?: return null
    return local.toInstant(offset)
}

internal data class PollDraft(
    val title: String,
    val description: String,
    val multiple: Boolean,
    val maxChoices: Int,
    val anonymous: Boolean,
    val closesAt: Instant,
    val options: List<String>,
    val resultRule: PollResultRule,
)
