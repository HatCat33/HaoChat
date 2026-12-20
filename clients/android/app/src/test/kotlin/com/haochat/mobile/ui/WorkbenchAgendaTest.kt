package com.haochat.mobile.ui

import com.haochat.mobile.model.ApprovalTask
import com.haochat.mobile.model.GroupAnnouncement
import org.junit.Test
import kotlin.test.*

class WorkbenchAgendaTest {
    private val task = ApprovalTask("t", "i", "请假", "王", "初审", "ONE", "PENDING", "2026-12-19T00:00:00Z")
    private val item = GroupAnnouncement("a", "g", "通知群", "公告", "李", "", 0, false)

    @Test fun noAllClearForPartialLoadingOrUninitialized() {
        val empty = agendaTitle(0, true, false, false)
        assertNotEquals(empty, agendaTitle(0, true, false, true))
        assertNotEquals(empty, agendaTitle(0, true, true, false))
        assertNotEquals(empty, agendaTitle(0, false, false, false))
        assertEquals("已加载 3 项待办", agendaTitle(3, true, false, true))
    }

    @Test fun countsIncludeBeyondPreviewButExcludeNonPendingAndDuplicate() {
        val rows = (1..5).map { task.copy(id = it.toString(), createdAt = "2026-12-19T0${6-it}:00:00Z") }
        val agenda = workbenchAgenda(rows + rows + task.copy(status = "APPROVED"), emptyList(), emptySet())
        assertEquals(5, agenda.count)
        assertEquals(listOf("5", "4", "3"), agenda.tasks.map { it.id })
    }

    @Test fun bulletinsRequireCurrentGroupAndPreserveDistinctGroupKeys() {
        val agenda = workbenchAgenda(emptyList(), listOf(item, item, item.copy(groupId = "b"),
            item.copy(groupId = "lost"), item.copy(id = "read", confirmedByMe = true)), setOf("g", "b"))
        assertEquals(2, agenda.announcementCount)
        assertEquals(listOf("g", "b"), agenda.bulletins.map { it.groupId })
    }
}
