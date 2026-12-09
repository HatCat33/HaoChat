package com.haochat.mobile.ui

import com.haochat.mobile.model.ApprovalTask
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WorkspacePresentationTest {
    @Test
    fun `message shortcuts expose existing business entries and pending counts`() {
        val shortcuts = messageBusinessShortcuts(pendingApprovals = 3, pendingAnnouncements = 2)

        assertEquals(listOf("审批", "考勤", "文件", "公告"), shortcuts.map { it.title })
        assertEquals("3 项待办", shortcuts[0].badge)
        assertNull(shortcuts[1].badge)
        assertEquals("2 条待确认", shortcuts[3].badge)
    }

    @Test
    fun `workbench overview combines actionable counts without inventing permissions`() {
        val pending = workbenchOverview(2, 1, 7, "研发早班")
        assertEquals(2, pending.pendingApprovals)
        assertEquals(1, pending.pendingAnnouncements)
        assertEquals("3 项事项待处理", pending.headline)
        assertEquals("考勤：研发早班 · 7 个可用文件", pending.supportingText)
        assertEquals("APPROVAL", pending.primaryAction)
        assertEquals("处理审批", pending.primaryActionLabel)

        val clear = workbenchOverview(-1, 0, 0, "今日休息")
        assertEquals("当前没有待处理事项", clear.headline)
        assertEquals("考勤：今日休息 · 暂无可用文件", clear.supportingText)
        assertEquals("ATTENDANCE", clear.primaryAction)
        assertEquals("查看今日考勤", clear.primaryActionLabel)
    }

    @Test
    fun `workbench primary path prioritizes approval then announcement without executing actions`() {
        assertEquals("ANNOUNCEMENT", workbenchOverview(0, 2, 5, "标准班").primaryAction)
        assertEquals("FILE", workbenchOverview(0, 0, 5, "今日安排与假期", attendanceAvailable = false).primaryAction)
        assertEquals("ATTENDANCE", workbenchOverview(0, 0, 0, "", attendanceAvailable = false).primaryAction)
    }

    @Test
    fun `actionable approval count excludes completed and unknown non pending tasks`() {
        fun task(id: String, status: String) = ApprovalTask(
            id, "instance-$id", "申请", "申请人", "节点", "SINGLE", status, "2026-12-06T00:00:00Z",
        )
        assertEquals(2, actionableApprovalCount(listOf(
            task("1", "PENDING"), task("2", "APPROVED"), task("3", "PENDING"), task("4", "ESCALATED"),
        )))
    }

    @Test
    fun `file message action label follows explicit server permissions`() {
        assertEquals("可安全预览 · 可另存为",
            fileMessageAccessLabel(true, setOf("PREVIEW", "DOWNLOAD")))
        assertEquals("仅可安全预览", fileMessageAccessLabel(true, setOf("PREVIEW")))
        assertEquals("仅可另存为", fileMessageAccessLabel(false, setOf("DOWNLOAD")))
        assertEquals("当前无可执行的文件操作", fileMessageAccessLabel(true, setOf("VIEW_METADATA")))
    }

    @Test
    fun `file cards use concise media type labels instead of trusting extensions`() {
        assertEquals("PDF", secureFileTypeLabel("application/pdf"))
        assertEquals("图片", secureFileTypeLabel("image/png"))
        assertEquals("文本", secureFileTypeLabel("text/plain"))
        assertEquals("文件", secureFileTypeLabel("application/octet-stream"))
    }
}
