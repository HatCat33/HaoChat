package com.haochat.mobile.ui

import com.haochat.mobile.model.GroupAnnouncement
import org.junit.Test
import kotlin.test.assertEquals

class AnnouncementPresentationTest {
    private fun announcement(id: String, confirmed: Boolean) = GroupAnnouncement(
        id, "group-1", "研发群", "公告", "管理员", "2026-12-05T08:00:00Z", 2, confirmed,
    )

    @Test
    fun `workbench summary prioritizes unconfirmed announcements`() {
        assertEquals("我的群公告", announcementWorkbenchSubtitle(emptyList()))
        assertEquals("1 条待确认", announcementWorkbenchSubtitle(listOf(announcement("a", false))))
        assertEquals("2 条最新公告", announcementWorkbenchSubtitle(
            listOf(announcement("a", true), announcement("b", true)),
        ))
    }

    @Test
    fun `announcement search and confirmation filters compose and preserve order`() {
        val items = listOf(
            announcement("a", false).copy(groupName = "研发群", content = "版本发布", publishedByDisplayName = "张三"),
            announcement("b", true).copy(groupName = "行政群", content = "放假安排", publishedByDisplayName = "李四"),
        )
        assertEquals(listOf("a"), filterAnnouncements(items, "研发", "PENDING").map { it.id })
        assertEquals(listOf("b"), filterAnnouncements(items, "李四", "CONFIRMED").map { it.id })
        assertEquals(emptyList(), filterAnnouncements(items, "放假", "PENDING"))
    }

    @Test
    fun `announcement inbox prioritizes pending and summarizes confirmation`() {
        val items = listOf(
            announcement("confirmed", true).copy(publishedAt = "2026-12-05T10:00:00Z"),
            announcement("old", false).copy(publishedAt = "2026-12-05T08:00:00Z"),
            announcement("new", false).copy(publishedAt = "2026-12-05T11:00:00Z"),
        )
        val summary = announcementSummary(items)
        val sections = announcementSections(filterAnnouncements(items, "", "ALL"))

        assertEquals(2, summary.pending)
        assertEquals(1, summary.confirmed)
        assertEquals(listOf("待确认", "已确认"), sections.map { it.title })
        assertEquals(listOf("new", "old"), sections.first().items.map { it.id })
    }

    @Test
    fun `long announcements have deterministic collapsed preview`() {
        val content = "公告正文".repeat(40)
        assertEquals(content, announcementPreview(content, true))
        assertEquals(true, announcementPreview(content, false).endsWith("…"))
        assertEquals("短公告", announcementPreview("短公告", false))
    }
}
