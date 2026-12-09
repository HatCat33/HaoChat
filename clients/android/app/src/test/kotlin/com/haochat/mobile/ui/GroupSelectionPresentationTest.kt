package com.haochat.mobile.ui

import com.haochat.mobile.model.DirectoryMember
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GroupSelectionPresentationTest {
    private fun member(id: String, name: String, username: String = id) = DirectoryMember(
        id = id,
        username = username,
        displayName = name,
        employeeNo = null,
        status = "ACTIVE",
    )

    @Test
    fun `selection summary de-duplicates and uses stable chinese name order`() {
        val summary = groupCandidateSelectionSummary(
            listOf(member("2", "王五"), member("1", "李雷"), member("1", "重复姓名"), member("3", "赵六")),
            visibleLimit = 2,
        )

        assertEquals(3, summary.total)
        assertEquals(listOf("李雷", "王五"), summary.visibleNames)
        assertEquals(1, summary.overflowCount)
        assertEquals("已选择 3 人：李雷、王五 等 1 人", groupCandidateSelectionHeadline(summary))
    }

    @Test
    fun `confirmation trims group name and explains server validation`() {
        val selected = listOf(member("1", "李雷"), member("2", "韩梅梅"))
        assertEquals(
            "将创建“项目协作群”，首批邀请 韩梅梅、李雷 共 2 人。",
            groupCandidateConfirmationText("  项目协作群  ", selected, inviting = false),
        )
        val invite = groupCandidateConfirmationText("项目协作群", selected, inviting = true)
        assertTrue(invite.contains("共 2 人"))
        assertTrue(invite.contains("加入“项目协作群”"))
        assertTrue(invite.contains("服务端会再次校验群管理权限和成员资格"))
    }

    @Test
    fun `empty selection has explicit headline`() {
        assertEquals("尚未选择同事", groupCandidateSelectionHeadline(groupCandidateSelectionSummary(emptyList())))
    }
}
