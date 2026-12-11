package com.haochat.mobile.ui

import com.haochat.mobile.HomeSection
import com.haochat.mobile.model.AccountIdentity
import com.haochat.mobile.model.Session
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class HomeHeaderPresentationTest {
    @Test
    fun `messages header uses visible enterprise identity without internal tenant id`() {
        val header = homeHeaderPresentation(HomeSection.MESSAGES, session(), identity(), realtimeConnected = true)

        assertEquals("示例企业", header.title)
        assertEquals("管理员 · 实时在线", header.subtitle)
        assertEquals("示", header.avatarLabel)
        assertFalse(header.title.contains("tenant-id"))
    }

    @Test
    fun `messages header safely falls back while identity loads`() {
        val header = homeHeaderPresentation(HomeSection.MESSAGES, session(), null, realtimeConnected = false)

        assertEquals("企业消息", header.title)
        assertEquals("体验用户 · 正在恢复连接", header.subtitle)
        assertEquals("企", header.avatarLabel)
    }

    @Test
    fun `only messages exposes group and enterprise discovery actions`() {
        assertEquals(
            listOf("NOTIFICATIONS", "CREATE_GROUP", "MORE"),
            homeTopBarActions(HomeSection.MESSAGES),
        )
        assertEquals(listOf("NOTIFICATIONS", "MORE"), homeTopBarActions(HomeSection.WORKBENCH))
    }

    private fun session() = Session(
        tenantId = "tenant-id", userId = "user-id", displayName = "体验用户", role = "MEMBER",
        accessToken = "not-used", refreshToken = "not-used", accessExpiresAt = "", refreshExpiresAt = "",
    )

    private fun identity() = AccountIdentity(
        id = "user-id", tenantId = "tenant-id", username = "admin", displayName = "管理员",
        status = "ACTIVE", role = "ADMIN", tenantCode = "demo-1", tenantName = "示例企业",
        deviceName = null, devicePlatform = null,
    )
}
