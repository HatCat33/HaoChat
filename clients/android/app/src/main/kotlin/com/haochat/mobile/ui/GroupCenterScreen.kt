package com.haochat.mobile.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.haochat.mobile.group.GroupManagementState
import com.haochat.mobile.group.GroupMuteState
import com.haochat.mobile.group.groupMuteState
import com.haochat.mobile.group.canManageMember
import com.haochat.mobile.model.DirectoryMember
import com.haochat.mobile.model.GroupMember
import com.haochat.mobile.model.GroupTemplate
import com.haochat.mobile.model.OrganizationDepartment
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.text.Collator
import java.util.Locale

internal data class GroupCollaborationSummary(
    val roleLabel: String,
    val memberCount: Int,
    val visibleMembers: Int,
    val managers: Int,
    val mutedMembers: Int,
    val governanceLabel: String,
)

internal fun groupTypeLabel(type: String): String = when (type) {
    "DEPARTMENT" -> "部门群"
    "PROJECT" -> "项目群"
    "BUSINESS_SPACE" -> "业务空间群"
    else -> "普通群"
}

internal fun groupTemplatePolicySummary(template: GroupTemplate): String = listOf(
    if (template.muteAll) "默认全员禁言" else "默认正常发言",
    memberVisibilityLabel(template.memberListVisibility),
    template.description.takeIf(String::isNotBlank),
).filterNotNull().joinToString(" · ")

@Composable
internal fun GroupPolicyDialog(
    muteAll: Boolean,
    visibility: String,
    onDismiss: () -> Unit,
    onSave: (Boolean, String) -> Unit,
    status: GroupManagementState,
    onRetry: () -> Unit,
) {
    var newMuteAll by remember { mutableStateOf(muteAll) }
    var newVisibility by remember { mutableStateOf(visibility) }
    var confirm by remember { mutableStateOf(false) }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { if (!status.writing) confirm = false },
            title = { Text("确认群治理变更？") },
            text = { Column { Text(groupPolicyImpact(newMuteAll, newVisibility)); GroupManagementFeedback(status, onRetry) } },
            confirmButton = { Button({ onSave(newMuteAll, newVisibility) }, enabled = status.ready) { Text("确认变更") } },
            dismissButton = { TextButton({ confirm = false }, enabled = !status.writing) { Text("返回") } },
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("群治理设置") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("全员禁言", fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                        Text("开启后普通成员不能发言，群主和管理员不受影响", fontSize = 11.sp)
                    }
                    Switch(newMuteAll, { newMuteAll = it })
                }
                Text("成员列表可见范围", fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                listOf("ALL_MEMBERS" to "全体成员可见", "MANAGERS_ONLY" to "仅群主和管理员可见").forEach { option ->
                    Row(Modifier.fillMaxWidth().clickable { newVisibility = option.first },
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        RadioButton(newVisibility == option.first, { newVisibility = option.first })
                        Text(option.second)
                    }
                }
            }
        },
        confirmButton = {
            Button({ confirm = true }, enabled = newMuteAll != muteAll || newVisibility != visibility) {
                Text("下一步")
            }
        },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

internal fun groupPolicyImpact(muteAll: Boolean, visibility: String): String =
    "全员禁言：${if (muteAll) "开启" else "关闭"}；成员列表：${memberVisibilityLabel(visibility)}。" +
        "变更将影响群内发言和成员列表可见范围，并记录操作日志。"

