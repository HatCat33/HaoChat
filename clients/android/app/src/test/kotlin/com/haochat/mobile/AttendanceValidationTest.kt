package com.haochat.mobile

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AttendanceValidationTest {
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
