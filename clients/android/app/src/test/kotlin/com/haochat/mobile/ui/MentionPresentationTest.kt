package com.haochat.mobile.ui

import com.haochat.mobile.model.GroupMember
import org.junit.Test
import kotlin.test.assertEquals

class MentionPresentationTest {
    private val members = listOf(
        GroupMember("self", "me", "我", "OWNER"),
        GroupMember("member", "zhang.san", "张三", "MEMBER"),
        GroupMember("admin", "li.si", "李四", "ADMIN"),
    )

    @Test
    fun `mention candidates exclude self search both names and prioritize roles`() {
        assertEquals(listOf("admin", "member"), filterMentionMembers(members, "self", "").map { it.userId })
        assertEquals(listOf("member"), filterMentionMembers(members, "self", "zhang").map { it.userId })
        assertEquals(listOf("admin"), filterMentionMembers(members, "self", "李四").map { it.userId })
    }

    @Test
    fun `mention summary follows visible member order and omits unknown ids`() {
        assertEquals("张三、李四", mentionSummary(members, setOf("member", "admin", "missing")))
    }
}
