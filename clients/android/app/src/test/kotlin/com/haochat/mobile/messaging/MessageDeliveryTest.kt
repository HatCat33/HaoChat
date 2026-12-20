package com.haochat.mobile.messaging

import com.haochat.mobile.model.ChatMessage
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import org.json.JSONArray

class MessageDeliveryTest {
    @Test fun recentWindowNeverSkipsUnreadOrFocusedHistory() {
        assertEquals(9_900L, historyStart(10_000, 2, false))
        assertEquals(8_000L, historyStart(10_000, 2_000, false))
        assertEquals(0L, historyStart(10_000, 2, true))
        assertEquals(0L, historyStart(5, 7, false))
    }

    @Test fun retryPreservesIdentityAndDeliveryContext() {
        val first = PendingText("group", true, "测试", "parent", true, listOf("member"), false, "原因")
        assertEquals(first, PendingText.decode(first.encode()))
        assertFalse(first.toString().contains(first.text))
        val direct = PendingText("direct", false, "测试", null, false, emptyList(), false, null)
        assertEquals(direct, PendingText.decode(direct.encode()))
    }

    @Test fun recentSnapshotIsBoundedAndStripsRecalledBodies() {
        val messages = (1L..101L).map { ChatMessage("$it", "chat", "member", it, "old body", "TEXT", "now", "now", "old file") }
        val encoded = cachedMessages(messages)
        assertEquals(60, JSONArray(encoded).length())
        assertFalse(encoded.contains("old body"))
        assertFalse(encoded.contains("old file"))
    }
}
