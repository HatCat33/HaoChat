package com.haochat.mobile.group

import com.haochat.mobile.model.GroupCheckIn
import com.haochat.mobile.model.GroupCheckInMakeupRequest
import com.haochat.mobile.model.GroupCheckInRecord
import java.time.Duration
import java.time.Instant

internal data class CheckInDraft(
    val title: String = "",
    val purpose: String = "仅用于核验本次群签到是否在指定范围内",
    val radius: String = "200",
    val immediate: Boolean = true,
    val startsAt: Instant = Instant.now().plus(Duration.ofHours(1)),
    val endsAt: Instant = Instant.now().plus(Duration.ofHours(8)),
) {
    fun effectiveStart(now: Instant = Instant.now()): Instant = if (immediate) now else startsAt
    fun problem(now: Instant = Instant.now()): String? = when {
        title.isBlank() || title.trim().length > 200 -> "请填写 1–200 字的签到标题。"
        purpose.isBlank() || purpose.trim().length > 500 -> "请填写 1–500 字的定位用途。"
        (radius.toIntOrNull() ?: 0) !in 20..5000 -> "签到范围需为 20–5000 米。"
        !immediate && startsAt.isBefore(now) -> "计划开始时间已过去，请重新选择。"
        !endsAt.isAfter(effectiveStart(now)) -> "结束时间必须晚于开始时间。"
        else -> groupDeadlineProblem(endsAt, now, 30)
    }
}

internal fun GroupCheckIn.canRequestMakeup(now: Instant = Instant.now()): Boolean {
    val end = runCatching { Instant.parse(endsAt) }.getOrNull() ?: return false
    return !signedByMe && myMakeupStatus != "PENDING" && status in setOf("OPEN", "CLOSED", "EXPIRED") && !now.isBefore(end)
}

internal fun visibleCheckInRecords(checkIn: GroupCheckIn, query: String): List<GroupCheckInRecord> =
    if (!checkIn.canManage) emptyList() else checkIn.records
        .filter { query.isBlank() || it.displayName.contains(query.trim(), ignoreCase = true) }
        .sortedByDescending { runCatching { Instant.parse(it.signedAt) }.getOrDefault(Instant.EPOCH) }

internal fun visibleMakeupRequests(checkIn: GroupCheckIn, query: String, status: String): List<GroupCheckInMakeupRequest> =
    if (!checkIn.canManage) emptyList() else checkIn.makeupRequests
        .filter { (query.isBlank() || it.requesterDisplayName.contains(query.trim(), ignoreCase = true)) &&
            (status == "ALL" || it.status == status) }
        .sortedByDescending { runCatching { Instant.parse(it.createdAt) }.getOrDefault(Instant.EPOCH) }

internal fun canDecideMakeup(checkIn: GroupCheckIn?, requestId: String): Boolean =
    checkIn?.canManage == true && checkIn.makeupRequests.any { it.id == requestId && it.status == "PENDING" }

internal fun checkInMethodLabel(method: String?): String = when (method) {
    "LOCATION" -> "定位签到"
    "MAKEUP" -> "审批补签"
    else -> "其他签到方式"
}
