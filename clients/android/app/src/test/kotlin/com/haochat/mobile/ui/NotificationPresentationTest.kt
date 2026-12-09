package com.haochat.mobile.ui

import com.haochat.mobile.NotificationDestination
import com.haochat.mobile.notificationDestination
import com.haochat.mobile.model.AppNotification
import org.junit.Test
import kotlin.test.assertEquals

class NotificationPresentationTest {
    @Test
    fun `empty states explain current filter`() {
        assertEquals("没有未读通知" to "新的工作提醒会显示在这里", notificationEmptyState(true))
        assertEquals("暂无通知" to "审批、文件和协作提醒会显示在这里", notificationEmptyState(false))
        assertEquals("此分类暂无通知" to "可切换其他分类查看工作提醒",
            notificationEmptyState(false, "APPROVAL"))
    }

    @Test
    fun `category filter uses resource context first and composes with unread`() {
        fun notice(id: String, type: String, resource: String, readAt: String? = null) = AppNotification(
            id, type, null, resource, "resource-$id", null, readAt, "2026-12-06T00:00:00Z",
        )
        val notifications = listOf(
            notice("1", "CUSTOM", "APPROVAL"),
            notice("2", "MESSAGE_MENTION", "MESSAGE", "2026-12-06T01:00:00Z"),
            notice("3", "GROUP_ANNOUNCEMENT", "ANNOUNCEMENT"),
            notice("4", "CUSTOM_EVENT", "UNKNOWN"),
        )

        assertEquals("APPROVAL", notificationCategoryCode(notifications[0]))
        assertEquals("GROUP", notificationCategoryCode(notifications[2]))
        assertEquals("SYSTEM", notificationCategoryCode(notifications[3]))
        assertEquals(listOf("1"), filterNotifications(notifications, true, "APPROVAL").map { it.id })
        assertEquals(emptyList(), filterNotifications(notifications, true, "MESSAGE"))
        assertEquals(listOf("1", "3", "4"), filterNotifications(notifications, true, "ALL").map { it.id })
    }

    @Test
    fun `notification search only uses already visible presentation fields`() {
        fun notice(id: String, actor: String?, preview: String?) = AppNotification(
            id, "CUSTOM_EVENT", actor, "UNKNOWN", "resource-$id", preview, null,
            "2026-12-06T0${id}:00:00Z",
        )
        val notifications = listOf(notice("1", "李明", "项目发布提醒"), notice("2", "王敏", null))

        assertEquals(listOf("1"), filterNotifications(notifications, false, "ALL", "发布").map { it.id })
        assertEquals(listOf("2"), filterNotifications(notifications, false, "ALL", "王敏").map { it.id })
        assertEquals(emptyList(), filterNotifications(notifications, false, "ALL", "resource-1"))
    }

    @Test
    fun `inbox summary and sections keep unread work first`() {
        fun notice(id: String, resource: String, readAt: String? = null) = AppNotification(
            id, "CUSTOM", null, resource, "r-$id", null, readAt, "2026-12-06T0${id}:00:00Z",
        )
        val notifications = listOf(
            notice("1", "APPROVAL"), notice("2", "MESSAGE"),
            notice("3", "FILE", "2026-12-06T04:00:00Z"),
        )
        val summary = notificationInboxSummary(notifications)
        assertEquals(2, summary.unread)
        assertEquals("审批 1 · 协作 1 · 文件 1", notificationInboxSummaryLabel(summary))
        val sections = notificationSections(filterNotifications(notifications, false, "ALL"))
        assertEquals(listOf("未读", "已读"), sections.map { it.title })
        assertEquals(listOf("2", "1"), sections.first().items.map { it.id })
    }

    @Test
    fun `notification category is stable for known and unknown types`() {
        assertEquals("审批", notificationCategory("APPROVAL_TASK_ASSIGNED"))
        assertEquals("文件", notificationCategory("FILE_PERMISSION_GRANTED"))
        assertEquals("消息", notificationCategory("MESSAGE_MENTION"))
        assertEquals("其他", notificationCategory("CUSTOM_EVENT"))
    }

    @Test
    fun `resource type selects only an explicit safe destination`() {
        assertEquals(NotificationDestination.APPROVAL, notificationDestination("APPROVAL"))
        assertEquals(NotificationDestination.GROUP, notificationDestination("GROUP"))
        assertEquals(NotificationDestination.ANNOUNCEMENT, notificationDestination("ANNOUNCEMENT"))
        assertEquals(NotificationDestination.FILE, notificationDestination("FILE"))
        assertEquals(NotificationDestination.MESSAGE, notificationDestination("MESSAGE"))
        assertEquals(NotificationDestination.NONE, notificationDestination("UNKNOWN"))
    }

    @Test
    fun `notification action labels disclose exact navigation behavior`() {
        assertEquals("查看审批", notificationActionLabel("APPROVAL"))
        assertEquals("进入群聊", notificationActionLabel("GROUP"))
        assertEquals("查看公告", notificationActionLabel("ANNOUNCEMENT"))
        assertEquals("查看文件", notificationActionLabel("FILE"))
        assertEquals("查找消息", notificationActionLabel("MESSAGE"))
        assertEquals("标记已读", notificationActionLabel("UNKNOWN"))
    }
}
