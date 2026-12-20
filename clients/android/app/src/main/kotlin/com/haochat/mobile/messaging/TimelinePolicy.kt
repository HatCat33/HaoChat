package com.haochat.mobile.messaging

import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.ChatMessage
import com.haochat.mobile.model.RealtimeEvent

internal data class ChatKey(val id: String, val group: Boolean) {
    val slot get() = if (group) "group:$id" else "direct:$id"

    fun matches(state: MainUiState) = state.selectedChat?.let { it.id == id && it.group == group } == true

    fun readable(state: MainUiState): Boolean = matches(state) && state.session != null && !state.restoringSession &&
        !state.offlineMessages && !state.catchUpPending && !state.catchUpRunning && !state.messageDiscoveryOpen && state.history == null &&
        !state.notificationsOpen && !state.approvalsOpen && !state.attendanceOpen && !state.devicesOpen &&
        !state.fileLibraryOpen && !state.announcementsOpen && !state.groupInfoOpen && !state.groupPollsOpen &&
        !state.groupCheckInsOpen && !state.collectionTasksOpen && !state.businessSpacesOpen &&
        state.selectedDirectoryMember == null && state.voiceDraft == null && !state.voiceRecording &&
        !state.documentCenterOpen && !state.adminWorkspaceOpen && !state.rtcHistoryOpen &&
        state.rtcCall == null && state.meetingDirectory == null && state.rtcMeeting == null && state.rtcPreflight == null
}

internal fun RealtimeEvent.messageKey(): ChatKey? {
    val id = targetId?.takeIf(String::isNotBlank) ?: return null
    return when {
        type.startsWith("group.message.") -> ChatKey(id, true)
        type.startsWith("message.") -> ChatKey(id, false)
        else -> null
    }
}

/** A revision invalidates both in-flight pages and the previous offline snapshot immediately. */
internal class TimelineRevisions {
    // Above this threshold syncChat replaces the window instead of issuing one request per edit.
    private val incrementalLimit = 8
    private val versions = mutableMapOf<ChatKey, Long>()
    private val stale = mutableSetOf<ChatKey>()
    private val changed = mutableMapOf<ChatKey, MutableSet<Long>>()
    private var counter = 0L

    fun version(key: ChatKey): Long = versions[key] ?: 0L

    fun invalidate(key: ChatKey, sequence: Long? = null): Long {
        versions[key] = ++counter
        stale += key
        if (sequence != null && sequence > 0) {
            val sequences = changed.getOrPut(key) { linkedSetOf() }
            if (sequences.size <= incrementalLimit) sequences += sequence
        } else changed.remove(key)
        return counter
    }

    fun pending(key: ChatKey): Set<Long> = changed[key]?.toSet().orEmpty()

    fun needsFullSync(key: ChatKey): Boolean = (changed[key]?.size ?: 0) > incrementalLimit

    fun snapshotSaved(key: ChatKey, version: Long) {
        if (version == version(key)) {
            stale -= key
            changed.remove(key)
        }
    }

    fun mayRestore(key: ChatKey, version: Long): Boolean = version(key) == version && key !in stale

    fun clear() {
        versions.clear()
        stale.clear()
        changed.clear()
    }
}

internal fun ChatMessage.redactedIfRecalled(): ChatMessage = if (recalledAt == null) this else
    copy(content = "", fileId = null, mentionedUserIds = emptyList(), mentionAll = false,
        replyToMessageId = null, voiceDurationSeconds = null, important = false)
