package com.haochat.mobile.ui

import com.haochat.mobile.model.AttendanceToday
import com.haochat.mobile.model.AttendanceResultSummary
import com.haochat.mobile.model.AttendanceDailyResult
import com.haochat.mobile.model.LeaveRequestSummary
import com.haochat.mobile.model.AttendanceCorrectionRequest
import java.time.Instant
import org.junit.Test
import kotlin.test.assertEquals

class AttendancePresentationTest {
    private fun today(
        nonWorking: Boolean = false,
        calendarName: String? = null,
        shiftName: String? = "标准班",
    ) = AttendanceToday(
        "2026-12-05", calendarName, null, nonWorking, null, "研发考勤组", shiftName,
        "09:00:00", "18:00:00", emptyList(),
    )

    @Test
    fun `workbench and day labels explain schedule state`() {
        assertEquals("今日安排与假期", attendanceWorkbenchSubtitle(null))
        assertEquals("标准班", attendanceWorkbenchSubtitle(today()))
        assertEquals("法定假日", attendanceWorkbenchSubtitle(today(true, "法定假日")))
        assertEquals("待打卡", attendanceDayLabel(today()))
        assertEquals("休息日", attendanceDayLabel(today(true)))
    }

    @Test
    fun `attendance quick actions keep one clear primary operation`() {
        val actions = attendanceQuickActionSpecs()
        assertEquals(listOf("LEAVE", "CORRECTION", "CLOCK"), actions.map { it.code })
        assertEquals(listOf("请假", "补卡/申诉", "打卡"), actions.map { it.label })
        assertEquals(listOf("CLOCK"), actions.filter { it.primary }.map { it.code })
    }

    @Test
    fun `month navigation only moves forward from history and compact summary stays factual`() {
        assertEquals(true, attendanceCanMoveToNextMonth("2026-11", java.time.YearMonth.of(2026, 12)))
        assertEquals(false, attendanceCanMoveToNextMonth("2026-12", java.time.YearMonth.of(2026, 12)))
        assertEquals(false, attendanceCanMoveToNextMonth("invalid", java.time.YearMonth.of(2026, 12)))
        assertEquals("月度结果由服务端生成，未返回不等于异常", attendanceMonthCompactSummary(null))
    }

    @Test
    fun `location request strategy keeps legacy support bounded below api 30`() {
        assertEquals(LocationRequestStrategy.LEGACY_SINGLE_UPDATE, locationRequestStrategy(26))
        assertEquals(LocationRequestStrategy.LEGACY_SINGLE_UPDATE, locationRequestStrategy(29))
        assertEquals(LocationRequestStrategy.CURRENT_LOCATION, locationRequestStrategy(30))
        assertEquals(LocationRequestStrategy.CURRENT_LOCATION, locationRequestStrategy(35))
    }

    @Test
    fun `schedule label keeps group shift and time hierarchy`() {
        assertEquals("研发考勤组 · 标准班 · 09:00:00–18:00:00", attendanceScheduleLabel(today()))
        assertEquals("法定假日", attendanceScheduleLabel(today(true, "法定假日")))
        assertEquals("未找到生效的考勤组或班次", attendanceScheduleLabel(today(shiftName = null)))
    }

    @Test
    fun `minutes and unknown audit values remain deterministic`() {
        assertEquals("1天2小时30分钟", formatAttendanceMinutes(630))
        assertEquals("-1小时", formatAttendanceMinutes(-60))
        assertEquals("0分钟", formatAttendanceMinutes(0))
        assertEquals("上班", attendanceClockTypeLabel("IN"))
        assertEquals("FIELD", attendanceClockTypeLabel("FIELD"))
        assertEquals("审批中", attendanceRequestStatusLabel("PENDING"))
        assertEquals("ESCALATED", attendanceRequestStatusLabel("ESCALATED"))
        assertEquals("补卡申请", attendanceCorrectionTypeLabel("CLOCK_CORRECTION"))
        assertEquals("考勤申诉", attendanceCorrectionTypeLabel("APPEAL"))
        assertEquals("缺上班卡", attendanceStatusLabel("MISSING_IN"))
        assertEquals("休息日", attendanceStatusLabel("NON_WORKING"))
        assertEquals("CUSTOM", attendanceStatusLabel("CUSTOM"))
        assertEquals("按小时", attendanceDurationUnitLabel("HOUR"))
        assertEquals(9, attendanceTargetStatuses().size)
    }

    @Test
    fun `monthly summary keeps normal abnormal leave and rest visible`() {
        val summary = AttendanceResultSummary(
            "2026-12-01", "2026-12-06", 6, 5, 3, 1, 1, 1, 0, 1,
        )
        assertEquals(
            "出勤 5 天 · 正常 3 天 · 异常 1 天 · 请假 1 天 · 休息 1 天",
            attendanceSummaryLabel(summary),
        )
    }

    @Test
    fun `identity labels preserve unknown server values`() {
        assertEquals("企业管理员", identityRoleLabel("TENANT_ADMIN"))
        assertEquals("企业成员", identityRoleLabel("MEMBER"))
        assertEquals("AUDITOR", identityRoleLabel("AUDITOR"))
        assertEquals("正常", identityStatusLabel("ACTIVE"))
        assertEquals("SUSPENDED", identityStatusLabel("SUSPENDED"))
    }

    @Test
    fun `attendance month label is localized and invalid values remain visible`() {
        assertEquals("2026年12月", attendanceMonthLabel("2026-12"))
        assertEquals("invalid", attendanceMonthLabel("invalid"))
    }

