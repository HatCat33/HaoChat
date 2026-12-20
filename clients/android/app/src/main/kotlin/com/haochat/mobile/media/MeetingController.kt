package com.haochat.mobile.media

import com.haochat.mobile.MainUiState
import com.haochat.mobile.messaging.TimelineVisit
import com.haochat.mobile.model.*
import com.haochat.mobile.ui.RtcMeetingParticipantUi
import com.haochat.mobile.ui.RtcMeetingUiState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

data class MeetingDirectory(
    val groupId: String, val members: List<GroupMember> = emptyList(),
    val loading: Boolean = true, val error: String? = null,
)

internal fun MeetingDirectory.invitees(self: String, selection: Set<String>): List<GroupMember>? {
    if (loading || error != null || selection.size !in 1..499 || self in selection || "" in selection) return null
    val selected = members.filter { it.userId in selection }
    return selected.takeIf { it.size == selection.size && it.map(GroupMember::userId).toSet() == selection }
}

internal fun RtcMeeting.visibleTo(group: String, self: String): Boolean =
    groupId == group && state in setOf("LOBBY", "ACTIVE") &&
        participants.map { it.userId }.distinct().size == participants.size &&
        participants.any { it.userId == self && it.status in setOf("INVITED", "LEFT", "JOINED") }

