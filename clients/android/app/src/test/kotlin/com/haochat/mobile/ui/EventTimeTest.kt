package com.haochat.mobile.ui

import java.time.ZoneId
import kotlin.test.assertEquals
import org.junit.Test

class EventTimeTest {
    private val shanghai = ZoneId.of("Asia/Shanghai")

    @Test fun documentDatesAndAuditTimestampsUseTheDeviceZone() {
        val instant = "2026-12-17T18:26:33.082Z"
        assertEquals("2026-12-18", EventTime.VERSION.display(instant, shanghai))
        assertEquals("2026-12-18 02:26:33 +08:00", EventTime.AUDIT.display(instant, shanghai))
        assertEquals("12月18日 02:26", EventTime.SHORT.display(instant, shanghai))
        assertEquals("02:26", EventTime.CLOCK.display(instant, shanghai))
        assertEquals("2026-12-17 10:26", EventTime.CALL.display(instant, ZoneId.of("America/Los_Angeles")))
    }

    @Test fun offsetAndYearBoundariesAreNotHandledByStringTruncation() {
        assertEquals("2027-01-01", EventTime.VERSION.display("2026-12-31T19:03:00+02:00", shanghai))
        assertEquals("2026-12-31", EventTime.VERSION.display("2027-01-01T00:01:00+09:00", shanghai))
    }

    @Test fun businessDatesAreNotInventedInstants() {
        assertEquals("2026-12-18", EventTime.VERSION.display("2026-12-18", ZoneId.of("America/New_York")))
        assertEquals("时间不可用", EventTime.AUDIT.display("not-a-time", shanghai))
        assertEquals("时间不可用", EventTime.CALL.display("", shanghai))
    }
}
