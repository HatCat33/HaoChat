package com.haochat.mobile.group

import java.time.Instant
import org.junit.Test
import kotlin.test.*

class GroupMemberRulesTest {
    private val now = Instant.parse("2026-12-19T01:00:00Z")

    @Test fun exactMuteDeadlineAllowsAnewMuteInsteadOfOfferingAnExpiredUnmute() {
        assertEquals(GroupMuteState.ACTIVE, groupMuteState(now.plusNanos(1).toString(), now))
        assertEquals(GroupMuteState.EXPIRED, groupMuteState(now.toString(), now))
        assertEquals(GroupMuteState.EXPIRED, groupMuteState(now.minusSeconds(60).toString(), now))
    }

    @Test fun absentAndInvalidMuteTimesHaveDifferentMeanings() {
        assertEquals(GroupMuteState.NONE, groupMuteState(null, now))
        listOf("", "invalid", "2026-12-19").forEach { assertEquals(GroupMuteState.UNKNOWN, groupMuteState(it, now)) }
    }

    @Test fun unknownRolesFailClosedAndOnlyOwnerCanManageOtherAdministrators() {
        assertTrue(canManageMember("OWNER", "ADMIN", false))
        assertTrue(canManageMember("ADMIN", "MEMBER", false))
        assertFalse(canManageMember("ADMIN", "ADMIN", false))
        assertFalse(canManageMember("OWNER", "OWNER", false))
        assertFalse(canManageMember("OWNER", "FUTURE_ROLE", false))
        assertFalse(canManageMember("FUTURE_ROLE", "MEMBER", false))
        assertFalse(canManageMember("OWNER", "MEMBER", true))
    }
}