internal class MeetingController(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<MainUiState>,
    private val list: suspend (String) -> List<RtcMeeting>,
    private val members: suspend (String) -> List<GroupMember>,
    private val create: suspend (String, String, List<String>) -> RtcMeeting,
    private val command: suspend (RtcMeeting, String, String?, String?) -> RtcMeeting,
    private val expired: (Throwable) -> Unit,
) {
    private var generation = 0L
    private var loading: Job? = null

    fun close() {
        generation++
        loading?.cancel()
        state.value = state.value.copy(meetingDirectory = null, rtcMeetings = emptyList(),
            rtcMeeting = null, rtcMeetingModel = null, meetingWriting = false)
    }

    fun open() {
        val visit = TimelineVisit.capture(state.value) ?: return
        val group = visit.key.id
        if (!visit.key.group || state.value.meetingWriting || state.value.rtcCall != null) return
        val self = state.value.session?.userId ?: return
        close()
        val ticket = generation
        fun active() = ticket == generation && visit.current(state.value)
        state.value = state.value.copy(meetingDirectory = MeetingDirectory(group))
        loading = scope.launch {
            try {
                val (meetings, people) = coroutineScope {
                    val roster = async { members(group) }
                    list(group) to roster.await()
                }
                if (!active()) return@launch
                check(people.count { it.userId == self } == 1 && people.distinctBy { it.userId }.size == people.size)
                val available = meetings.filter { it.visibleTo(group, self) }.distinctBy { it.id }
                state.value = state.value.copy(rtcMeetings = available,
                    meetingDirectory = MeetingDirectory(group, people.filterNot { it.userId == self }, false))
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                if (!active()) return@launch
                if (failure is ApiException && failure.status == 401) return@launch expired(failure)
                state.value = state.value.copy(meetingDirectory = MeetingDirectory(group, loading = false,
                    error = "无法读取群会议，请检查网络、群成员资格与企业会议设置。"))
            }
        }
    }

    fun choose(meeting: RtcMeeting) {
        val current = state.value
        val directory = current.meetingDirectory ?: return
        val self = current.session?.userId ?: return
        if (current.meetingWriting || current.rtcMeeting != null || directory.loading || directory.error != null ||
            current.selectedChat?.id != directory.groupId || current.selectedChat.group.not() ||
            current.rtcMeetings.none { it === meeting } || !meeting.visibleTo(directory.groupId, self)) return
        enter(meeting, self)
    }

    fun schedule(directory: MeetingDirectory, title: String, selection: Set<String>) {
        val current = state.value
        if (current.meetingDirectory !== directory || title.trim().length !in 1..160 ||
            directory.groupId != current.selectedChat?.id || current.rtcMeeting != null) return
        val people = directory.invitees(current.session?.userId ?: return, selection) ?: return
        write(null, "create") { create(directory.groupId, title.trim(), people.map { it.userId }) }
    }

    fun act(action: String, target: String? = null) {
        val current = state.value
        if (current.rtcMeeting?.requiresRefresh != false || current.meetingDirectory?.error != null) return
        val model = current.rtcMeetingModel ?: return
        val self = current.session?.userId ?: return
        val me = model.participants.singleOrNull { it.userId == self } ?: return
        val operation = when (action) {
            "join" -> if (!model.locked && me.status in setOf("INVITED", "LEFT")) "join" else return
            "leave" -> if (me.status == "JOINED") "leave" else return
            else -> {
                if (action !in setOf("MUTE", "ALLOW_SPEAKING", "DENY_SPEAKING", "MAKE_CO_HOST", "REMOVE") ||
                    me.role !in setOf("HOST", "CO_HOST") || me.status != "JOINED" || target == self) return
                val person = model.participants.singleOrNull { it.userId == target } ?: return
                if (person.role == "HOST" || person.status == "REMOVED" ||
                    action == "MAKE_CO_HOST" && person.role != "MEMBER") return
                "govern"
            }
        }
        write(model, operation) { command(model, operation, target, action) }
    }

    private fun write(previous: RtcMeeting?, operation: String, send: suspend () -> RtcMeeting) {
        val visit = TimelineVisit.capture(state.value) ?: return
        val self = state.value.session?.userId ?: return
        if (!visit.key.group || state.value.meetingWriting || state.value.rtcCall != null ||
            previous != null && !previous.visibleTo(visit.key.id, self)) return
        val ticket = ++generation
        fun active() = generation == ticket && visit.current(state.value)
        state.value = state.value.copy(meetingWriting = true)
        scope.launch {
            try {
                if (!active()) return@launch
                val reply = send()
                if (!active()) return@launch
                check(reply.groupId == visit.key.id && (previous == null ||
                    reply.id == previous.id && reply.version >= previous.version))
                if (reply.state != "ENDED" && operation in setOf("join", "leave")) {
                    val expected = if (operation == "join") "JOINED" else "LEFT"
                    check(reply.participants.singleOrNull { it.userId == self }?.status == expected)
                }
                if (operation == "leave" || reply.state == "ENDED") close() else {
                    check(reply.visibleTo(visit.key.id, self))
                    enter(reply, self)
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                if (!active()) return@launch
                if (failure is ApiException && failure.status in setOf(401, 403, 404)) {
                    close()
                    expired(failure)
                    return@launch
                }
                val warning = if (failure is ApiException && failure.status == 409)
                    "操作未完成，请核对会议版本、人数限制及主持人安排，并刷新。"
                else "未确认操作结果，请刷新会议列表核对，避免重复提交。"
                state.value = state.value.copy(rtcMeeting = state.value.rtcMeeting?.copy(message = warning, requiresRefresh = true),
                    meetingDirectory = state.value.meetingDirectory?.copy(error = warning))
            } finally {
                if (active()) state.value = state.value.copy(meetingWriting = false)
            }
        }
    }

    private fun enter(meeting: RtcMeeting, user: String) {
        val self = meeting.participants.single { it.userId == user }
        state.value = state.value.copy(rtcMeetingModel = meeting, rtcMeeting = RtcMeetingUiState(
            meeting.id, meeting.title, meeting.state, meeting.locked, self.role,
            meeting.participants.filterNot { it.status == "REMOVED" }.map { participant -> RtcMeetingParticipantUi(
                participant.userId, participant.displayName, participant.role, participant.status == "JOINED",
                participant.microphoneMuted, participant.speakingAllowed, participant.cameraEnabled,
                participant.screenSharing, activeSpeaker = false,
            ) }, screenShareAvailable = false, inLobby = self.status != "JOINED",
            recordingState = meeting.recordingState, weakNetwork = false,
            message = "当前仅支持会议管理，语音、视频和屏幕共享暂不可用。",
        ))
    }
}
