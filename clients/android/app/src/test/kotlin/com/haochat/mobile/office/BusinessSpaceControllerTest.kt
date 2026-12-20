package com.haochat.mobile.office

import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import kotlin.test.*

class BusinessSpaceControllerTest {
    private val user = Session("tenant", "me", "", "MEMBER", "", "", "", "")
    private val request = BusinessSpaceJoinRequest("r", "u", "申请人", "PENDING", "reason", "now")
    private val space = BusinessSpace("id", "研发", "", "TENANT", null, "APPROVAL", "ACTIVE", "NONE", null,
        listOf(BusinessSpaceRegion("region", "华北", 0)), listOf(request))
    private val joined = space.copy(membershipStatus = "MEMBER", memberRole = "MEMBER")
    private val admin = joined.copy(memberRole = "ADMIN")
    private val state = MutableStateFlow(MainUiState(session = user))
    private val reads = mutableListOf<CompletableDeferred<List<BusinessSpace>>>()
    private val writes = mutableListOf<SpaceDecision>()
    private val result = CompletableDeferred<BusinessSpace>()
    private val errors = mutableListOf<Throwable>()
    private val controller = BusinessSpaceController(state, CoroutineScope(Dispatchers.Unconfined),
        { CompletableDeferred<List<BusinessSpace>>().also { reads.add(it) }.await() },
        { decision, _ -> writes.add(decision); result.await() }, { errors.add(it) })

    private fun open(value: BusinessSpace): BusinessSpace {
        controller.open()
        reads.last().complete(listOf(value))
        return state.value.businessSpaces.single()
    }

    @Test fun onlyManagersSeePendingApplications() {
        assertTrue(space.visibleTo(user).pendingRequests.isEmpty())
        assertTrue(joined.visibleTo(user).pendingRequests.isEmpty())
        assertEquals(request, admin.visibleTo(user).pendingRequests.single())
        assertEquals(request, space.visibleTo(user.copy(role = "TENANT_ADMIN")).pendingRequests.single())
        assertTrue(admin.copy(pendingRequests = listOf(request.copy(status = "APPROVED")))
            .visibleTo(user).pendingRequests.isEmpty())
    }

    @Test fun searchCombinesScopeAndRegion() {
        val list = listOf(space.visibleTo(user), admin)
        assertEquals(listOf(admin), list.matching(SpaceFilter.REVIEW, " 华北 "))
        assertEquals(listOf(admin), list.matching(SpaceFilter.MEMBER, "研发"))
        assertTrue(list.matching(SpaceFilter.PENDING, "").isEmpty())
        assertTrue(list.matching(SpaceFilter.ALL, "申请人").isEmpty())
    }

    @Test fun actionRulesRespectInvitationStatusAndLength() {
        assertNull(space.copy(joinRule = "INVITE_ONLY").availableAction())
        assertNull(space.copy(status = "DISABLED").availableAction())
        assertNull(admin.availableAction())
        assertEquals(SpaceAction.JOIN, space.copy(joinRule = "OPEN").availableAction())
        assertEquals(SpaceAction.CANCEL, space.copy(membershipStatus = "PENDING").availableAction())
        val apply = SpaceDecision(space, SpaceAction.APPLY)
        assertTrue(apply.valid("文".repeat(500)))
        assertFalse(apply.valid("文".repeat(501)))
        assertFalse(SpaceDecision(admin, SpaceAction.APPROVE, request.copy(reason = "changed")).valid(""))
        assertFalse(SpaceDecision(admin.copy(status = "DISABLED"), SpaceAction.APPROVE, request).valid(""))
    }

    @Test fun leavingRechecksVisibilityWithoutReinsertingResponse() {
        val choice = SpaceDecision(open(joined), SpaceAction.LEAVE)
        repeat(2) { controller.submit(choice, "") }
        controller.refresh()
        assertEquals(1, reads.size)
        assertEquals(1, writes.size)
        result.complete(space)
        assertTrue(state.value.businessSpaces.isEmpty())
        assertTrue(state.value.spacesLoading)
        reads.last().complete(emptyList())
        assertTrue(state.value.businessSpaces.isEmpty())
        assertEquals("已退出空间", state.value.spacesReceipt)
    }

    @Test fun approvalRequiresCurrentSnapshot() {
        val choice = SpaceDecision(open(admin), SpaceAction.APPROVE, request)
        controller.refresh()
        reads.last().complete(listOf(admin))
        controller.submit(choice, "")
        assertTrue(writes.isEmpty())
        controller.submit(choice.copy(space = state.value.businessSpaces.single()), "")
        assertEquals(SpaceAction.APPROVE, writes.single().action)
        result.completeExceptionally(IllegalStateException())
        assertNotNull(state.value.spacesIssue)
        assertTrue(state.value.businessSpaces.isEmpty())
        assertEquals(1, errors.size)
    }

    @Test fun closeWhileWritingDoesNotReplayOrRetainRequest() {
        val choice = SpaceDecision(open(admin), SpaceAction.REJECT, request)
        controller.submit(choice, "")
        controller.close()
        assertTrue(state.value.businessSpaces.single().pendingRequests.isEmpty())
        controller.open()
        assertTrue(state.value.spacesWriting)
        result.complete(admin)
        assertNull(state.value.spacesReceipt)
        assertEquals(2, reads.size)
        reads.last().complete(listOf(admin.copy(pendingRequests = emptyList())))
        assertTrue(state.value.businessSpaces.single().pendingRequests.isEmpty())
    }

    @Test fun changedAccountCannotReceiveOldResult() {
        controller.submit(SpaceDecision(open(space), SpaceAction.APPLY), "reason")
        val next = MainUiState(session = user.copy(userId = "new"))
        state.value = next
        result.complete(joined)
        assertEquals(next, state.value)
    }

    @Test fun earlierLoadCannotOverwriteCurrentFailure() {
        controller.open()
        controller.refresh()
        reads.last().completeExceptionally(IllegalStateException())
        reads.first().complete(listOf(admin))
        assertNotNull(state.value.spacesIssue)
        assertTrue(state.value.businessSpaces.isEmpty())
        assertFalse(state.value.spacesLoading)
    }

    @Test fun wrongSpaceResponseNeverConfirmsOperation() {
        controller.submit(SpaceDecision(open(space), SpaceAction.APPLY), "")
        result.complete(joined.copy(id = "wrong"))
        assertNull(state.value.spacesReceipt)
        assertNotNull(state.value.spacesIssue)
        assertTrue(state.value.businessSpaces.isEmpty())
    }
}
