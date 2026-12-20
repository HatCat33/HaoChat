package com.haochat.mobile.ui

import com.haochat.mobile.model.NotificationPreference
import org.junit.Test
import kotlin.test.assertEquals

class ProfilePresentationTest {
    @Test
    fun notificationSummaryUsesEffectiveEnterprisePolicy() {
        assertEquals("正在读取企业通知策略…", notificationPreferenceSummary(null))
        assertEquals("免打扰 22:00–08:00 · 隐藏正文预览", notificationPreferenceSummary(
            NotificationPreference(true, "22:00", "08:00", true, false, listOf("GROUP"), false, true, true),
        ))
    }
}
