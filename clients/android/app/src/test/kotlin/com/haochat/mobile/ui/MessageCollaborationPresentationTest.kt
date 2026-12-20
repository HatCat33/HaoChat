package com.haochat.mobile.ui

import com.haochat.mobile.model.ChatMessage
import com.haochat.mobile.model.MessageConfirmation
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MessageCollaborationPresentationTest {
    @Test
    fun `important and edited states remain visible together`() {
        assertEquals(listOf("重要", "已编辑"), messageStatusLabels(message(important = true, edited = true)))
        assertEquals(listOf("已编辑"), messageFooterStatusLabels(message(important = true, edited = true)))
    }

    @Test
    fun `only an unconfirmed recipient can confirm an important live message`() {
        val important = message(important = true)
        assertTrue(canConfirmImportant(important, "recipient", null))
        assertFalse(canConfirmImportant(important, "sender", null))
        assertFalse(canConfirmImportant(important, "recipient", confirmation(confirmed = true)))
        assertFalse(canConfirmImportant(message(), "recipient", null))
    }

    @Test
    fun `confirmation progress is explicit and absent until loaded`() {
        assertEquals(null, confirmationProgress(null))
        assertEquals("2/4 人已确认", confirmationProgress(confirmation(confirmed = false)))
    }

    @Test
    fun `important recipient gets direct confirm and reply without duplicate confirm`() {
        val important = message(important = true)
        assertEquals(listOf("CONFIRM", "REPLY"), directMessageActions(important, "recipient", null))
        assertEquals(emptyList(), directMessageActions(important, "sender", null))
        assertEquals(listOf("REPLY"), directMessageActions(important, "recipient", confirmation(confirmed = true)))
        assertEquals(emptyList(), directMessageActions(message(), "recipient", null))
    }

    @Test
    fun `only the sender can edit text or recall a live message`() {
        val ownText = message()
        assertTrue(canEditMessage(ownText, "sender"))
        assertTrue(canRecallMessage(ownText, "sender"))
        assertFalse(canEditMessage(ownText, "other"))
        assertFalse(canRecallMessage(ownText, "other"))

        val ownFile = ownText.copy(messageType = "FILE")
        assertFalse(canEditMessage(ownFile, "sender"))
        assertTrue(canRecallMessage(ownFile, "sender"))

        val recalled = ownText.copy(recalledAt = "2026-12-05T10:01:00Z")
        assertFalse(canEditMessage(recalled, "sender"))
        assertFalse(canRecallMessage(recalled, "sender"))
    }

    @Test
    fun `message action panel exposes only valid existing operations`() {
        val ownText = message()
        assertEquals(
            listOf("REPLY", "COPY", "FORWARD", "MULTI_SELECT", "FAVORITE", "EDIT", "RECALL"),
            messageActionPresentations(ownText, "sender", favorite = false, replyShownDirectly = false).map { it.id },
        )
        assertEquals(
            listOf("COPY", "FORWARD", "MULTI_SELECT", "FAVORITE"),
            messageActionPresentations(ownText, "other", favorite = true, replyShownDirectly = true).map { it.id },
        )
        assertEquals(
            emptyList(),
            messageActionPresentations(
                ownText.copy(recalledAt = "2026-12-05T10:01:00Z"),
                "sender",
                favorite = false,
                replyShownDirectly = false,
            ),
        )
        assertTrue(messageActionPresentations(ownText, "sender", false, false).last().destructive)
    }

    @Test
    fun `copy and multi select reject recalled content and preserve source order`() {
        val first = message().copy(id = "first", sequence = 1)
        val second = message().copy(id = "second", sequence = 2, messageType = "FILE")
        val recalled = message().copy(id = "recalled", sequence = 3, recalledAt = "2026-12-05T10:01:00Z")
        assertTrue(canCopyMessage(first))
        assertFalse(canCopyMessage(second))
        assertFalse(canCopyMessage(recalled))
        assertFalse(canSelectMessage(recalled))

        var selected = toggleMessageSelection(emptySet(), second)
        selected = toggleMessageSelection(selected, first)
        selected = toggleMessageSelection(selected, recalled)
        assertEquals(listOf("first", "second"), selectedForwardMessages(listOf(second, recalled, first), selected).map { it.id })
        assertTrue(mergedForwardEnabled(listOf(first, second), selected))
        assertEquals("已选择 2 条消息", messageSelectionSummary(listOf(first, second), selected))
        assertEquals(setOf("first"), toggleMessageSelection(selected, second))
    }

    @Test
    fun `multi select enforces the service maximum`() {
        val selected = (1..50).map { "m$it" }.toSet()
        assertEquals(selected, toggleMessageSelection(selected, message().copy(id = "overflow")))
        assertFalse(mergedForwardEnabled(
            (1..51).map { message().copy(id = "m$it", sequence = it.toLong()) },
            (1..51).map { "m$it" }.toSet(),
        ))
    }

    @Test
    fun `message action panel summary avoids internal identifiers`() {
        val mine = messageActionPanelSummary(message(), mine = true)
        val peer = messageActionPanelSummary(
            message().copy(messageType = "FILE", senderDisplayName = "陈晓"),
            mine = false,
        )
        assertTrue(mine.startsWith("我发送的消息 · 文本 · "))
        assertTrue(peer.startsWith("陈晓 · 文件 · "))
        assertTrue(messageActionPanelSummary(message().copy(messageType = "VOICE"), mine = true)
            .startsWith("我发送的消息 · 语音 · "))
        assertFalse(mine.contains("message"))
        assertFalse(peer.contains("conversation"))
    }

    @Test
    fun `message footer exposes durable state without repeating important label`() {
        val editedFile = message(important = true, edited = true).copy(messageType = "FILE")
        assertEquals(listOf("已编辑", "已收藏", "受控文件"), messageFooterStatusLabels(editedFile, favorite = true))
        assertEquals(
            "已编辑，已收藏，受控文件，2/4 人已确认",
            messageFooterAccessibilityLabel(editedFile, true, confirmation(confirmed = false)),
        )
        assertEquals(null, messageFooterAccessibilityLabel(message(), false, null))
        assertEquals(emptyList(), messageFooterStatusLabels(message().copy(recalledAt = "2026-12-05T10:01:00Z"), true))
        assertEquals(listOf("已收藏", "受控语音"),
            messageFooterStatusLabels(message().copy(messageType = "VOICE"), favorite = true))
    }

    @Test
    fun `mention state relies on structured fields instead of parsing body text`() {
        assertEquals(MessageMentionPresentation("@所有人", true), messageMentionPresentation(message().copy(mentionAll = true), "me"))
        assertEquals(MessageMentionPresentation("@我", true), messageMentionPresentation(message().copy(mentionedUserIds = listOf("me")), "me"))
        assertEquals(MessageMentionPresentation("提及 2 人", false),
            messageMentionPresentation(message().copy(mentionedUserIds = listOf("u2", "u3")), "me"))
        assertEquals(null, messageMentionPresentation(message().copy(content = "普通正文 @我"), "me"))
        assertEquals(null, messageMentionPresentation(
            message().copy(mentionAll = true, recalledAt = "2026-12-05T10:01:00Z"), "me"))
    }

    @Test
    fun `focused message index follows the reverse layout order`() {
        val messages = listOf(
            message().copy(id = "old", sequence = 1),
            message().copy(id = "middle", sequence = 2),
            message().copy(id = "latest", sequence = 3),
        )
        assertEquals(0, focusedMessageDisplayIndex(messages, "latest"))
        assertEquals(1, focusedMessageDisplayIndex(messages, "middle"))
        assertEquals(2, focusedMessageDisplayIndex(messages, "old"))
        assertEquals(null, focusedMessageDisplayIndex(messages, "missing"))
        assertEquals(null, focusedMessageDisplayIndex(messages, null))
    }

    @Test
    fun `jump to latest appears only when reading away from the reverse layout bottom`() {
        assertFalse(shouldShowJumpToLatest(0, 20))
        assertFalse(shouldShowJumpToLatest(1, 20))
        assertTrue(shouldShowJumpToLatest(2, 20))
        assertFalse(shouldShowJumpToLatest(3, 1))
    }

    @Test
    fun `composer blocks blank duplicate and file reading sends while reporting its limit`() {
        assertTrue(composerSendEnabled("工作消息", messageSending = false, fileReading = false))
        assertFalse(composerSendEnabled("   ", messageSending = false, fileReading = false))
        assertFalse(composerSendEnabled("工作消息", messageSending = true, fileReading = false))
        assertFalse(composerSendEnabled("工作消息", messageSending = false, fileReading = true))
        assertEquals("6/4000", messageDraftCounter("工作消息内容"))
        assertEquals("4000/4000", messageDraftCounter("x".repeat(4001)))
        assertFalse(shouldShowMessageDraftCounter("短消息"))
        assertTrue(shouldShowMessageDraftCounter("x".repeat(3600)))
    }

    @Test
    fun `composer tools match real direct and group capabilities`() {
        assertEquals(
            listOf("IMAGE", "CAMERA", "FILE"),
            composerToolPresentations(group = false, fileReading = false, important = false,
                canSendControlledImportant = false).map { it.id },
        )
        val groupTools = composerToolPresentations(group = true, fileReading = true, important = true)
        assertEquals(
            listOf("IMAGE", "CAMERA", "FILE", "IMPORTANT", "POLL", "CHECK_IN", "COLLECTION", "MENTION", "SEARCH", "GROUP_INFO"),
            groupTools.map { it.id },
        )
        assertFalse(groupTools.first().enabled)
        assertTrue(groupTools[3].selected)
        assertEquals("展开聊天工具，1 项已启用", composerToolsAccessibilityLabel(false, 1))
        assertEquals("收起聊天工具", composerToolsAccessibilityLabel(true, 0))
    }

    @Test
    fun `controlled important entry matches group and tenant administrator authorization`() {
        assertTrue(canSendControlledImportant("OWNER", "MEMBER"))
        assertTrue(canSendControlledImportant("ADMIN", "MEMBER"))
        assertTrue(canSendControlledImportant("MEMBER", "TENANT_ADMIN"))
        assertFalse(canSendControlledImportant("MEMBER", "MEMBER"))
        assertFalse(canSendControlledImportant(null, "TENANT_ADMIN"))
    }

    private fun message(important: Boolean = false, edited: Boolean = false) = ChatMessage(
        "message", "conversation", "sender", 7, "内容", "TEXT", "2026-12-05T10:00:00Z", null,
        important = important,
        editedAt = if (edited) "2026-12-05T10:01:00Z" else null,
    )

    private fun confirmation(confirmed: Boolean) = MessageConfirmation("message", 2, 4, confirmed)
}