@Composable
internal fun GroupMemberActionDialog(
    member: GroupMember,
    owner: Boolean,
    onDismiss: () -> Unit,
    onAction: (String) -> Unit,
    status: GroupManagementState,
    onRetry: () -> Unit,
    now: Instant = Instant.now(),
) {
    val mute = groupMuteState(member.mutedUntil, now)
    var pending by remember { mutableStateOf<String?>(null) }
    if (pending != null) {
        val action = pending!!
        val actionCurrent = when (action) {
            "UNMUTE" -> mute == GroupMuteState.ACTIVE
            "MUTE" -> mute in setOf(GroupMuteState.NONE, GroupMuteState.EXPIRED)
            else -> true
        }
        AlertDialog(
            onDismissRequest = { if (!status.writing) pending = null },
            title = { Text(groupMemberActionLabel(action)) },
            text = { Column {
                Text(groupMemberActionDescription(member.displayName, action))
                if (!actionCurrent) Text("禁言状态已经变化，请返回重新选择。", color = MaterialTheme.colorScheme.onSurfaceVariant)
                GroupManagementFeedback(status, onRetry)
            } },
            confirmButton = {
                Button({ onAction(action) }, enabled = status.ready && actionCurrent, colors = if (action in setOf("REMOVE", "TRANSFER"))
                    ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    else ButtonDefaults.buttonColors()) { Text("确认") }
            },
            dismissButton = { TextButton({ pending = null }, enabled = !status.writing) { Text("返回") } },
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(member.displayName) },
        text = {
            Column {
                if (owner && member.role == "MEMBER") TextButton({ pending = "PROMOTE" }) { Text("设为管理员") }
                if (owner && member.role == "ADMIN") TextButton({ pending = "DEMOTE" }) { Text("取消管理员") }
                if (owner) TextButton({ pending = "TRANSFER" }) { Text("转让群主") }
                if (mute == GroupMuteState.UNKNOWN) TextButton(onRetry, enabled = status.ready) { Text("刷新核对禁言状态") }
                else TextButton({ pending = if (mute == GroupMuteState.ACTIVE) "UNMUTE" else "MUTE" }) {
                    Text(if (mute == GroupMuteState.ACTIVE) "解除禁言" else "禁言 24 小时")
                }
                TextButton({ pending = "REMOVE" }, colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.error)) { Text("移出群聊") }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

internal fun canManageGroupMember(actorRole: String?, targetRole: String, isSelf: Boolean): Boolean =
    canManageMember(actorRole, targetRole, isSelf)

internal fun groupMemberFilters(): List<Pair<String, String>> = listOf(
    "ALL" to "全部", "MANAGERS" to "管理者", "MUTED" to "已禁言",
)

internal fun filterGroupMembers(
    members: List<GroupMember>,
    query: String,
    filter: String,
    now: Instant = Instant.now(),
): List<GroupMember> {
    val keyword = query.trim()
    return members.filter { member ->
        (keyword.isEmpty() || member.displayName.contains(keyword, true) || member.username.contains(keyword, true)) &&
            when (filter) {
                "MANAGERS" -> member.role in setOf("OWNER", "ADMIN")
                "MUTED" -> groupMuteState(member.mutedUntil, now) == GroupMuteState.ACTIVE
                else -> true
            }
    }.sortedWith(groupMemberComparator())
}

internal fun groupMemberComparator(): Comparator<GroupMember> {
    val names = Collator.getInstance(Locale.SIMPLIFIED_CHINESE)
    return Comparator { left, right ->
        val roleOrder = groupRoleSortOrder(left.role).compareTo(groupRoleSortOrder(right.role))
        if (roleOrder != 0) roleOrder else {
            val displayOrder = names.compare(left.displayName, right.displayName)
            if (displayOrder != 0) displayOrder else left.username.compareTo(right.username, ignoreCase = true)
        }
    }
}

internal fun groupRoleSortOrder(role: String): Int = when (role) {
    "OWNER" -> 0
    "ADMIN" -> 1
    "MEMBER" -> 2
    else -> 3
}

internal fun groupMemberFilterCounts(members: List<GroupMember>, now: Instant = Instant.now()): Map<String, Int> = mapOf(
    "ALL" to members.size,
    "MANAGERS" to members.count { it.role in setOf("OWNER", "ADMIN") },
    "MUTED" to members.count { groupMuteState(it.mutedUntil, now) == GroupMuteState.ACTIVE },
)

internal fun groupMuteStatusLabel(
    mutedUntil: String?,
    now: Instant = Instant.now(),
    zoneId: ZoneId = ZoneId.systemDefault(),
): String? {
    if (mutedUntil == null) return null
    val end = runCatching { Instant.parse(mutedUntil) }.getOrNull() ?: return "禁言状态待核对"
    if (!end.isAfter(now)) return "禁言已到期"
    return "禁言至 " + DateTimeFormatter.ofPattern("M月d日 HH:mm").format(end.atZone(zoneId))
}

internal fun groupMemberAccessGuidance(role: String?, visibility: String?): String {
    val action = when (role) {
        "OWNER" -> "你是群主，可管理管理员和普通成员；转让、移出等操作仍需确认。"
        "ADMIN" -> "你是管理员，只能管理普通成员；群主和其他管理员保持只读。"
        else -> "你是普通成员，成员列表仅供查看，群治理操作不可用。"
    }
    val scope = if (visibility == "MANAGERS_ONLY") "当前成员列表受“仅群主管理员可见”策略限制。"
    else "当前展示服务端允许你查看的成员列表。"
    return "$action$scope"
}

internal fun groupMemberActionLabel(action: String): String = when (action) {
    "PROMOTE" -> "设为管理员？"
    "DEMOTE" -> "取消管理员？"
    "TRANSFER" -> "转让群主？"
    "MUTE" -> "禁言 24 小时？"
    "UNMUTE" -> "解除禁言？"
    "REMOVE" -> "移出群聊？"
    else -> action
}

internal fun groupMemberActionDescription(name: String, action: String): String = when (action) {
    "TRANSFER" -> "群主将转让给“$name”，你将变为管理员。该操作会写入审计。"
    "REMOVE" -> "“$name”将失去群消息和群会话文件访问权限。"
    "MUTE" -> "“$name”将在未来 24 小时内不能发送群消息，操作会记录日志。"
    "UNMUTE" -> "“$name”将恢复发送群消息的能力。"
    else -> "将对“$name”执行此角色变更，服务端会重新校验群主或管理员权限。"
}

@Composable
internal fun PublishAnnouncementDialog(onDismiss: () -> Unit, onPublish: (String) -> Unit,
    status: GroupManagementState, onRetry: () -> Unit) {
    var content by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { if (!status.writing) confirm = false },
            title = { Text("确认发布群公告？") },
            text = { Column { Text("公告将通知群成员并需要成员明确确认收到。发布记录会被审计。"); GroupManagementFeedback(status, onRetry) } },
            confirmButton = {
                Button({ onPublish(content.trim()) }, enabled = status.ready) { Text("确认发布") }
            },
            dismissButton = { TextButton({ confirm = false }, enabled = !status.writing) { Text("返回修改") } },
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("发布群公告") },
        text = {
            OutlinedTextField(
                content, { content = it.take(2000) }, Modifier.fillMaxWidth(),
                minLines = 5, maxLines = 10, label = { Text("公告内容") },
                supportingText = { Text("${content.length}/2000") },
            )
        },
        confirmButton = {
            Button({ confirm = true }, enabled = content.isNotBlank()) { Text("下一步") }
        },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

@Composable
internal fun EditGroupProfileDialog(
    groupName: String,
    description: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
    status: GroupManagementState,
    onRetry: () -> Unit,
) {
    var name by remember { mutableStateOf(groupName) }
    var detail by remember { mutableStateOf(description) }
    AlertDialog(
        onDismissRequest = { if (!status.writing) onDismiss() },
        title = { Text("编辑群资料") },
        text = {
            Column {
                OutlinedTextField(name, { name = it.take(80) }, Modifier.fillMaxWidth(),
                    label = { Text("群名称") }, singleLine = true, enabled = !status.writing)
                OutlinedTextField(detail, { detail = it.take(500) }, Modifier.fillMaxWidth().padding(top = 10.dp),
                    label = { Text("群简介") }, minLines = 3, maxLines = 6,
                    supportingText = { Text("${detail.length}/500") }, enabled = !status.writing)
                GroupManagementFeedback(status, onRetry)
            }
        },
        confirmButton = {
            Button({ onSave(name, detail) }, enabled = status.ready && name.isNotBlank() &&
                (name.trim() != groupName || detail.trim() != description)) { Text("保存") }
        },
        dismissButton = { TextButton(onDismiss, enabled = !status.writing) { Text("取消") } },
    )
}

@Composable
internal fun InviteGroupMembersDialog(
    groupName: String,
    directory: List<DirectoryMember>,
    departments: List<OrganizationDepartment>,
    selectedDepartmentId: String?,
    loading: Boolean,
    onSelectDepartment: (String?) -> Unit,
    onDismiss: () -> Unit,
    onInvite: (List<String>) -> Unit,
    status: GroupManagementState,
    onRetry: () -> Unit,
    candidatesError: String?,
    onRetryCandidates: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(emptyMap<String, DirectoryMember>()) }
    var confirm by remember { mutableStateOf(false) }
    val visible = remember(directory, query) { filterGroupCandidates(directory, query) }
    val selectionSummary = remember(selected) { groupCandidateSelectionSummary(selected.values) }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { if (!status.writing) confirm = false },
            title = { Text("确认邀请成员？") },
            text = { Column {
                GroupManagementFeedback(status, onRetry)
                CandidateReadFeedback(loading, candidatesError, onRetryCandidates)
                CandidateRoster(groupCandidateConfirmationText(groupName, selected.values, inviting = true),
                    selectionSummary.members)
            } },
            confirmButton = {
                Button({ onInvite(selected.keys.toList()) }, enabled = status.ready && !loading && candidatesError == null) { Text("确认邀请") }
            },
            dismissButton = { TextButton({ confirm = false }, enabled = !status.writing) { Text("返回修改") } },
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("邀请同事入群") },
        text = {
            Column {
                DepartmentCandidateFilter(departments, selectedDepartmentId, onSelectDepartment)
                OutlinedTextField(query, { query = it.take(80) }, Modifier.fillMaxWidth(),
                    placeholder = { Text("搜索同事") }, leadingIcon = { Icon(Icons.Default.Search, null) },
                    singleLine = true)
                GroupCandidateSelectionPanel(
                    summary = selectionSummary,
                    onRemove = { selected = selected - it },
                    onClear = { selected = emptyMap() },
                )
                CandidateReadFeedback(loading, candidatesError, onRetryCandidates)
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(visible, key = { it.id }) { member ->
                        ListItem(
                            headlineContent = { Text(member.displayName) },
                            supportingContent = { Text(groupCandidateSupportingText(member)) },
                            leadingContent = { Checkbox(member.id in selected, { checked ->
                                selected = if (checked) selected + (member.id to member) else selected - member.id
                            }) },
                            modifier = Modifier.clickable {
                                selected = if (member.id in selected) selected - member.id
                                else selected + (member.id to member)
                            },
                        )
                    }
                    if (visible.isEmpty() && !loading && candidatesError == null) item { Text("没有可邀请的在职同事", Modifier.padding(16.dp)) }
                }
            }
        },
        confirmButton = {
            Button({ confirm = true }, enabled = status.ready && !loading && candidatesError == null && selected.isNotEmpty()) { Text("下一步") }
        },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

@Composable
internal fun GroupCandidateSelectionPanel(
    summary: GroupCandidateSelectionSummary,
    onRemove: (String) -> Unit,
    onClear: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(groupCandidateSelectionHeadline(summary), fontSize = 12.sp, modifier = Modifier.weight(1f),
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (summary.total > 0) TextButton(onClear) { Text("清空") }
        }
        if (summary.total > 0) {
            androidx.compose.foundation.lazy.LazyRow(
                Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(summary.members, key = { it.id }) { member ->
                    InputChip(
                        selected = true,
                        onClick = { onRemove(member.id) },
                        label = { Text(member.displayName, maxLines = 1) },
                        trailingIcon = { Icon(Icons.Default.Close, "移除${member.displayName}", Modifier.size(16.dp)) },
                    )
                }
            }
        }
    }
}

