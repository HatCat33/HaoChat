package com.haochat.mobile.ui

import com.haochat.mobile.model.CapabilityReadiness
import org.junit.Test
import kotlin.test.*

class IntegrationStatusTest {
    private val email = CapabilityReadiness("EMAIL_CODE", "READY", "CONFIGURED", "private-value")

    @Test fun requiresKnownNameAndMatchingStatusPair() {
        assertTrue(integrationItems(listOf(email)).single().declared)
        for (bad in listOf(email.copy(name = "unknown"), email.copy(status = "BLOCKED"),
            email.copy(code = "DELIVERY_CONFIGURATION_INVALID"))) {
            assertFalse(integrationItems(listOf(bad)).single().declared)
        }
    }

    @Test fun neverRendersResponseTextOrUnknownNames() {
        val rows = integrationItems(listOf(email, email.copy(name = "private-value", code = "private-value")))
        assertFalse(rows.toString().contains("private-value"))
        assertEquals("其他服务", rows.first().help.title)
        assertEquals("邮件验证码", rows.last().help.title)
    }

    @Test fun duplicatesRemainPendingAndCanBeRefreshed() {
        val item = integrationItems(listOf(email, email)).single()
        assertFalse(item.declared)
        assertTrue(item.label.contains("刷新"))
        assertTrue(integrationItems(emptyList()).isEmpty())
    }

    @Test fun officeDisabledWhilePreparingOrMissingAdapter() {
        for ((code, label) in mapOf("OFFICE_CONFIGURATION_INVALID" to "配置不完整",
            "OFFICE_ADAPTER_PENDING" to "已填参数，待接入", "OFFICE_ADAPTER_UNAVAILABLE" to "适配器不受支持")) {
            val row = integrationItems(listOf(email.copy(name = "OFFICE", status = "BLOCKED", code = code))).single()
            assertFalse(row.declared)
            assertEquals(label, row.label)
            assertFalse(row.toString().contains("private-value"))
        }
    }

    @Test fun everyKnownIntegrationHasLocalHelp() {
        val keys = listOf("EMAIL_CODE", "SMS_CODE", "DEVICE_CODE", "RTC_CALL", "RTC_ENGINE", "RTC_MEETING",
            "OFFICE", "PUBLIC_WEBHOOK", "ANDROID_PUSH")
        val rows = integrationItems(keys.map { email.copy(name = it, status = "BLOCKED") })
        assertEquals(keys.size, rows.map { it.help.title }.distinct().size)
        assertTrue(rows.all { it.help.location.isNotBlank() && it.help.next.isNotBlank() && !it.declared })
    }
}
