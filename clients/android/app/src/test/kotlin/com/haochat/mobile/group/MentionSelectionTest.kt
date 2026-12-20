package com.haochat.mobile.group

import com.haochat.mobile.MainUiState
import com.haochat.mobile.SelectedChat
import com.haochat.mobile.model.GroupConversation
import com.haochat.mobile.model.GroupMember
import com.haochat.mobile.model.Session
import org.junit.Test
import kotlin.test.*

class MentionSelectionTest {
    private val member = GroupMember("p", "peer", "周明", "MEMBER")
    private val group = GroupConversation("g", "研发", "ADMIN", 3, 1, 0, null, null, false, false, "")
    private val state = MainUiState(
        session = Session("tenant", "me", "", "MEMBER", "", "", "", ""),
        selectedChat = SelectedChat("g", "研发", true, "未发送"), timelineVisit = 9,
        groupInfoOpen = true, groups = listOf(group), groupMembers = listOf(member),
    )
    private val chosen = MentionSelection(setOf("p"))

    @Test fun temporaryEditsLeaveOriginalIntactAndAllIsExclusive() {
        val everyone = chosen.toggleAll()
        assertEquals(MentionSelection(everyone = true), everyone)
        assertEquals(chosen, everyone.toggle("p"))
        assertEquals(MentionSelection(), chosen.toggle("p"))
        assertEquals(setOf("p"), chosen.people)
    }

    @Test fun invalidOrHiddenSelectionRequiresExplicitCorrection() {
        assertNotNull(chosen.copy(everyone = true).issue(listOf(member), "me", true))
        assertNotNull(chosen.issue(emptyList(), "me", true))
        assertNotNull(chosen.issue(listOf(member), "p", true))
        assertNull(chosen.issue(listOf(member), "me", false))
        assertNull(MentionSelection().issue(emptyList(), "me", false))
    }

    @Test fun demotionPreventsEveryoneButDoesNotBlockVisiblePeers() {
        val changed = state.copy(groups = listOf(group.copy(role = "MEMBER")))
        assertNotNull(changed.mentionIssue(MentionSelection(everyone = true), "g", 9))
        assertNull(changed.mentionIssue(chosen, "g", 9))
        assertNull(state.mentionIssue(MentionSelection(everyone = true), "g", 9))
    }

    @Test fun wrongGroupVisitAndDirectCannotApplySelection() {
        assertNotNull(state.mentionIssue(chosen, "other", 9))
        assertNotNull(state.mentionIssue(chosen, "g", 10))
        assertNotNull(state.copy(selectedChat = state.selectedChat!!.copy(group = false)).mentionIssue(chosen, "g", 9))
        assertNotNull(state.copy(session = null).mentionIssue(chosen, "g", 9))
    }

    @Test fun addFromDetailsRequiresExactMemberAndDoesNotReplaceEveryone() {
        assertEquals(chosen, state.addMention(member, "g", 9))
        assertNull(state.addMention(member.copy(role = "OWNER"), "g", 9))
        assertNull(state.copy(mentionAll = true).addMention(member, "g", 9))
        assertNull(state.copy(groupInfoOpen = false).addMention(member, "g", 9))
        assertEquals("未发送", state.selectedChat!!.draft)
    }
}
