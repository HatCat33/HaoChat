package com.haochat.mobile.ui

import com.haochat.mobile.model.DirectoryMember
import com.haochat.mobile.model.OrganizationDepartment

data class DirectoryScopeSummary(
    val title: String,
    val activeMembers: Int,
    val disabledMembers: Int,
    val departmentCount: Int,
)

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
                member.employeeNo?.contains(normalized, ignoreCase = true) == true
        }
        .sortedWith(compareBy<DirectoryMember> { it.status != "ACTIVE" }.thenBy { it.displayName })
        .toList()
}
