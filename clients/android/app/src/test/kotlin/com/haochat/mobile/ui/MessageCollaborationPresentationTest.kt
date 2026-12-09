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
    }

    private fun message(important: Boolean = false, edited: Boolean = false) = ChatMessage(
        "message", "conversation", "sender", 7, "内容", "TEXT", "2026-12-05T10:00:00Z", null,
        important = important,
        editedAt = if (edited) "2026-12-05T10:01:00Z" else null,
    )

    private fun confirmation(confirmed: Boolean) = MessageConfirmation("message", 2, 4, confirmed)
}
