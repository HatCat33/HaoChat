package com.haochat.mobile.ui

import com.haochat.mobile.model.DirectoryMember
import com.haochat.mobile.model.OrganizationDepartment
import org.junit.Test
import kotlin.test.assertEquals

class DirectoryPresentationTest {
    @Test
    fun categoriesSeparateInternalFavoritesAndExternalContacts() {
        val internal = DirectoryMember("i", "internal", "内部", null, "ACTIVE")
        val favorite = DirectoryMember("f", "favorite", "常用外部", null, "ACTIVE", memberType = "EXTERNAL",
            externalOrganization = "供应商", favorite = true)
        val visitor = DirectoryMember("v", "visitor", "访客", null, "ACTIVE", memberType = "VISITOR")
        val members = listOf(internal, favorite, visitor)

        assertEquals(listOf("i"), filterDirectoryCategory(members, ContactDirectoryCategory.INTERNAL).map { it.id })
        assertEquals(listOf("f"), filterDirectoryCategory(members, ContactDirectoryCategory.FAVORITES).map { it.id })
        assertEquals(listOf("f", "v"),
            filterDirectoryCategory(members, ContactDirectoryCategory.EXTERNAL).map { it.id })
        assertEquals("外部 · 供应商", externalIdentitySummary(favorite))
        assertEquals("访客", externalIdentitySummary(visitor))
    }

    private val members = listOf(
        DirectoryMember("2", "zhangsan", "张三", "E002", "ACTIVE"),
        DirectoryMember("3", "archived", "历史成员", "E003", "DISABLED"),
        DirectoryMember("1", "lisi", "李四", "E001", "ACTIVE"),
    )

    @Test
    fun `search covers display name username and employee number`() {
        assertEquals(listOf("2"), filterDirectoryMembers(members, "张三").map { it.id })
        assertEquals(listOf("1"), filterDirectoryMembers(members, "LISI").map { it.id })
        assertEquals(listOf("3"), filterDirectoryMembers(members, "E003").map { it.id })
    }

    @Test
    fun `active members sort before disabled members`() {
        assertEquals(listOf("2", "1", "3"), filterDirectoryMembers(members, "").map { it.id })
        assertEquals(emptyList(), filterDirectoryMembers(members, "不存在"))
    }

    @Test
    fun `department tree is stable ordered and safely includes orphaned active nodes`() {
        val departments = listOf(
            OrganizationDepartment("child", "root", "平台组", 20, "ACTIVE"),
            OrganizationDepartment("root", null, "研发中心", 10, "ACTIVE"),
            OrganizationDepartment("orphan", "missing", "独立组", 30, "ACTIVE"),
            OrganizationDepartment("archived", null, "已归档", 1, "ARCHIVED"),
        )

        val rows = flattenDepartments(departments)

        assertEquals(listOf("root", "child", "orphan"), rows.map { it.department.id })
        assertEquals(listOf(0, 1, 0), rows.map { it.depth })
    }

    @Test
    fun `member detail resolves only currently visible department and manager names`() {
        val department = OrganizationDepartment("dep", null, "研发中心", 1, "ACTIVE")
        val manager = DirectoryMember("manager", "leader", "主管", null, "ACTIVE", "dep")
        val member = DirectoryMember("member", "user", "成员", "E001", "ACTIVE", "dep", "manager")
        assertEquals("研发中心", directoryMemberDepartmentLabel(member, listOf(department)))
        assertEquals("主管", directoryMemberManagerLabel(member, listOf(manager, member)))
        assertEquals("已设置（当前范围不可见）", directoryMemberDepartmentLabel(member, emptyList()))
        assertEquals("已设置（当前范围不可见）", directoryMemberManagerLabel(member, listOf(member)))
    }

    @Test
    fun `directory scope summary uses visible data without exposing identifiers`() {
        val departments = listOf(
            OrganizationDepartment("dep", null, "研发中心", 1, "ACTIVE"),
            OrganizationDepartment("old", null, "历史部门", 2, "ARCHIVED"),
        )
        val summary = directoryScopeSummary(members, departments, "dep")

        assertEquals("研发中心", summary.title)
        assertEquals(2, summary.activeMembers)
        assertEquals(1, summary.disabledMembers)
        assertEquals(1, summary.departmentCount)
        assertEquals("当前部门范围", directoryScopeSummary(members, departments, "hidden").title)
    }
}
