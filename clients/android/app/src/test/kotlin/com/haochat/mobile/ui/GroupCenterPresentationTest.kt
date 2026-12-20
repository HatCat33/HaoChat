package com.haochat.mobile.ui

import com.haochat.mobile.model.DirectoryMember
import com.haochat.mobile.model.GroupTemplate
import com.haochat.mobile.model.GroupMember
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import kotlin.test.assertEquals

class GroupCenterPresentationTest {
    @Test
    fun expiredAndInvalidMuteTimesDoNotCountAsActiveRestrictions() {
        val members = listOf(
            GroupMember("expired", "expired", "已到期成员", "MEMBER", Instant.now().minusSeconds(60).toString()),
            GroupMember("invalid", "invalid", "待核对成员", "MEMBER", "invalid"),
        )
        assertEquals(emptyList(), filterGroupMembers(members, "", "MUTED"))
        assertEquals(0, groupMemberFilterCounts(members).getValue("MUTED"))
        assertEquals(0, groupCollaborationSummary("OWNER", 2, members, false, "ALL_MEMBERS").mutedMembers)
    }

    @Test
    fun groupTypesAndTemplatePolicyArePresentedWithoutInternalCodes() {
        val template = GroupTemplate(
            "project-default", "项目协作", "PROJECT", "项目资料集中协作", true, "MANAGERS_ONLY",
        )
        assertEquals("项目群", groupTypeLabel("PROJECT"))
        assertEquals("业务空间群", groupTypeLabel("BUSINESS_SPACE"))
        assertEquals("默认全员禁言 · 仅群主管理员可见 · 项目资料集中协作",
            groupTemplatePolicySummary(template))
    }

    private val directory = listOf(
        DirectoryMember("1", "zhang.san", "张三", "E003", "ACTIVE"),
        DirectoryMember("2", "li.si", "李四", null, "DISABLED"),
        DirectoryMember("3", "wang.wu", "王五", null, "ACTIVE"),
    )

    @Test
    fun `group candidates include only active users and search name or account`() {
        assertEquals(listOf("1", "3"), filterGroupCandidates(directory, "").map { it.id })
        assertEquals(listOf("1"), filterGroupCandidates(directory, "zhang").map { it.id })
        assertEquals(listOf("3"), filterGroupCandidates(directory, "王五").map { it.id })
    }

    @Test
    fun `group metadata uses known labels and preserves future values`() {
        assertEquals("群主", groupRoleLabel("OWNER"))
        assertEquals("AUDITOR", groupRoleLabel("AUDITOR"))
        assertEquals("仅群主管理员可见", memberVisibilityLabel("MANAGERS_ONLY"))
        assertEquals("CUSTOM", memberVisibilityLabel("CUSTOM"))
        assertEquals("zhang.san · E003", groupCandidateSupportingText(directory.first()))
        assertEquals(true, canManageGroup("OWNER"))
        assertEquals(true, canManageGroup("ADMIN"))
        assertEquals(false, canManageGroup("MEMBER"))
    }

    @Test
    fun `member governance visibility follows owner admin hierarchy`() {
        assertEquals(true, canManageGroupMember("OWNER", "ADMIN", false))
        assertEquals(true, canManageGroupMember("OWNER", "MEMBER", false))
        assertEquals(false, canManageGroupMember("OWNER", "OWNER", false))
        assertEquals(true, canManageGroupMember("ADMIN", "MEMBER", false))
        assertEquals(false, canManageGroupMember("ADMIN", "ADMIN", false))
        assertEquals(false, canManageGroupMember("MEMBER", "MEMBER", false))
        assertEquals(false, canManageGroupMember("OWNER", "MEMBER", true))
    }

    @Test
    fun `high impact member actions have explicit descriptions`() {
        assertEquals("转让群主？", groupMemberActionLabel("TRANSFER"))
        assertEquals("移出群聊？", groupMemberActionLabel("REMOVE"))
        assertEquals(true, groupMemberActionDescription("张三", "MUTE").contains("24 小时"))
        assertEquals(true, groupMemberActionDescription("张三", "REMOVE").contains("文件访问权限"))
    }

    @Test
    fun `group policy impact states both governance dimensions`() {
        assertEquals(true, groupPolicyImpact(true, "MANAGERS_ONLY").contains("全员禁言：开启"))
        assertEquals(true, groupPolicyImpact(true, "MANAGERS_ONLY").contains("仅群主管理员可见"))
        assertEquals(true, groupPolicyImpact(false, "ALL_MEMBERS").contains("记录操作日志"))
        assertEquals(false, groupPolicyImpact(false, "ALL_MEMBERS").contains("CONFIRM_GOVERNANCE_CHANGE"))
    }

