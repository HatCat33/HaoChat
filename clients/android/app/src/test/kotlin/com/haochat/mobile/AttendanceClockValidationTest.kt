package com.haochat.mobile

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AttendanceClockValidationTest {
    @Test
    fun `wifi requires identifier and rejects field coordinates`() {
        assertEquals("请填写企业 Wi-Fi 标识",
            validateAttendanceClock("IN", "WIFI", "", null, null, null, false))
        assertEquals("Wi-Fi 打卡不能携带外勤位置",
            validateAttendanceClock("IN", "WIFI", "office", 31.0, 121.0, "现场", false))
        assertNull(validateAttendanceClock("IN", "WIFI", "office", null, null, null, false))
    }

    @Test
    fun `field requires privacy valid coordinates and location label`() {
        assertEquals("请确认一次性定位用途和保存范围",
            validateAttendanceClock("OUT", "FIELD", null, null, null, "现场", false))
        assertEquals("请先获取当前位置",
            validateAttendanceClock("OUT", "FIELD", null, null, null, "现场", true))
        assertEquals("当前位置无效",
            validateAttendanceClock("OUT", "FIELD", null, 91.0, 121.0, "现场", true))
        assertEquals("请填写外勤地点说明",
            validateAttendanceClock("OUT", "FIELD", null, 31.0, 121.0, "", true))
        assertNull(validateAttendanceClock("OUT", "FIELD", null, 31.0, 121.0, "现场", true))
    }
}
