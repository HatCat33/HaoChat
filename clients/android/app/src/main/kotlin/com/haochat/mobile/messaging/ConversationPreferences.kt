package com.haochat.mobile.messaging

import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.Conversation
import com.haochat.mobile.model.GroupConversation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Main-dispatcher owner. Never merge an old preference response as a complete conversation row. */
internal class ConversationPreferences(
    private val state: MutableStateFlow<MainUiState>,
    private val scope: CoroutineScope,
    private val direct: suspend (Conversation, Boolean, Boolean) -> Conversation,
    private val group: suspend (GroupConversation, Boolean, Boolean) -> GroupConversation,
    private val failure: (Throwable) -> Unit,
    private val debounceMillis: Long = 500,
) {
    private val locks = mutableMapOf<ChatKey, Mutex>()
    private val timers = mutableMapOf<ChatKey, Job>()
    private val changes = mutableMapOf<ChatKey, Long>()
    private val dirty = mutableSetOf<ChatKey>()
    private val committed = mutableMapOf<ChatKey, Long>()
    private var serial = 0L
    private var sessionEpoch = 0L

    fun reset() {
        sessionEpoch++
        timers.values.toList().forEach(Job::cancel)
        timers.clear()
        locks.clear()
        dirty.clear()
        changes.clear()
        committed.clear()
    }

    fun revision(key: ChatKey) = changes[key] ?: 0L
    fun beforeRefresh() = serial

    fun mergeDirect(rows: List<Conversation>, since: Long): List<Conversation> {
        val local = state.value.conversations.associateBy { it.id }
        return rows.map { remote ->
            val key = ChatKey(remote.id, false)
            val current = local[remote.id] ?: return@map remote
            val protect = (committed[key] ?: 0L) > since
            remote.copy(
                pinned = if (protect) current.pinned else remote.pinned,
                muted = if (protect) current.muted else remote.muted,
                draft = if (protect || key in dirty) current.draft else remote.draft,
            )
        }
    }

    fun mergeGroups(rows: List<GroupConversation>, since: Long): List<GroupConversation> {
        val local = state.value.groups.associateBy { it.id }
        return rows.map { remote ->
            val key = ChatKey(remote.id, true)
            val current = local[remote.id] ?: return@map remote
            val protect = (committed[key] ?: 0L) > since
            remote.copy(
                pinned = if (protect) current.pinned else remote.pinned,
                muted = if (protect) current.muted else remote.muted,
                draft = if (protect || key in dirty) current.draft else remote.draft,
            )
        }
    }

    fun edit(key: ChatKey, draft: String, immediate: Boolean = false) {
        val now = state.value
        if (now.session == null || !key.matches(now)) return
        timers.remove(key)?.cancel()
        val change = ++serial
        changes[key] = change
        dirty += key
        state.value = now.copy(
            selectedChat = now.selectedChat?.copy(draft = draft),
            groups = if (!key.group) now.groups else now.groups.map { if (it.id == key.id) it.copy(draft = draft) else it },
            conversations = if (key.group) now.conversations else now.conversations.map {
                if (it.id == key.id) it.copy(draft = draft) else it
            },
            failedDrafts = now.failedDrafts - key.slot,
        )
        if (immediate) {
            persist(key)
        } else {
            timers[key] = scope.launch {
                delay(debounceMillis)
                if (change == revision(key) && state.value.session === now.session) {
                    timers.remove(key)
                    if (key in dirty) persist(key)
                }
            }
        }
    }

    fun persist(key: ChatKey, pinned: Boolean? = null, muted: Boolean? = null) {
        val account = state.value.session ?: return
        val epoch = sessionEpoch
        fun current() = state.value.session === account && epoch == sessionEpoch
        val lock = locks.getOrPut(key) { Mutex() }
        scope.launch {
            lock.withLock {
                if (!current()) return@withLock
                val change = revision(key)
                try {
                    if (key.group) {
                        val item = state.value.groups.firstOrNull { it.id == key.id } ?: return@withLock
                        val result = group(item, pinned ?: item.pinned, muted ?: item.muted)
                        if (!current()) return@withLock
                        check(result.id == key.id) { "群偏好保存结果不匹配" }
                        state.value = state.value.copy(groups = state.value.groups.map {
                            if (it.id == key.id) it.copy(pinned = result.pinned, muted = result.muted) else it
                        })
                    } else {
                        val item = state.value.conversations.firstOrNull { it.id == key.id } ?: return@withLock
                        val result = direct(item, pinned ?: item.pinned, muted ?: item.muted)
                        if (!current()) return@withLock
                        check(result.id == key.id) { "会话偏好保存结果不匹配" }
                        state.value = state.value.copy(conversations = state.value.conversations.map {
                            if (it.id == key.id) it.copy(pinned = result.pinned, muted = result.muted) else it
                        })
                    }
                    committed[key] = ++serial
                    if (change == revision(key)) {
                        dirty -= key
                        state.value = state.value.copy(failedDrafts = state.value.failedDrafts - key.slot)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (current()) {
                        if (key in dirty && change == revision(key)) {
                            state.value = state.value.copy(failedDrafts = state.value.failedDrafts + key.slot)
                        }
                        failure(e)
                    }
                }
            }
        }
    }
}
