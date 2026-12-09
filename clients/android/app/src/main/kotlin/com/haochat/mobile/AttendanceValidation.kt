package com.haochat.mobile

import java.time.LocalDate

internal fun validateLeaveApplication(
    startDate: String,
    endDate: String,
    durationUnit: String,
    requestedMinutes: Int?,
    reason: String,
): String? {
    val start = runCatching { LocalDate.parse(startDate) }.getOrNull() ?: return "请输入有效的开始日期"
    val end = runCatching { LocalDate.parse(endDate) }.getOrNull() ?: return "请输入有效的结束日期"
    if (end.isBefore(start)) return "结束日期不能早于开始日期"
    if (end.toEpochDay() - start.toEpochDay() > 30) return "请假跨度不能超过 31 天"
    if (durationUnit !in setOf("DAY", "HALF_DAY", "HOUR")) return "请选择有效的请假单位"
    if (durationUnit != "DAY" && start != end) return "半天或小时请假必须是同一天"
    if (durationUnit == "HOUR" && (requestedMinutes == null || requestedMinutes <= 0)) return "请填写有效的请假分钟数"
    if (reason.trim().isEmpty()) return "请填写请假事由"
    return null
}

internal fun validateAttendanceCorrection(date: String, reason: String): String? {
    runCatching { LocalDate.parse(date) }.getOrNull() ?: return "请输入有效的申请日期"
    if (reason.trim().isEmpty()) return "请填写补卡或申诉原因"
    return null
}
