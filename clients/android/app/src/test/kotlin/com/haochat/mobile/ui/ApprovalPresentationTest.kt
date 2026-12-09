package com.haochat.mobile.ui

import com.haochat.mobile.model.ApprovalTaskDetail
import org.junit.Test
import com.haochat.mobile.model.ApprovalTask
import com.haochat.mobile.model.ApprovalSummary
import com.haochat.mobile.model.ApprovalDefinitionSummary
import com.haochat.mobile.model.ApprovalInstance
import com.haochat.mobile.model.ApprovalTrace
import com.haochat.mobile.model.ApprovalAttachment
import kotlin.test.assertEquals

class ApprovalPresentationTest {
    @Test
    fun `workbench prioritizes pending tasks over submitted applications`() {
        assertEquals("3 项待处理", approvalWorkbenchSubtitle(3, 8))
        assertEquals("2 项我的申请", approvalWorkbenchSubtitle(0, 2))
        assertEquals("待办与申请", approvalWorkbenchSubtitle(0, 0))
    }

    @Test
    fun `approval filters compose keyword status and preserve source order`() {
        val tasks = listOf(
            ApprovalTask("t1", "i1", "采购电脑", "张三", "部门审批", "SINGLE", "PENDING", "2026-12-06T00:00:00Z"),
            ApprovalTask("t2", "i2", "出差申请", "李四", "财务审批", "SINGLE", "APPROVED", "2026-12-06T00:00:00Z"),
        )
        val instances = listOf(
            ApprovalSummary("i1", "采购电脑", "采购申请", "张三", "PENDING", 0, "2026-12-06T00:00:00Z"),
            ApprovalSummary("i2", "年假", "请假申请", "李四", "APPROVED", 1, "2026-12-06T00:00:00Z"),
        )

        assertEquals(listOf("t1"), filterApprovalTasks(tasks, "部门", "PENDING").map { it.id })
        assertEquals(listOf("t2"), filterApprovalTasks(tasks, "李四", "ALL").map { it.id })
        assertEquals(listOf("i1"), filterApprovalInstances(instances, "采购", "PENDING").map { it.id })
        assertEquals(emptyList(), filterApprovalInstances(instances, "采购", "APPROVED"))
    }

    @Test
    fun `approval queue keeps pending work before processed history`() {
        val tasks = listOf(
            ApprovalTask("done", "i1", "已处理", "张三", "部门审批", "SINGLE", "APPROVED", "2026-12-06T02:00:00Z"),
            ApprovalTask("old", "i2", "较早待办", "李四", "财务审批", "SINGLE", "PENDING", "2026-12-06T01:00:00Z"),
            ApprovalTask("new", "i3", "最新待办", "王五", "主管审批", "SINGLE", "PENDING", "2026-12-06T03:00:00Z"),
        )

        val summary = approvalQueueSummary(tasks)
        val sections = approvalTaskSections(tasks)

        assertEquals(2, summary.pending)
        assertEquals(1, summary.processed)
        assertEquals(listOf("待处理", "已处理"), sections.map { it.title })
        assertEquals(listOf("new", "old"), sections.first().tasks.map { it.id })
        assertEquals(listOf("done"), sections.last().tasks.map { it.id })
    }

    @Test
    fun `definition search matches name description and template code`() {
        val definitions = listOf(
            ApprovalDefinitionSummary("1", "请假", "休假申请", "PUBLISHED", 2, "LEAVE"),
            ApprovalDefinitionSummary("2", "采购", "物资购买", "PUBLISHED", 1, "PURCHASE"),
        )
        assertEquals(listOf("1"), filterApprovalDefinitions(definitions, "休假").map { it.id })
        assertEquals(listOf("2"), filterApprovalDefinitions(definitions, "purchase").map { it.id })
        assertEquals(definitions, filterApprovalDefinitions(definitions, ""))
    }

    @Test
    fun `approval status labels are concise and unknown values stay auditable`() {
        assertEquals("审批中", approvalStatusLabel("PENDING"))
        assertEquals("已通过", approvalStatusLabel("APPROVED"))
        assertEquals("已拒绝", approvalStatusLabel("REJECTED"))
        assertEquals("ESCALATED", approvalStatusLabel("ESCALATED"))
    }

    @Test
    fun `approval trace actions preserve unknown server actions`() {
        assertEquals("提交申请", approvalActionLabel("SUBMITTED"))
        assertEquals("转交审批", approvalActionLabel("TRANSFERRED"))
        assertEquals("CUSTOM_ACTION", approvalActionLabel("CUSTOM_ACTION"))
    }

    @Test
    fun `approval attachment limits stay aligned with server contract`() {
        assertEquals(true, canAddApprovalAttachment(9))
        assertEquals(false, canAddApprovalAttachment(10))
        assertEquals(false, canAddApprovalAttachment(11))
    }

    @Test
    fun `approval task presentation explains mode round and decision`() {
        val task = ApprovalTaskDetail(
            "task-1", 1, "财务审批", "ALL", 2, "审批人", "PENDING", null,
            "需要补充预算", "2026-12-05T15:00:00Z", null,
        )

        val description = approvalTaskDescription(task)

        assertEquals(true, description.startsWith("会签 · 第 2 轮 · 需要补充预算 · "))
        assertEquals("待处理", approvalTaskStatusLabel("PENDING", null))
        assertEquals("已同意", approvalTaskStatusLabel("APPROVED", "APPROVE"))
        assertEquals("已取消", approvalTaskStatusLabel("CANCELLED", null))
    }

    @Test
    fun `approval detail summary is read only and follows returned process data`() {
        val tasks = listOf(
            ApprovalTaskDetail("done", 0, "部门审批", "SINGLE", 1, "主管", "APPROVED", "APPROVE",
                null, "2026-12-05T10:00:00Z", "2026-12-05T11:00:00Z"),
            ApprovalTaskDetail("pending", 1, "财务审批", "SINGLE", 1, "财务", "PENDING", null,
                null, "2026-12-05T11:00:00Z", null),
        )
        val instance = ApprovalInstance(
            "i1", "u1", "采购电脑", "采购审批", "张三", "PENDING", 1,
            "2026-12-05T10:00:00Z", null, listOf("金额" to "5000"),
            listOf(ApprovalTrace("SUBMITTED", "张三", null, "2026-12-05T10:00:00Z")),
            listOf(ApprovalAttachment("f1", "报价.pdf", "application/pdf", 100, true, setOf("PREVIEW"))),
            tasks,
        )

        val summary = approvalDetailSummary(instance)

        assertEquals("当前节点：财务审批", summary.stepLabel)
        assertEquals(1, summary.completedTasks)
        assertEquals(2, summary.totalTasks)
        assertEquals(1, summary.formFields)
        assertEquals(1, summary.attachments)
        assertEquals(1, summary.traces)
    }
}
