package com.haochat.mobile.group

import com.haochat.mobile.model.*
import java.time.Instant
import org.junit.Test
import kotlin.test.*

class GroupTaskRulesTest {
    private val now = Instant.parse("2026-12-18T16:00:00Z")
    private fun poll() = GroupPoll("poll", "group", "owner", "管理员", "项目 Review", "方案 A", "SINGLE", 1,
        false, "OPEN", now.plusSeconds(60).toString(), null, 0, false,
        listOf(GroupPollOption("a", "A", 0, 0, false), GroupPollOption("b", "B", 1, 0, false)))
    private fun collection() = CollectionTask("collection", "group", "owner", "管理员", "项目资料", "进度更新", "OPEN",
        now.plusSeconds(60).toString(), null, 0, 5, false, null, emptyList(), emptyList())
    private fun checkIn() = GroupCheckIn("check", "group", "owner", "管理员", "现场签到", "现场核验", null, null, 200,
        "OPEN", now.minusSeconds(60).toString(), now.plusSeconds(60).toString(), null, 0, 5, false, null, null, null,
        false, emptyList(), emptyList())

    @Test fun voteReviewNeverDependsOnHiddenCountsAndRejectsUnchangedSelections() {
        val ballot = poll().copy(resultsVisible = false, anonymous = true,
            options = poll().options.map { it.copy(voteCount = null, selectedByMe = it.id == "a") })
        assertNull(ballot.voteSelection(setOf("a"), now))
        assertNull(ballot.voteSelection(setOf("a", "b"), now))
        assertNull(ballot.voteSelection(setOf("missing"), now))
        assertEquals(listOf("b"), ballot.voteSelection(setOf("b"), now))
        assertNull(ballot.voteSelection(setOf("b"), now.plusSeconds(60)))
        assertNull(ballot.copy(options = ballot.options + ballot.options.last()).voteSelection(setOf("b"), now))
    }

    @Test fun multipleVotesFollowServerOrderEvenWhenSelectedInReverse() {
        val multi = poll().copy(pollType = "MULTIPLE", maxChoices = 2)
        assertEquals(listOf("a", "b"), multi.voteSelection(linkedSetOf("b", "a"), now))
        assertNull(multi.voteSelection(emptySet(), now))
        assertNull(multi.copy(maxChoices = 1).voteSelection(setOf("b", "a"), now))
    }

    private val field = CollectionField("id", "cost", "金额", "NUMBER", true, 0)
    private val own = CollectionSubmission("s", "me", "本人", mapOf("cost" to "50", "unknown" to "omit"), "t", "t")

    @Test fun collectionReviewOnlyPrefillsOwnDeclaredFields() {
        val task = collection().copy(fields = listOf(field), mySubmission = own)
        assertEquals(mapOf("cost" to "50"), task.editableAnswers("me"))
        assertNull(task.editableAnswers("other"))
        assertNull(task.reviewAnswers(mapOf("cost" to "50"), "me"))
        assertNull(task.reviewAnswers(mapOf("cost" to "invalid"), "me"))
        assertEquals(mapOf("cost" to "51"), task.reviewAnswers(mapOf("cost" to " 51 ", "extra" to "x"), "me"))
        assertNull(task.copy(fields = listOf(field, field)).editableAnswers("me"))
    }

    @Test fun refreshDoesNotConfuseAnotherMembersProgressWithOwnChanges() {
        val task = collection().copy(fields = listOf(field), mySubmission = own)
        assertTrue(task.copy(submittedCount = 4).matchesDraft(task, "me"))
        assertFalse(task.copy(groupId = "another").matchesDraft(task, "me"))
        assertFalse(task.copy(mySubmission = own.copy(updatedAt = "other")).matchesDraft(task, "me"))
        assertFalse(task.copy(fields = listOf(field.copy(label = "变更"))).matchesDraft(task, "me"))
        assertFalse(task.matchesDraft(task, "another"))
    }

    @Test fun exactDeadlineClosesOpenPollAndCollectionWithoutNetwork() {
        assertEquals(GroupTaskPhase.ACTIVE, poll().taskView(now.plusSeconds(59)).phase)
        assertEquals(GroupTaskPhase.FINISHED, poll().taskView(now.plusSeconds(60)).phase)
        assertFalse(poll().taskView(now.plusSeconds(60)).needsMyAction)
        assertEquals(GroupTaskPhase.FINISHED, collection().taskView(now.plusSeconds(60)).phase)
        assertFalse(collection().taskView(now.plusSeconds(60)).needsMyAction)
    }

