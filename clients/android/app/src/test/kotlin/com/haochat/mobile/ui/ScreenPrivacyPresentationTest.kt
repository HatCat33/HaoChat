package com.haochat.mobile.ui

import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.AccountIdentity
import com.haochat.mobile.model.Session
import org.junit.Test
import java.time.LocalDateTime
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class ScreenPrivacyPresentationTest {
    @Test
    fun watermarkContainsOnlyPublicEnterpriseIdentityAndMinute() {
        val state = MainUiState(
            session = Session("tenant-uuid", "user-uuid", "张三", "MEMBER", "secret-access", "secret-refresh",
                "2026-12-12T00:00:00Z", "2026-12-13T00:00:00Z"),
            identity = AccountIdentity("user-uuid", "tenant-uuid", "zhangsan", "张三", "ACTIVE", "MEMBER",
                "demo-1", "示例企业", null, null),
        )
        val text = sensitiveWatermarkText(state, LocalDateTime.of(2026, 12, 11, 23, 5))
        assertEquals("示例企业 · 张三 · 2026-12-11 23:05", text)
        assertFalse("uuid" in text || "secret" in text)
    }
}