@Composable
internal fun DepartmentCandidateFilter(
    departments: List<OrganizationDepartment>,
    selectedId: String?,
    onSelect: (String?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val rows = remember(departments) { flattenDepartments(departments) }
    val selectedName = departments.firstOrNull { it.id == selectedId }?.name ?: "全部部门"
    Box(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        OutlinedButton({ expanded = true }, Modifier.fillMaxWidth()) {
            Text(selectedName, Modifier.weight(1f))
            Icon(Icons.Default.ArrowDropDown, null)
        }
        DropdownMenu(expanded, { expanded = false }) {
            DropdownMenuItem(text = { Text("全部部门") }, onClick = {
                expanded = false
                onSelect(null)
            })
            rows.forEach { row ->
                DropdownMenuItem(text = { Text("　".repeat(row.depth) + row.department.name) }, onClick = {
                    expanded = false
                    onSelect(row.department.id)
                })
            }
        }
    }
}

internal fun filterGroupCandidates(directory: List<DirectoryMember>, query: String): List<DirectoryMember> {
    val value = query.trim()
    return directory.asSequence()
        .filter { it.status == "ACTIVE" }
        .filter { value.isEmpty() || it.displayName.contains(value, true) || it.username.contains(value, true) }
        .sortedBy { it.displayName }
        .toList()
}

internal fun eligibleGroupCandidates(
    directory: List<DirectoryMember>,
    excludedUserIds: Set<String>,
): List<DirectoryMember> = directory.filter { it.status == "ACTIVE" && it.id !in excludedUserIds }

internal fun groupCandidateSupportingText(member: DirectoryMember): String =
    listOfNotNull(member.username, member.employeeNo?.takeIf(String::isNotBlank)).joinToString(" · ")

internal fun groupRoleLabel(role: String?): String = when (role) {
    "OWNER" -> "群主"
    "ADMIN" -> "管理员"
    "MEMBER" -> "成员"
    null -> "未知"
    else -> role
}

internal fun memberVisibilityLabel(value: String?): String = when (value) {
    "ALL_MEMBERS" -> "全体成员可见"
    "MANAGERS_ONLY" -> "仅群主管理员可见"
    null -> "未知"
    else -> value
}

internal fun canManageGroup(role: String?): Boolean = role == "OWNER" || role == "ADMIN"

internal fun groupCollaborationSummary(
    role: String?,
    reportedMemberCount: Int,
    members: List<GroupMember>,
    muteAll: Boolean,
    visibility: String?,
    now: Instant = Instant.now(),
): GroupCollaborationSummary = GroupCollaborationSummary(
    roleLabel = groupRoleLabel(role),
    memberCount = reportedMemberCount.coerceAtLeast(members.size).coerceAtLeast(0),
    visibleMembers = members.size,
    managers = members.count { it.role in setOf("OWNER", "ADMIN") },
    mutedMembers = members.count { groupMuteState(it.mutedUntil, now) == GroupMuteState.ACTIVE },
    governanceLabel = listOf(
        if (muteAll) "全员禁言" else "正常发言",
        memberVisibilityLabel(visibility),
    ).joinToString(" · "),
)
