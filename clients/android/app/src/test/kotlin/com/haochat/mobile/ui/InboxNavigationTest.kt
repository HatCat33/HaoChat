package com.haochat.mobile.ui

import com.haochat.mobile.ConversationFilter
import com.haochat.mobile.HomeSection
import com.haochat.mobile.model.Conversation
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InboxNavigationTest {
    private val pin = ConversationListItem("same", "项目", "", null, 5, 4, true, false, false)
    private val other = pin.copy(id = "read", unreadCount = 0)
    private val group = pin.copy(group = true, pinned = false, muted = true)
    private val items = listOf(pin, other, group)

    @Test fun foldsOnlyExpandForPinnedTargets() {
        assertEquals(InboxJump(InboxKey(false, "same"), 1, true), nextInboxJump(items, null, true))
        assertEquals(InboxJump(InboxKey(true, "same"), 2, false),
            nextInboxJump(items, InboxKey(false, "same"), true))
    }

    @Test fun cycleRespectsHeadingsAndDistinctConversationKinds() {
        val first = nextInboxJump(items, null, false)
        val second = nextInboxJump(items, first.key, false)
        assertEquals(4, second.index)
        assertEquals(first, nextInboxJump(items, second.key, false))
    }

    @Test fun disappearedSelectionStartsAgainAndReadOnlyReturnsTop() {
        assertEquals(0, nextInboxJump(listOf(group), InboxKey(false, "same"), false).index)
        assertNull(nextInboxJump(listOf(other), null, false).key)
        assertEquals(InboxJump(null, 0, false), nextInboxJump(emptyList(), null, false))
    }

    @Test fun draftDoesNotMaskRecentTextAndPlaceholdersAreNotSearchable() {
        val direct = Conversation("a", "u", "王芳", 3, 2, "Project Blue", null, false, false, "交付")
        fun search(q: String, source: Conversation = direct) =
            buildConversationList(listOf(source), emptyList(), ConversationFilter.ALL, q)
        assertEquals("草稿：交付", search(" blue ").single().preview)
        assertEquals(1, search("王").size)
        assertEquals(1, search("交付").size)
        assertTrue(search("草稿").isEmpty())
        assertTrue(search("开始一段", direct.copy(latestContent = null, draft = "")).isEmpty())
    }

    @Test fun filterTotalsReflectOnlyLocalMatches() {
        assertEquals(listOf(pin, group), items.filter { it.belongsTo(ConversationFilter.UNREAD) })
        assertEquals(listOf(group), items.filter { it.belongsTo(ConversationFilter.GROUP) })
        assertEquals(listOf(pin, other), items.filter { it.belongsTo(ConversationFilter.DIRECT) })
        assertEquals(listOf(pin, other), items.filter { it.belongsTo(ConversationFilter.PINNED) })
    }

    @Test fun enterpriseLookupTrimsAndRequiresTwoCharacters() {
        assertNull(enterpriseSearchTerm(" 王 "))
        assertEquals("王芳", enterpriseSearchTerm(" 王芳 "))
    }

    @Test fun badgesSpeakExactNumbersAndDistinctUnits() {
        val destinations = homeNavigationDestinations.associateBy { it.section }
        val messages = navigationAnnouncement(destinations.getValue(HomeSection.MESSAGES), true, 150)
        assertTrue("150 条未读" in messages && "再次点按" in messages)
        assertEquals("工作台，4 项待处理", navigationAnnouncement(destinations.getValue(HomeSection.WORKBENCH), false, 4))
    }
}
