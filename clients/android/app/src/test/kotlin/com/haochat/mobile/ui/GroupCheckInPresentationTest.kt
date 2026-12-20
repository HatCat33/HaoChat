package com.haochat.mobile.ui

import org.junit.Test
import kotlin.test.assertEquals

class GroupCheckInPresentationTest {
    @Test fun mapsCheckInStatusesForMobilePresentation() {
        assertEquals("未开始", groupCheckInStatusLabel("PENDING"))
        assertEquals("进行中", groupCheckInStatusLabel("OPEN"))
        assertEquals("已关闭", groupCheckInStatusLabel("CLOSED"))
        assertEquals("已结束", groupCheckInStatusLabel("EXPIRED"))
    }
}
