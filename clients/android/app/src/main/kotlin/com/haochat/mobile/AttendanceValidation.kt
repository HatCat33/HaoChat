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

internal fun leaveRequestProblem(
    type: com.haochat.mobile.model.LeaveType?,
    start: String,
    end: String,
    unit: String,
    minutes: Int?,
    reason: String,
): String? {
    if (type == null || type.status != "ACTIVE") return "请选择可用的假期类型"
    if (type.proofRequired) return "该假期需要证明，请通过支持证明附件的入口办理"
    validateLeaveApplication(start, end, unit, minutes, reason)?.let { return it }
    if (unit == "HOUR" && (type.minimumUnitMinutes <= 0 || minutes == null ||
            minutes > 1440 || minutes % type.minimumUnitMinutes != 0)) {
        return "请按最小单位 ${type.minimumUnitMinutes} 分钟填写，且不能超过一天"
    }
    return null
}

internal class FieldLocationRequest {
    private var sequence = 0L
    private var active: Long? = null

    fun begin(method: String, consent: Boolean): Long? {
        if (method != "FIELD" || !consent || active != null) return null
        return (++sequence).also { active = it }
    }

    fun cancel() { active = null }

    fun current(ticket: Long, method: String, consent: Boolean) =
        ticket == active && method == "FIELD" && consent
}
