package com.haochat.mobile.ui

import com.haochat.mobile.model.AccountDevice
import org.junit.Test
import kotlin.test.assertEquals

class DevicePresentationTest {
    private fun device(risk: String = "NORMAL", sessions: Int = 1) = AccountDevice(
        "device-1", "Pixel", "ANDROID", "TRUSTED", risk,
        "2026-12-01T08:00:00Z", "2026-12-05T12:00:00Z", true, sessions,
    )

    @Test
    fun `profile summary prioritizes device risk`() {
        assertEquals("凭据由系统密钥加密", deviceWorkbenchSubtitle(emptyList()))
        assertEquals("1 台设备 · 2 个活跃会话", deviceWorkbenchSubtitle(listOf(device(sessions = 2))))
        assertEquals("1 台设备需关注", deviceWorkbenchSubtitle(listOf(device(risk = "REVIEW"))))
    }

    @Test
    fun `known labels are localized and unknown values stay auditable`() {
        assertEquals("Android", devicePlatformLabel("ANDROID"))
        assertEquals("已信任", deviceTrustLabel("TRUSTED"))
        assertEquals("风险正常", deviceRiskLabel("NORMAL"))
        assertEquals("LINUX", devicePlatformLabel("LINUX"))
        assertEquals("QUARANTINED", deviceTrustLabel("QUARANTINED"))
        assertEquals("ELEVATED", deviceRiskLabel("ELEVATED"))
    }

    @Test
    fun `security confirmations explain logout disable and restore impact`() {
        val target = device(sessions = 2).copy(name = "旧手机", current = false)
        assertEquals("远程退出设备？", deviceActionTitle("REMOTE_LOGOUT"))
        assertEquals(true, deviceActionDescription(target, "REMOTE_LOGOUT").contains("2 个活跃会话"))
        assertEquals(true, deviceActionDescription(target, "DISABLE").contains("立即撤销全部会话"))
        assertEquals(true, deviceActionDescription(target, "RESTORE").contains("不会自动创建登录会话"))
    }

    @Test
    fun `device filters keep risk sessions and disabled state independent`() {
        val normal = device().copy(id = "normal")
        val risk = device(risk = "REVIEW", sessions = 0).copy(id = "risk")
        val disabled = device(sessions = 0).copy(id = "disabled", trustStatus = "DISABLED")
        val devices = listOf(normal, risk, disabled)

        assertEquals(listOf("risk", "disabled"), filterDevices(devices, "ATTENTION").map { it.id })
        assertEquals(listOf("normal"), filterDevices(devices, "ACTIVE").map { it.id })
        assertEquals(listOf("disabled"), filterDevices(devices, "DISABLED").map { it.id })
        assertEquals(devices, filterDevices(devices, "ALL"))
    }

    @Test
    fun `attention rule is shared by summary filter and sections`() {
        val disabled = device().copy(id = "disabled", current = false, trustStatus = "DISABLED")
        val risky = device(risk = "REVIEW").copy(id = "risky", current = false)
        val normal = device().copy(id = "normal", current = false)
        val devices = listOf(disabled, risky, normal)

        assertEquals(true, deviceNeedsAttention(disabled))
        assertEquals(true, deviceNeedsAttention(risky))
        assertEquals(false, deviceNeedsAttention(normal))
        assertEquals("2 台设备需关注", deviceWorkbenchSubtitle(devices))
        assertEquals(2, accountSecuritySummary(devices).riskDevices)
        assertEquals(listOf("disabled", "risky"), filterDevices(devices, "ATTENTION").map { it.id })
        assertEquals(setOf("disabled", "risky"), deviceSections(devices).first { it.code == "ATTENTION" }
            .devices.map { it.id }.toSet())
    }

    @Test
    fun `account security summary contains no internal identifiers or secrets`() {
        val current = device(sessions = 2).copy(id = "internal-device-id", name = "当前手机")
        val risk = device(risk = "REVIEW", sessions = -1).copy(id = "risk-id", current = false)

        val summary = accountSecuritySummary(listOf(current, risk))

        assertEquals(1, summary.riskDevices)
        assertEquals(2, summary.activeSessions)
        assertEquals("当前手机", summary.currentDeviceName)
        assertEquals("1 台设备需要关注", summary.headline)
        assertEquals(false, summary.toString().contains("internal-device-id"))
    }

    @Test
    fun `device sections keep current then attention then other and sort by activity`() {
        val current = device().copy(id = "current", current = true)
        val riskOld = device(risk = "REVIEW").copy(id = "risk-old", current = false,
            lastActiveAt = "2026-12-04T00:00:00Z")
        val riskNew = device().copy(id = "risk-new", current = false, trustStatus = "DISABLED",
            lastActiveAt = "2026-12-06T00:00:00Z")
        val normal = device().copy(id = "normal", current = false)

        val sections = deviceSections(listOf(normal, riskOld, current, riskNew))

        assertEquals(listOf("CURRENT", "ATTENTION", "OTHER"), sections.map { it.code })
        assertEquals(listOf("risk-new", "risk-old"), sections[1].devices.map { it.id })
        assertEquals(listOf("normal"), sections[2].devices.map { it.id })
    }
}