    @Test fun invalidDatesAndUnknownStatesNeverPermitSubmission() {
        assertEquals(GroupTaskPhase.UNKNOWN, poll().copy(closesAt = "bad").taskView(now).phase)
        assertEquals(GroupTaskPhase.UNKNOWN, collection().copy(dueAt = "").taskView(now).phase)
        assertEquals(GroupTaskPhase.UNKNOWN, poll().copy(status = "DRAFT").taskView(now).phase)
        assertEquals(GroupTaskPhase.UNKNOWN, checkIn().copy(startsAt = "").taskView(now).phase)
        assertEquals(GroupTaskPhase.UNKNOWN, checkIn().copy(startsAt = now.plusSeconds(90).toString()).taskView(now).phase)
    }

    @Test fun pendingCheckInRequiresFreshServerProjectionAtStartBoundary() {
        val task = checkIn().copy(status = "PENDING", startsAt = now.toString())
        assertEquals(GroupTaskPhase.UPCOMING, task.taskView(now.minusSeconds(1)).phase)
        assertFalse(task.taskView(now.minusSeconds(1)).needsMyAction)
        assertEquals(GroupTaskPhase.REFRESH_REQUIRED, task.taskView(now).phase)
        assertFalse(task.taskView(now).needsMyAction)
        assertEquals(GroupTaskPhase.ACTIVE, task.copy(status = "OPEN").taskView(now).phase)
        assertEquals(GroupTaskPhase.FINISHED, task.taskView(now.plusSeconds(60)).phase)
    }

    @Test fun earlyClosedCheckInOnlyOffersMakeupAfterOriginalEnd() {
        val task = checkIn().copy(status = "CLOSED")
        assertEquals(GroupTaskPhase.CLOSED, task.taskView(now).phase)
        assertFalse(task.taskView(now).needsMyAction)
        assertTrue(task.taskView(now.plusSeconds(60)).needsMyAction)
        assertFalse(task.copy(myMakeupStatus = "PENDING").taskView(now.plusSeconds(60)).needsMyAction)
        assertFalse(task.copy(signedByMe = true).taskView(now.plusSeconds(60)).needsMyAction)
        assertTrue(task.copy(myMakeupStatus = "REJECTED").taskView(now.plusSeconds(60)).needsMyAction)
    }

    @Test fun ownCompletedTasksRemainActiveButLeaveMyPendingFilter() {
        assertTrue(poll().taskView(now).needsMyAction)
        val voted = poll().copy(options = listOf(poll().options.first().copy(selectedByMe = true)))
        assertFalse(voted.taskView(now).needsMyAction)
        assertTrue(voted.taskView(now).matches(GroupTaskFilter.ACTIVE, ""))
        val submitted = collection().copy(mySubmission = CollectionSubmission("submission", "me", "成员",
            emptyMap(), now.toString(), now.toString()))
        assertFalse(submitted.taskView(now).needsMyAction)
        assertFalse(checkIn().copy(signedByMe = true).taskView(now).needsMyAction)
    }

    @Test fun searchTrimsWhitespaceIsCaseInsensitiveAndDoesNotSearchIdentities() {
        val view = poll().taskView(now)
        assertTrue(view.matches(GroupTaskFilter.ALL, " REVIEW "))
        assertTrue(view.matches(GroupTaskFilter.MINE, "方案"))
        assertFalse(view.matches(GroupTaskFilter.ALL, "管理员"))
        assertFalse(view.matches(GroupTaskFilter.FINISHED, "Review"))
        assertFalse(view.matches(GroupTaskFilter.ALL, "无匹配"))
    }

    @Test fun unknownPhaseRemainsDiscoverableInAllButNotFinishedOrPending() {
        val view = poll().copy(status = "FUTURE_STATUS").taskView(now)
        assertTrue(view.matches(GroupTaskFilter.ALL, ""))
        assertFalse(view.matches(GroupTaskFilter.MINE, ""))
        assertFalse(view.matches(GroupTaskFilter.FINISHED, ""))
        assertTrue(poll().copy(status = "CLOSED").taskView(now).matches(GroupTaskFilter.FINISHED, ""))
        assertTrue(collection().copy(status = "EXPIRED").taskView(now).matches(GroupTaskFilter.FINISHED, ""))
    }

    @Test fun contradictoryOpenBeforeStartNeverRequestsLocation() {
        val view = checkIn().copy(startsAt = now.plusSeconds(30).toString()).taskView(now)
        assertEquals(GroupTaskPhase.UPCOMING, view.phase)
        assertFalse(view.needsMyAction)
    }
}
