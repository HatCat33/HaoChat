package com.haochat.mobile.group

import java.time.Instant
import org.junit.Test
import kotlin.test.*

class GroupTaskShortcutTest {
    private val now = Instant.parse("2026-12-19T10:00:00Z")
    private fun item(id: String, seconds: Long, pending: Int = 1) =
        GroupTaskSummary(2, pending, GroupTaskLink(id, "同名任务", now.plusSeconds(seconds).toString()))
    private val all = GroupWorkspaceSummary("team", item("p", 5, 0), item("s", 600), item("f", 120))

    @Test fun prefersPendingThenNearestDeadlineAcrossReturnedLinks() {
        val action = assertNotNull(all.shortcut(now))
        assertEquals(GroupWorkspaceKind.COLLECTION, action.kind)
        assertEquals("f", action.link.id)
        assertTrue(action.pending)
        assertEquals(GroupWorkspaceKind.CHECK_IN, all.shortcut(now.plusSeconds(120))?.kind)
        assertNull(all.shortcut(now.plusSeconds(600)))
    }

    @Test fun offersOngoingWithoutPretendingItIsUnfinished() {
        val action = assertNotNull(all.copy(collections = item("f", 0), checkIns = item("s", -1)).shortcut(now))
        assertEquals(GroupWorkspaceKind.POLL, action.kind)
        assertFalse(action.pending)
    }

    @Test fun skipsMissingOrInvalidMetadataWithoutFallingBackToAnUnrelatedId() {
        val malformed = GroupTaskSummary(1, 1, GroupTaskLink("f", "任务", "invalid"))
        assertNull(GroupWorkspaceSummary("team", item("", 60), malformed, item("s", 60).copy(latest = null)).shortcut(now))
        assertNull(GroupWorkspaceSummary("team", item("p", 60, 3), item("s", 60).copy(activeCount = 0),
            item("f", 60).copy(latest = GroupTaskLink("f", " ", now.plusSeconds(2).toString()))).shortcut(now))
    }

    @Test fun resolvesOnlyAnUnambiguousCurrentProjectionIncludingClosedTasks() {
        val first = GroupTaskView("a", "同名任务", "", GroupTaskPhase.ACTIVE, true)
        val closed = first.copy(id = "b", phase = GroupTaskPhase.CLOSED, needsMyAction = false)
        val list = listOf(first, closed)
        assertEquals(GroupTaskFocus.FOUND, taskFocus("b", list))
        assertEquals(GroupTaskFocus.LIST, taskFocus(null, list))
        assertEquals(GroupTaskFocus.UNAVAILABLE, taskFocus("b", listOf(first)))
        assertEquals(GroupTaskFocus.UNAVAILABLE, taskFocus("a", list + first))
        assertEquals(GroupTaskFocus.UNAVAILABLE, taskFocus("a", emptyList()))
    }
}
