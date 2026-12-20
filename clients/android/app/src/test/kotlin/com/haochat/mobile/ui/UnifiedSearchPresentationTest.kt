package com.haochat.mobile.ui

import com.haochat.mobile.model.DirectoryMember
import com.haochat.mobile.model.FileLibraryItem
import com.haochat.mobile.model.GroupConversation
import com.haochat.mobile.model.UnifiedSearchResults
import org.junit.Test
import kotlin.test.assertEquals

class UnifiedSearchPresentationTest {
    @Test
    fun aggregateKeepsServerAuthorizedCategoriesSeparate() {
        val results = UnifiedSearchResults(
            contacts = listOf(DirectoryMember("u1", "member", "成员甲", null, "ACTIVE")),
            groups = listOf(GroupConversation("g1", "项目群", "MEMBER", 3, 0, 0, null, null,
                false, false, "")),
            messages = emptyList(),
            files = listOf(FileLibraryItem("f1", "方案.pdf", "application/pdf", 10, "AVAILABLE", 1,
                "TEAM", "2026-12-11T00:00:00Z", false)),
        )
        assertEquals(listOf("成员甲"), results.contacts.map { it.displayName })
        assertEquals(listOf("项目群"), results.groups.map { it.title })
        assertEquals(listOf("方案.pdf"), results.files.map { it.displayName })
    }
}
