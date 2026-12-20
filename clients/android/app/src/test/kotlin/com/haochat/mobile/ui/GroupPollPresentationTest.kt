package com.haochat.mobile.ui

import org.junit.Test
import kotlin.test.assertEquals

class GroupPollPresentationTest {
    @Test fun pollStatusLabelsAreStable() {
        assertEquals("进行中", groupPollStatusLabel("OPEN"))
        assertEquals("已关闭", groupPollStatusLabel("CLOSED"))
        assertEquals("已截止", groupPollStatusLabel("EXPIRED"))
    }
}
