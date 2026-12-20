package com.haochat.mobile.group

import java.time.Duration
import java.time.Instant

internal fun groupDeadlineProblem(deadline: Instant, now: Instant = Instant.now(), maxDays: Long = 90): String? = when {
    !deadline.isAfter(now.plusSeconds(60)) -> "截止时间至少要晚于当前时间 1 分钟。"
    deadline.isAfter(now.plus(Duration.ofDays(maxDays))) -> "截止时间不能超过 $maxDays 天。"
    else -> null
}