    @Test
    fun `member search and governance filters compose without changing source order`() {
        val members = listOf(
            GroupMember("1", "owner", "群主甲", "OWNER"),
            GroupMember("2", "admin", "管理员乙", "ADMIN", "2026-12-07T00:00:00Z"),
            GroupMember("3", "member", "成员丙", "MEMBER"),
        )

        assertEquals(listOf("1", "2"), filterGroupMembers(members, "", "MANAGERS").map { it.userId })
        assertEquals(listOf("2"), filterGroupMembers(members, "", "MUTED", Instant.parse("2026-12-06T00:00:00Z")).map { it.userId })
        assertEquals(listOf("2"), filterGroupMembers(members, "乙", "MANAGERS").map { it.userId })
        assertEquals(listOf("3"), filterGroupMembers(members, "member", "ALL").map { it.userId })
    }

    @Test
    fun `member list sorts roles stably and filter counts use visible members`() {
        val members = listOf(
            GroupMember("m2", "z", "乙", "MEMBER"),
            GroupMember("a", "admin", "管理", "ADMIN", "2026-12-10T01:00:00Z"),
            GroupMember("o", "owner", "群主", "OWNER"),
            GroupMember("m1", "a", "甲", "MEMBER"),
            GroupMember("future", "future", "未来", "AUDITOR"),
        )
        assertEquals(listOf("o", "a", "m1", "m2", "future"),
            filterGroupMembers(members, "", "ALL").map { it.userId })
        assertEquals(mapOf("ALL" to 5, "MANAGERS" to 2, "MUTED" to 1), groupMemberFilterCounts(members, Instant.parse("2026-12-09T00:00:00Z")))
    }

    @Test
    fun `mute status reports expiry safely in the requested zone`() {
        val now = Instant.parse("2026-12-09T00:00:00Z")
        val zone = ZoneId.of("Asia/Shanghai")
        assertEquals(null, groupMuteStatusLabel(null, now, zone))
        assertEquals("禁言至 12月10日 09:00", groupMuteStatusLabel("2026-12-10T01:00:00Z", now, zone))
        assertEquals("禁言已到期", groupMuteStatusLabel("2026-12-08T01:00:00Z", now, zone))
        assertEquals("禁言状态待核对", groupMuteStatusLabel("invalid", now, zone))
    }

    @Test
    fun `member guidance explains actor and visibility boundaries`() {
        assertEquals(true, groupMemberAccessGuidance("OWNER", "ALL_MEMBERS").contains("可管理管理员和普通成员"))
        assertEquals(true, groupMemberAccessGuidance("ADMIN", "MANAGERS_ONLY").contains("仅群主管理员可见"))
        assertEquals(true, groupMemberAccessGuidance("MEMBER", "ALL_MEMBERS").contains("治理操作不可用"))
    }

    @Test
    fun `department candidate list excludes self existing and inactive members`() {
        val candidates = directory + DirectoryMember("4", "self", "本人", null, "ACTIVE")
        assertEquals(listOf("1", "3"),
            eligibleGroupCandidates(candidates, setOf("4")).map { it.id })
        assertEquals(listOf("3"),
            eligibleGroupCandidates(candidates, setOf("1", "4")).map { it.id })
    }

    @Test
    fun `group collaboration summary separates reported and currently visible members`() {
        val members = listOf(
            GroupMember("owner", "owner", "群主", "OWNER"),
            GroupMember("admin", "admin", "管理员", "ADMIN", "2026-12-07T00:00:00Z"),
            GroupMember("member", "member", "成员", "MEMBER"),
        )
        val summary = groupCollaborationSummary("ADMIN", 12, members, true, "MANAGERS_ONLY", Instant.parse("2026-12-06T00:00:00Z"))

        assertEquals("管理员", summary.roleLabel)
        assertEquals(12, summary.memberCount)
        assertEquals(3, summary.visibleMembers)
        assertEquals(2, summary.managers)
        assertEquals(1, summary.mutedMembers)
        assertEquals("全员禁言 · 仅群主管理员可见", summary.governanceLabel)
        assertEquals(3, groupCollaborationSummary("MEMBER", -1, members, false, "ALL_MEMBERS").memberCount)
    }
}
