package com.haochat.mobile.group

import com.haochat.mobile.MainUiState
import com.haochat.mobile.SelectedChat
import com.haochat.mobile.model.*
import java.io.IOException
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Test
import kotlin.test.*

class GroupCandidatesControllerTest {
    private val account = Session("tenant", "user", "成员", "MEMBER", "test-a", "", "", "")
    private val state = MutableStateFlow(MainUiState(session = account))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val expired = mutableListOf<Throwable>()
    private fun result(name: String = "current") = GroupCandidates(
        listOf(DirectoryMember(name, name, name, null, "ACTIVE"), DirectoryMember("disabled", "disabled", "停用", null, "DISABLED")),
        listOf(GroupTemplate("template", "项目模板", "PROJECT", "", false, "ALL_MEMBERS")),
    )
    private fun controller(read: suspend (String?, Boolean) -> GroupCandidates = { _, _ -> result() }) =
        GroupCandidatesController(scope, state, read, expired::add)

    @After fun stop() = scope.cancel()

    @Test fun createDialogReceivesActiveCandidatesAndTemplatesWhileInviteDoesNot() {
        val modes = mutableListOf<Boolean>()
        val controller = controller { _, creating -> modes.add(creating); result() }
        controller.enter()
        assertEquals(listOf("current"), state.value.groupCandidates.map { it.id })
        assertEquals(1, state.value.groupTemplates.size)
        state.value = state.value.copy(selectedChat = SelectedChat("group", "群", true, ""), groupInfoOpen = true)
        controller.enter()
        assertTrue(state.value.groupTemplates.isEmpty())
        assertEquals(listOf(true, false), modes)
        assertTrue(controller.ready)
    }

    @Test fun changingDepartmentClearsOldCandidatesAndFailureIsNotEmptySuccess() {
        val deferred = CompletableDeferred<GroupCandidates>()
        val controller = controller { department, _ -> if (department == null) result() else deferred.await() }
        controller.enter()
        controller.selectDepartment("department")
        assertTrue(state.value.groupCandidatesLoading)
        assertTrue(state.value.groupCandidates.isEmpty())
        assertFalse(controller.ready)
        deferred.completeExceptionally(IOException("sensitive diagnostics"))
        assertFalse(state.value.groupCandidatesLoading)
        assertNotNull(state.value.groupCandidatesError)
        assertFalse(state.value.groupCandidatesError!!.contains("sensitive"))
        assertFalse(controller.ready)
    }

    @Test fun staleSameDepartmentResponseCannotOverwriteRetry() = runBlocking<Unit> {
        val deferred = CompletableDeferred<GroupCandidates>()
        var reads = 0
        val controller = controller { _, _ -> if (++reads == 1) withContext(NonCancellable) { deferred.await() } else result("retry") }
        controller.enter()
        controller.selectDepartment(null)
        deferred.complete(result("old"))
        assertEquals(listOf("retry"), state.value.groupCandidates.map { it.id })
        assertTrue(controller.ready)
    }

    @Test fun closingAndReopeningTheSameDialogInvalidatesOldReadAndCallback() = runBlocking<Unit> {
        val deferred = CompletableDeferred<GroupCandidates>()
        var reads = 0
        val controller = controller { _, _ -> if (++reads == 1) withContext(NonCancellable) { deferred.await() } else result("new visit") }
        controller.enter()
        val guard = controller.callbackGuard()
        controller.close()
        assertTrue(state.value.groupCandidates.isEmpty())
        controller.enter()
        deferred.complete(result("old visit"))
        assertFalse(guard())
        assertEquals(listOf("new visit"), state.value.groupCandidates.map { it.id })
    }

    @Test fun oldAccountFailureDoesNotExpireNewLogin() = runBlocking<Unit> {
        val deferred = CompletableDeferred<GroupCandidates>()
        var reads = 0
        val controller = controller { _, _ -> if (++reads == 1) withContext(NonCancellable) { deferred.await() } else result("new account") }
        controller.enter()
        state.value = state.value.copy(session = account.copy(accessToken = "test-b"))
        controller.enter()
        deferred.completeExceptionally(ApiException(401, null, "old login"))
        assertTrue(expired.isEmpty())
        assertEquals(listOf("new account"), state.value.groupCandidates.map { it.id })
        assertNull(state.value.groupCandidatesError)
    }

    @Test fun switchedGroupCannotReceivePreviousGroupInviteCandidates() = runBlocking<Unit> {
        state.value = state.value.copy(selectedChat = SelectedChat("first", "群一", true, ""), groupInfoOpen = true)
        val deferred = CompletableDeferred<GroupCandidates>()
        val controller = controller { _, _ -> withContext(NonCancellable) { deferred.await() } }
        controller.enter()
        state.value = state.value.copy(selectedChat = SelectedChat("second", "群二", true, ""))
        deferred.complete(result("old group"))
        assertTrue(state.value.groupCandidates.isEmpty())
        assertFalse(controller.ready)
        controller.selectDepartment("next")
        assertFalse(state.value.groupCandidatesLoading)
    }

    @Test fun forbiddenCandidatesAreHiddenAndExplicitRetryRecovers() {
        var fail = true
        val controller = controller { _, _ -> if (fail) throw ApiException(403, null, "details") else result() }
        controller.enter()
        assertTrue(state.value.groupCandidates.isEmpty())
        assertNotNull(state.value.groupCandidatesError)
        fail = false
        controller.selectDepartment(null)
        assertTrue(controller.ready)
        assertNull(state.value.groupCandidatesError)
    }

    @Test fun noSessionOrNonGroupChatCannotOpenCandidates() {
        var reads = 0
        val controller = controller { _, _ -> reads++; result() }
        state.value = MainUiState()
        controller.enter()
        state.value = MainUiState(session = account, selectedChat = SelectedChat("direct", "单聊", false, ""))
        controller.enter()
        assertEquals(0, reads)
        assertFalse(controller.ready)
    }
}
