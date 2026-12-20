package com.haochat.mobile.media

import com.haochat.mobile.MainUiState
import com.haochat.mobile.SelectedChat
import com.haochat.mobile.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import kotlin.test.*

class MeetingControllerTest {
    private val account = Session("t", "self", "name", "MEMBER", "", "", "", "")
    private val people = listOf(GroupMember("self", "one", "本人", "OWNER"), GroupMember("a", "two", "甲", "MEMBER"))
    private val participant = RtcMeetingParticipant("self", "本人", "HOST", "INVITED", null, true, true, false, false)
    private val meeting = RtcMeeting("m", "g", "例会", "LOBBY", false, 1, 1, "DISABLED",
        listOf(participant, participant.copy(userId = "a", role = "MEMBER")))
    private val state = MutableStateFlow(MainUiState(session = account, selectedChat = SelectedChat("g", "群", true, "")))
    private var creates = 0
    private var commands = 0
    private var response = meeting
    private var listing: suspend () -> List<RtcMeeting> = { emptyList() }
    private var fail = false
    private fun CoroutineScope.controller() = MeetingController(this, state, { listing() }, { people },
        { group, title, ids ->
            creates++
            assertEquals("g", group)
            assertEquals("例会", title)
            assertEquals(listOf("a"), ids)
            meeting
        }, { _, _, _, _ ->
            commands++
            if (fail) throw java.io.IOException()
            response
        }, { error("unexpected") })

    @Test fun listingCreatesNothingAndExplicitCreationDoesNotJoin() = runBlocking {
        val controller = controller()
        controller.open()
        advance()
        val directory = requireNotNull(state.value.meetingDirectory)
        assertEquals(0, creates)
        assertNull(state.value.rtcMeeting)
        controller.schedule(directory, "  ", setOf("a"))
        controller.schedule(directory, "例会", setOf("self"))
        controller.schedule(directory, "例会", emptySet())
        assertFalse(state.value.meetingWriting)
        controller.schedule(directory, "例会", setOf("a"))
        controller.schedule(directory, "例会", setOf("a"))
        advance()
        assertEquals(1, creates)
        assertTrue(state.value.rtcMeeting!!.inLobby)
        controller.close()
        assertEquals(0, commands)
    }

    @Test fun oldGroupVisitCannotRestoreDirectoryOrSubmit() = runBlocking {
        val pending = CompletableDeferred<List<RtcMeeting>>()
        listing = { withContext(NonCancellable) { pending.await() } }
        val controller = controller()
        controller.open()
        advance()
        controller.close()
        state.value = state.value.copy(session = account.copy(), timelineVisit = 2)
        pending.complete(listOf(meeting))
        advance()
        assertNull(state.value.meetingDirectory)
        assertTrue(state.value.rtcMeetings.isEmpty())
    }

    @Test fun filtersByGroupMembershipAndTerminalState() = runBlocking {
        listing = { listOf(meeting, meeting.copy(id = "2", groupId = "other"),
            meeting.copy(id = "3", state = "ENDED"), meeting.copy(id = "4", participants = emptyList()),
            meeting.copy(id = "5", participants = listOf(participant.copy(status = "REMOVED")))) }
        val controller = controller()
        controller.open()
        advance()
        assertEquals(listOf(meeting), state.value.rtcMeetings)
        controller.choose(meeting.copy())
        assertNull(state.value.rtcMeeting)
        controller.choose(meeting)
        assertNotNull(state.value.rtcMeeting)
        controller.act("leave")
        assertEquals(0, commands)
    }

    @Test fun failedLeavePreservesMeetingAndSelfGovernanceIsBlocked() = runBlocking {
        response = meeting.copy(state = "ACTIVE", participants = meeting.participants.map { it.copy(status = "JOINED") })
        listing = { listOf(response) }
        val controller = controller()
        controller.open()
        advance()
        controller.choose(response)
        controller.act("REMOVE", "self")
        controller.act("UNKNOWN", "a")
        assertFalse(state.value.meetingWriting)
        fail = true
        controller.act("leave")
        controller.act("leave")
        advance()
        assertEquals(1, commands)
        assertNotNull(state.value.rtcMeeting)
        assertFalse(state.value.meetingWriting)
    }

    @Test fun unconfirmedLeaveBlocksRepeatsUntilNewListing() = runBlocking {
        response = meeting.copy(state = "ACTIVE", participants = meeting.participants.map { it.copy(status = "JOINED") })
        listing = { listOf(response) }
        val controller = controller()
        controller.open()
        advance()
        controller.choose(response)
        controller.act("leave")
        advance()
        assertTrue(state.value.rtcMeeting!!.requiresRefresh)
        controller.choose(response)
        controller.act("leave")
        controller.act("MUTE", "a")
        advance()
        assertEquals(1, commands)
        controller.open()
        advance()
        controller.choose(response)
        assertFalse(state.value.rtcMeeting!!.requiresRefresh)
        response = response.copy(version = 2, participants = response.participants.map {
            if (it.userId == "self") it.copy(status = "LEFT") else it
        })
        controller.act("leave")
        advance()
        assertEquals(2, commands)
        assertNull(state.value.rtcMeeting)
    }

    @Test fun joinRequiresSelfJoinedAndFailureFreezesOldInvitation() = runBlocking {
        listing = { listOf(meeting) }
        val controller = controller()
        controller.open()
        advance()
        controller.choose(meeting)
        controller.act("join")
        advance()
        assertTrue(state.value.rtcMeeting!!.requiresRefresh)
        controller.act("join")
        advance()
        assertEquals(1, commands)
        controller.open()
        advance()
        controller.choose(meeting)
        response = meeting.copy(version = 2, state = "ACTIVE",
            participants = meeting.participants.map { it.copy(status = "JOINED") })
        controller.act("join")
        advance()
        assertEquals(2, commands)
        assertFalse(state.value.rtcMeeting!!.inLobby)
    }

    @Test fun rosterMustBeFreshAndWithinContract() {
        val list = (1..500).map { GroupMember("u$it", "name", "成员", "MEMBER") }
        val directory = MeetingDirectory("g", list, false)
        assertEquals(499, directory.invitees("self", list.take(499).map { it.userId }.toSet())?.size)
        assertNull(directory.invitees("self", list.map { it.userId }.toSet()))
        assertNull(directory.copy(loading = true).invitees("self", setOf("u1")))
        assertNull(directory.invitees("self", setOf("absent")))
    }

    private suspend fun advance() { repeat(8) { yield() } }
}
