package com.haochat.mobile.messaging

import com.haochat.mobile.model.ChatMessage
import com.haochat.mobile.model.Conversation
import com.haochat.mobile.model.GroupConversation
import com.haochat.mobile.network.HaoChatApi
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

internal fun historyStart(last: Long, unread: Long, focused: Boolean): Long =
    if (focused || last <= 100L) 0 else (last - maxOf(unread, 100L)).coerceAtLeast(0)

/** One user intent keeps the same id across process death, timeouts and explicit retries. */
data class PendingText(
    val target: String, val group: Boolean, val text: String, val reply: String?,
    val important: Boolean, val mentions: List<String>, val everyone: Boolean, val reason: String?,
    val id: String = UUID.randomUUID().toString(),
) {
    fun encode(): String = JSONObject().put("target", target).put("group", group).put("text", text)
        .put("reply", reply).put("important", important).put("mentions", JSONArray(mentions))
        .put("everyone", everyone).put("reason", reason).put("id", id).toString()

    override fun toString() = "PendingText(redacted)"

    suspend fun send(api: HaoChatApi): ChatMessage = if (group) {
        api.sendGroupMessage(target, text, reply, important, mentions, everyone, reason, id)
    } else api.sendMessage(target, text, reply, important, reason, id)

    companion object {
        fun decode(value: String): PendingText = with(JSONObject(value)) {
            val mentions = getJSONArray("mentions")
            PendingText(getString("target"), getBoolean("group"), getString("text"),
                if (isNull("reply")) null else getString("reply"), getBoolean("important"),
                List(mentions.length()) { mentions.getString(it) }, getBoolean("everyone"),
                if (isNull("reason")) null else getString("reason"), getString("id"))
        }
    }
}

internal fun directIndex(items: List<Conversation>) = JSONArray().apply {
    items.take(100).forEach { item ->
        put(JSONObject().put("id", item.id).put("peerUserId", item.peerUserId).put("peerDisplayName", item.title)
            .put("lastSequence", item.lastSequence).put("latestCreatedAt", item.latestCreatedAt)
            .put("peerMemberType", item.peerMemberType).put("peerBlocked", item.peerBlocked)
            .put("pinned", item.pinned).put("muted", item.muted))
    }
}.toString()

internal fun groupIndex(items: List<GroupConversation>) = JSONArray().apply {
    items.take(100).forEach { item ->
        put(JSONObject().put("id", item.id).put("name", item.title).put("role", "MEMBER")
            .put("lastSequence", item.lastSequence).put("latestCreatedAt", item.latestCreatedAt)
            .put("pinned", item.pinned).put("muted", item.muted).put("memberListVisibility", "NONE"))
    }
}.toString()

internal fun cachedMessages(messages: List<ChatMessage>): String = JSONArray().apply {
    messages.takeLast(60).forEach { item ->
        put(JSONObject().put("id", item.id).put("conversationId", item.conversationId)
            .put("senderUserId", item.senderUserId).put("sequence", item.sequence)
            .put("content", if (item.recalledAt == null) item.content else "")
            .put("messageType", item.messageType).put("createdAt", item.createdAt)
            .put("recalledAt", item.recalledAt).put("editedAt", item.editedAt)
            .put("fileId", if (item.recalledAt == null) item.fileId else null)
            .put("senderDisplayName", item.senderDisplayName).put("replyToMessageId", item.replyToMessageId)
            .put("important", item.important).put("mentionAll", item.mentionAll)
            .put("mentionedUserIds", JSONArray(item.mentionedUserIds))
            .put("voiceDurationSeconds", item.voiceDurationSeconds).put("heardByMe", item.heardByMe))
    }
}.toString()
