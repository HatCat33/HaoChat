package com.haochat.mobile.ui

import com.haochat.mobile.model.DirectoryMember
import com.haochat.mobile.model.OrganizationDepartment

data class DirectoryScopeSummary(
    val title: String,
    val activeMembers: Int,
    val disabledMembers: Int,
    val departmentCount: Int,
)

enum class ContactDirectoryCategory { INTERNAL, FAVORITES, EXTERNAL }

fun directoryCategories(): List<Pair<ContactDirectoryCategory, String>> = listOf(
    ContactDirectoryCategory.INTERNAL to "企业成员",
    ContactDirectoryCategory.FAVORITES to "常用联系人",
    ContactDirectoryCategory.EXTERNAL to "外部联系人",
)

fun filterDirectoryCategory(
    members: List<DirectoryMember>,
    category: ContactDirectoryCategory,
): List<DirectoryMember> = members.filter { member ->
    when (category) {
        ContactDirectoryCategory.INTERNAL -> member.memberType == "INTERNAL"
        ContactDirectoryCategory.FAVORITES -> member.favorite
        ContactDirectoryCategory.EXTERNAL -> member.memberType in setOf("EXTERNAL", "VISITOR")
    }
}

fun memberTypeLabel(memberType: String): String = when (memberType) {
    "EXTERNAL" -> "外部"
    "VISITOR" -> "访客"
    else -> "企业成员"
}

fun externalIdentitySummary(member: DirectoryMember): String? = when (member.memberType) {
    "EXTERNAL", "VISITOR" -> listOfNotNull(
        memberTypeLabel(member.memberType), member.externalOrganization?.takeIf(String::isNotBlank),
    ).joinToString(" · ")
    else -> null
}

fun directoryScopeSummary(
    members: List<DirectoryMember>,
    departments: List<OrganizationDepartment>,
    selectedDepartmentId: String?,
): DirectoryScopeSummary {
    val selectedName = departments.firstOrNull { it.id == selectedDepartmentId && it.status == "ACTIVE" }?.name
    return DirectoryScopeSummary(
        title = selectedName ?: if (selectedDepartmentId == null) "全部可见成员" else "当前部门范围",
        activeMembers = members.count { it.status == "ACTIVE" },
        disabledMembers = members.count { it.status != "ACTIVE" },
        departmentCount = departments.count { it.status == "ACTIVE" },
    )
}

fun filterDirectoryMembers(
    members: List<DirectoryMember>,
    query: String,
): List<DirectoryMember> {
    val normalized = query.trim()
    return members
        .asSequence()
        .filter { member ->
            normalized.isEmpty() ||
                member.displayName.contains(normalized, ignoreCase = true) ||
                member.username.contains(normalized, ignoreCase = true) ||
                (member.memberType == "INTERNAL" && member.employeeNo?.contains(normalized, ignoreCase = true) == true)
        }
        .sortedWith(compareBy<DirectoryMember> { it.status != "ACTIVE" }.thenBy { it.displayName })
        .toList()
}

internal fun directoryRowDescription(member: DirectoryMember, departments: List<OrganizationDepartment>): String =
    if (member.memberType == "INTERNAL") {
        listOfNotNull(member.employeeNo, "@${member.username}", directoryMemberDepartmentLabel(member, departments))
            .joinToString(" · ")
    } else {
        listOf(externalIdentitySummary(member) ?: "身份待确认", "@${member.username}").joinToString(" · ")
    }
