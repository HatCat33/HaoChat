package com.haochat.mobile.group

import com.haochat.mobile.model.GroupCheckIn
import com.haochat.mobile.model.GroupCheckInMakeupRequest
import com.haochat.mobile.model.GroupCheckInRecord
import java.time.Duration
import java.time.Instant
import org.junit.Test
import kotlin.test.*

class CheckInRulesTest {
    private val now = Instant.parse("2026-12-18T12:00:00Z")
    private fun draft() = CheckInDraft("现场签到", "本次到场核验", "200", true, now.plusSeconds(3600), now.plusSeconds(7200))
    private fun task() = GroupCheckIn("check", "group", "owner", "管理员", "签到", "用途", null, null, 200, "CLOSED",
        now.minusSeconds(3600).toString(), now.plusSeconds(3600).toString(), now.toString(), 1, 3, false, null, null, null,
        true, listOf(GroupCheckInRecord("a", "成员 A", "LOCATION", now.toString(), 12.0)),
        listOf(GroupCheckInMakeupRequest("pending", "b", "成员 B", "定位异常", "PENDING", null, now.toString(), null),
            GroupCheckInMakeupRequest("approved", "c", "成员 C", "事后核实", "APPROVED", "已核实", now.minusSeconds(30).toString(), now.toString())))

    @Test fun immediateWindowStartsWhenLocationFinishesAndUsesThirtyDayLimit() {
        val value = draft()
        assertNull(value.problem(now))
        assertEquals(now, value.effectiveStart(now))
        assertNull(value.copy(endsAt = now.plus(Duration.ofDays(30))).problem(now))
        assertNotNull(value.copy(endsAt = now.plus(Duration.ofDays(30)).plusSeconds(1)).problem(now))
        assertNotNull(value.copy(endsAt = now.plusSeconds(60)).problem(now))
        assertNotNull(value.problem(now.plusSeconds(7201)))
    }

    @Test fun plannedStartMustStillBeValidAfterAcquisition() {
        val value = draft().copy(immediate = false)
        assertNull(value.problem(now))
        assertEquals(value.startsAt, value.effectiveStart(now))
        assertNotNull(value.problem(value.startsAt.plusSeconds(1)))
        assertNotNull(value.copy(endsAt = value.startsAt).problem(now))
        assertNotNull(value.copy(endsAt = value.startsAt.minusSeconds(1)).problem(now))
    }

    @Test fun purposeTitleAndRadiusAreRequiredBeforeAcquiringLocation() {
        val value = draft()
        assertNotNull(value.copy(title = " ").problem(now))
        assertNotNull(value.copy(purpose = " ").problem(now))
        listOf("", "-1", "19", "5001", "20.5").forEach { assertNotNull(value.copy(radius = it).problem(now), it) }
        listOf("20", "5000").forEach { assertNull(value.copy(radius = it).problem(now), it) }
    }

    @Test fun earlyClosureDoesNotMakeMakeupAvailableBeforeOriginalEnd() {
        val value = task()
        assertFalse(value.canRequestMakeup(now))
        assertTrue(value.canRequestMakeup(now.plusSeconds(3600)))
        assertFalse(value.copy(endsAt = "invalid").canRequestMakeup(now.plusSeconds(3600)))
        assertFalse(value.copy(status = "PENDING").canRequestMakeup(now.plusSeconds(3600)))
    }

    @Test fun alreadySignedOrPendingRequestsCannotBeSubmittedAgain() {
        val value = task().copy(endsAt = now.minusSeconds(1).toString())
        assertFalse(value.copy(signedByMe = true).canRequestMakeup(now))
        assertFalse(value.copy(myMakeupStatus = "PENDING").canRequestMakeup(now))
        assertTrue(value.copy(myMakeupStatus = "REJECTED").canRequestMakeup(now))
    }

    @Test fun managerProjectionDisappearsOnRoleLoss() {
        val value = task()
        assertEquals(1, visibleCheckInRecords(value, "").size)
        assertEquals(2, visibleMakeupRequests(value, "", "ALL").size)
        val downgraded = value.copy(canManage = false)
        assertTrue(visibleCheckInRecords(downgraded, "").isEmpty())
        assertTrue(visibleMakeupRequests(downgraded, "", "ALL").isEmpty())
        assertFalse(canDecideMakeup(downgraded, "pending"))
    }

    @Test fun searchesUseNamesAndDecisionRequiresCurrentPendingRequest() {
        val value = task()
        assertEquals(listOf("a"), visibleCheckInRecords(value, " A ").map { it.userId })
        assertEquals(listOf("pending"), visibleMakeupRequests(value, "B", "PENDING").map { it.id })
        assertTrue(visibleMakeupRequests(value, "定位异常", "ALL").isEmpty())
        assertTrue(canDecideMakeup(value, "pending"))
        assertFalse(canDecideMakeup(value, "approved"))
        assertFalse(canDecideMakeup(value, "unknown"))
        assertFalse(canDecideMakeup(null, "pending"))
    }
}
