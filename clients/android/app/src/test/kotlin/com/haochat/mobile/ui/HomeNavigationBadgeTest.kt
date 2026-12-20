package com.haochat.mobile.ui

import com.haochat.mobile.HomeSection
import com.haochat.mobile.model.ApprovalTask
import com.haochat.mobile.model.Conversation
import com.haochat.mobile.model.GroupAnnouncement
import com.haochat.mobile.model.GroupConversation
import org.junit.Test
import kotlin.test.assertEquals

class HomeNavigationBadgeTest {
    @Test fun everyTabHasAnExplicitReselectAction() {
        for (source in HomeSection.entries) for (target in HomeSection.entries) {
            val expected = if (source != target) HomeTap.CHANGE else
                if (source == HomeSection.MESSAGES) HomeTap.NEXT_UNREAD else HomeTap.TOP
            assertEquals(expected, homeTap(source, target))
        }
    }

    @Test fun positionsAreIndependentAcrossTabsAndAccounts() {
        val positions = HomePositions()
        val people = positions.position(HomeSection.DIRECTORY)
        positions.organization = true
        kotlin.test.assertNotSame(people, positions.position(HomeSection.DIRECTORY))
        assertEquals(4, HomeSection.entries.map(positions::position).distinct().size)
        val another = HomePositions()
        kotlin.test.assertNotSame(positions.profile, another.profile)
        kotlin.test.assertFalse(another.organization)
    }

    @Test fun returningWithoutChangingDirectoryCriteriaKeepsPosition() {
        val positions = HomePositions()
        val initial = DirectoryFilter("张", "team", ContactDirectoryCategory.INTERNAL)
        assertEquals(false, positions.changed(initial))
        assertEquals(false, positions.changed(initial.copy()))
        assertEquals(true, positions.changed(initial.copy(query = "陈")))
        assertEquals(true, positions.changed(initial.copy(department = null)))
        assertEquals(true, positions.changed(initial.copy(category = ContactDirectoryCategory.FAVORITES)))
    }

    @Test
    fun `message badge sums real direct and group unread while normalizing negative values`() {
        val badges = homeNavigationBadges(
            conversations = listOf(conversation("d1", 80), conversation("d2", -4)),
            groups = listOf(group("g1", 35)),
            approvalTasks = emptyList(),
            announcements = emptyList(),
        )

        assertEquals(115L, badges.getValue(HomeSection.MESSAGES).count)
        assertEquals("99+", badges.getValue(HomeSection.MESSAGES).label)
        assertEquals(null, badges.getValue(HomeSection.DIRECTORY).label)
    }

    @Test
    fun `workbench badge includes only pending approvals and unconfirmed announcements`() {
        val badges = homeNavigationBadges(
            conversations = emptyList(), groups = emptyList(),
            approvalTasks = listOf(task("PENDING"), task("APPROVED"), task("PENDING")),
            announcements = listOf(announcement(false), announcement(true)),
        )

        assertEquals(3L, badges.getValue(HomeSection.WORKBENCH).count)
        assertEquals("3", badges.getValue(HomeSection.WORKBENCH).label)
        assertEquals(null, navigationBadgeLabel(0))
    }

    private fun conversation(id: String, unread: Long) = Conversation(
        id, "peer", id, 1, unread, "消息", "2026-12-10T00:00:00Z", false, false, "",
    )

    private fun group(id: String, unread: Long) = GroupConversation(
        id, id, "MEMBER", 3, 1, unread, "消息", "2026-12-10T00:00:00Z", false, false, "",
    )

    private fun task(status: String) = ApprovalTask(
        status, "instance-$status", "申请", "申请人", "节点", "SINGLE", status, "2026-12-10T00:00:00Z",
    )

    private fun announcement(confirmed: Boolean) = GroupAnnouncement(
        id = confirmed.toString(), groupId = "group", groupName = "项目群", content = "公告",
        publishedByDisplayName = "管理员", publishedAt = "2026-12-10T00:00:00Z",
        confirmedCount = if (confirmed) 1 else 0, confirmedByMe = confirmed,
    )
}