    @Test
    fun `attendance status groups keep unknown server statuses visible as abnormal`() {
        fun result(date: String, status: String) = AttendanceDailyResult(date, status, status, null, 0, false)
        val results = listOf(
            result("2026-12-01", "NORMAL"), result("2026-12-02", "LATE"),
            result("2026-12-03", "LEAVE"), result("2026-12-04", "NON_WORKING"),
            result("2026-12-05", "CUSTOM_RISK"),
        )
        assertEquals(listOf("2026-12-01"), filterAttendanceResults(results, "NORMAL").map { it.date })
        assertEquals(listOf("2026-12-02", "2026-12-05"),
            filterAttendanceResults(results, "ABNORMAL").map { it.date })
        assertEquals(listOf("2026-12-04"), filterAttendanceResults(results, "REST").map { it.date })
        assertEquals("NORMAL", attendanceStatusGroup("NORMAL"))
        assertEquals("LEAVE", attendanceStatusGroup("LEAVE"))
        assertEquals("REST", attendanceStatusGroup("UNASSIGNED"))
        assertEquals("ABNORMAL", attendanceStatusGroup("CUSTOM_RISK"))
    }

    @Test
    fun `month calendar aligns monday first and only uses server results from selected month`() {
        val results = listOf(
            AttendanceDailyResult("2026-12-01", "NORMAL", "正常", "标准班", 2, false),
            AttendanceDailyResult("2026-12-06", "LATE", "迟到", "标准班", 2, true),
            AttendanceDailyResult("2027-01-01", "LEAVE", "请假", null, 0, false),
        )

        val days = attendanceCalendarDays("2026-12", results)

        assertEquals(35, days.size)
        assertEquals(30, days.first().dayOfMonth)
        assertEquals("2026-11-30", days.first().date)
        assertEquals(false, days.first().inSelectedMonth)
        assertEquals(1, days[1].dayOfMonth)
        assertEquals(true, days[1].inSelectedMonth)
        assertEquals("NORMAL", days[1].statusCode)
        assertEquals(6, days[6].dayOfMonth)
        assertEquals(true, days[6].corrected)
        assertEquals("2027-01-03", days.last().date)
        assertEquals(false, days.last().inSelectedMonth)
        assertEquals(emptyList(), attendanceCalendarDays("invalid", results))
    }

    @Test
    fun `selected attendance day title is localized and invalid input remains visible`() {
        assertEquals("12月6日 · 周日", attendanceSelectedDayTitle("2026-12-06"))
        assertEquals("invalid", attendanceSelectedDayTitle("invalid"))
    }

    @Test
    fun `application history filters exact status without dropping unknown from all`() {
        val leave = LeaveRequestSummary("l1", "年假", "2026-12-01", "2026-12-01", 480,
            "安排", "APPROVED", "2026-12-01T00:00:00Z", "approval-l1")
        val correction = AttendanceCorrectionRequest("c1", "2026-12-01", "APPEAL", "LATE", "NORMAL",
            "申诉", "PENDING", "2026-12-01T00:00:00Z", "approval-c1")
        assertEquals(listOf("l1"), filterLeaveRequests(listOf(leave), "APPROVED").map { it.id })
        assertEquals(emptyList(), filterLeaveRequests(listOf(leave), "PENDING"))
        assertEquals(listOf("c1"), filterCorrectionRequests(listOf(correction), "PENDING").map { it.id })
    }

    @Test
    fun `only unresolved abnormal results offer correction shortcut`() {
        fun result(status: String, corrected: Boolean = false) = AttendanceDailyResult(
            "2026-12-05", status, status, null, 0, corrected,
        )
        assertEquals(true, canRequestAttendanceCorrection(result("LATE")))
        assertEquals(true, canRequestAttendanceCorrection(result("CUSTOM_RISK")))
        assertEquals(false, canRequestAttendanceCorrection(result("NORMAL")))
        assertEquals(false, canRequestAttendanceCorrection(result("LEAVE")))
        assertEquals(false, canRequestAttendanceCorrection(result("LATE", corrected = true)))
    }

    @Test
    fun `session expiry label never exposes tokens and handles expiry boundaries`() {
        val now = Instant.parse("2026-12-06T00:00:00Z")
        assertEquals("刷新会话已到期，请重新登录", sessionExpiryLabel("2026-12-05T00:00:00Z", now))
        assertEquals("将在 12 小时内到期", sessionExpiryLabel("2026-12-06T12:30:00Z", now))
        assertEquals(true, sessionExpiryLabel("2026-12-08T00:00:00Z", now).startsWith("有效至 "))
        assertEquals("有效期由服务端管理", sessionExpiryLabel("invalid", now))
    }

    @Test
    fun `collapsed calendar preserves selected day or month summary context`() {
        val summary = AttendanceResultSummary(
            "2026-12-01", "2026-12-31", 31, 22, 18, 2, 2, 4, 5, 0,
        )
        val selected = AttendanceDailyResult("2026-12-06", "LATE", "迟到", "标准班", 2, false)

        assertEquals(
            "12月6日 · 周日 · 迟到",
            attendanceCalendarCollapseSummary(summary, "2026-12-06", selected),
        )
        assertEquals(
            "正常 18 · 异常 2 · 请假 2 · 休息 4",
            attendanceCalendarCollapseSummary(summary, null, null),
        )
        assertEquals(
            "12月6日 · 周日 · 服务端暂无结果",
            attendanceCalendarCollapseSummary(null, "2026-12-06", null),
        )
    }
}
