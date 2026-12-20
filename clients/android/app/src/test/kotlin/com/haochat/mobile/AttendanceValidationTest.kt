package com.haochat.mobile

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AttendanceValidationTest {
    private val annual = com.haochat.mobile.model.LeaveType("annual", "A", "年假", 30, false, "ACTIVE")

    @Test fun minimumUnitIsAppliedOnlyToHourlyRequests() {
        fun check(minutes: Int?, unit: String = "HOUR") =
            leaveRequestProblem(annual, "2026-12-19", "2026-12-19", unit, minutes, "事由")
        assertNull(check(60))
        assertNull(check(null, "HALF_DAY"))
        assertNull(check(null, "DAY"))
        for (value in listOf(1, 29, 31, 1450, 1500)) kotlin.test.assertNotNull(check(value))
    }

    @Test fun unavailableTypesAndMissingProofCannotProceed() {
        for (type in listOf(null, annual.copy(status = "INACTIVE"), annual.copy(proofRequired = true),
            annual.copy(minimumUnitMinutes = 0))) {
            kotlin.test.assertNotNull(leaveRequestProblem(type, "2026-12-19", "2026-12-19", "HOUR", 30, "事由"))
        }
    }

    @Test fun locationRequiresActiveConsentAndCannotBeStartedTwice() {
        val requests = FieldLocationRequest()
        assertNull(requests.begin("FIELD", false))
        assertNull(requests.begin("WIFI", true))
        val ticket = requireNotNull(requests.begin("FIELD", true))
        assertNull(requests.begin("FIELD", true))
        kotlin.test.assertTrue(requests.current(ticket, "FIELD", true))
        kotlin.test.assertFalse(requests.current(ticket, "FIELD", false))
        kotlin.test.assertFalse(requests.current(ticket, "WIFI", true))
    }

    @Test fun previousLocationCannotReturnAfterRevocationOrMethodChange() {
        val requests = FieldLocationRequest()
        val previous = requireNotNull(requests.begin("FIELD", true))
        requests.cancel()
        val next = requireNotNull(requests.begin("FIELD", true))
        kotlin.test.assertFalse(requests.current(previous, "FIELD", true))
        kotlin.test.assertTrue(requests.current(next, "FIELD", true))
        requests.cancel()
        kotlin.test.assertFalse(requests.current(next, "FIELD", true))
    }

    @Test
    fun `leave dates units hours and reason are checked before submission`() {
        assertEquals("请输入有效的开始日期", validateLeaveApplication("invalid", "2026-12-08", "DAY", null, "原因"))
        assertEquals("结束日期不能早于开始日期", validateLeaveApplication("2026-12-09", "2026-12-08", "DAY", null, "原因"))
        assertEquals("半天或小时请假必须是同一天", validateLeaveApplication("2026-12-08", "2026-12-09", "HALF_DAY", null, "原因"))
        assertEquals("请填写有效的请假分钟数", validateLeaveApplication("2026-12-08", "2026-12-08", "HOUR", null, "原因"))
        assertEquals("请填写请假事由", validateLeaveApplication("2026-12-08", "2026-12-08", "DAY", null, " "))
        assertNull(validateLeaveApplication("2026-12-08", "2026-12-08", "HOUR", 120, "就医"))
    }

    @Test
    fun `correction date and reason are required while dynamic policy remains server owned`() {
        assertEquals("请输入有效的申请日期", validateAttendanceCorrection("2026/12/04", "原因"))
        assertEquals("请填写补卡或申诉原因", validateAttendanceCorrection("2026-12-04", ""))
        assertNull(validateAttendanceCorrection("2026-12-04", "忘记打卡"))
    }
}
