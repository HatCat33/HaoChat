package com.haochat.mobile.ui

import com.haochat.mobile.model.ChatMessage
import java.time.ZoneOffset
import org.junit.Test
import kotlin.test.*

class ChatMessageListItemTest {
    private val a = ChatMessage("a", "t", "sender", 4, "讨论", "TEXT", "2026-12-19T03:00:00Z", null)
    private val b = a.copy(id = "b", sequence = 5, createdAt = "2026-12-19T03:01:00Z")

    @Test fun timeAppearsAtEndOfRunAndStatusNeverDisappears() {
        val timeline = buildMessageTimelinePresentation(listOf(b, a), ZoneOffset.UTC)
        val first = timeline.getValue("a")
        assertFalse(first.showFooter(a, false))
        assertTrue(first.showFooter(a, true))
        assertTrue(first.showFooter(a.copy(editedAt = "later"), false))
        assertTrue(timeline.getValue("b").showFooter(b, false))
        assertTrue(timeline.getValue("b").continuation)
    }

    @Test fun specialMessagesBreakGroupsAndKeepTheirTimestamp() {
        for (end in listOf(b.copy(important = true), b.copy(sequence = 8), b.copy(senderUserId = "peer"),
            b.copy(recalledAt = "now"), b.copy(messageType = "VOICE"), b.copy(messageType = "FILE"),
            b.copy(replyToMessageId = "a"))) {
            val pair = buildMessageTimelinePresentation(listOf(a, end), ZoneOffset.UTC)
            assertFalse(pair.getValue("a").followedByContinuation)
            assertFalse(pair.getValue("b").continuation)
        }
    }

    @Test fun selectionDisablesAllNestedMediaActionsAndRedactsRecalledContent() {
        for (type in listOf("TEXT", "VOICE", "FILE")) {
            val message = a.copy(messageType = type)
            assertEquals(BubbleInteraction.OPEN, bubbleInteraction(message, false))
            assertEquals(BubbleInteraction.SELECT, bubbleInteraction(message, true))
            val recalled = message.copy(recalledAt = "now")
            assertEquals(BubbleInteraction.RECALL_NOTICE, bubbleInteraction(recalled, true))
            assertEquals("消息已撤回", selectionExcerpt(recalled))
            if (type != "TEXT") assertFalse(selectionExcerpt(message).contains(message.content))
        }
        assertTrue(messageBubbleAccessibilityLabel(a.copy(messageType = "VOICE"), false).contains("语音消息"))
    }
}
