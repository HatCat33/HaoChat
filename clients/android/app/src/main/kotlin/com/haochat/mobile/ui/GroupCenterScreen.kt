package com.haochat.mobile.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.haochat.mobile.MainUiState
import com.haochat.mobile.MainViewModel
import com.haochat.mobile.model.DirectoryMember
import com.haochat.mobile.model.GroupMember
import com.haochat.mobile.model.OrganizationDepartment
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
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

@Composable
internal fun CreateGroupDialog(
    directory: List<DirectoryMember>,
    departments: List<OrganizationDepartment>,
    selectedDepartmentId: String?,
    loading: Boolean,
    onSelectDepartment: (String?) -> Unit,
    onDismiss: () -> Unit,
    onCreate: (String, List<String>) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(emptyMap<String, DirectoryMember>()) }
    var confirm by remember { mutableStateOf(false) }
    val visible = remember(directory, query) { filterGroupCandidates(directory, query) }
    val selectionSummary = remember(selected) { groupCandidateSelectionSummary(selected.values) }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("确认创建内部群？") },
            text = { Text(groupCandidateConfirmationText(name, selected.values, inviting = false)) },
            confirmButton = {
                Button({ onCreate(name.trim(), selected.keys.toList()) }) { Text("确认创建") }
            },
            dismissButton = { TextButton({ confirm = false }) { Text("返回修改") } },
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新建内部群") },
        text = {
            Column {
                OutlinedTextField(name, { name = it.take(80) }, Modifier.fillMaxWidth(),
                    label = { Text("群名称") }, singleLine = true)
                DepartmentCandidateFilter(departments, selectedDepartmentId, onSelectDepartment)
                OutlinedTextField(query, { query = it.take(80) }, Modifier.fillMaxWidth().padding(top = 8.dp),
                    placeholder = { Text("搜索同事") }, leadingIcon = { Icon(Icons.Default.Search, null) },
                    singleLine = true)
                GroupCandidateSelectionPanel(
                    summary = selectionSummary,
                    onRemove = { selected = selected - it },
                    onClear = { selected = emptyMap() },
                )
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(visible, key = { it.id }) { member ->
                        ListItem(
                            headlineContent = { Text(member.displayName) },
                            supportingContent = { Text(groupCandidateSupportingText(member)) },
                            leadingContent = {
                                Checkbox(member.id in selected, { checked ->
                                    selected = if (checked) selected + (member.id to member) else selected - member.id
                                })
                            },
                            modifier = Modifier.clickable {
                                selected = if (member.id in selected) selected - member.id
                                else selected + (member.id to member)
                            },
                        )
                    }
                    if (visible.isEmpty()) item { Text("没有匹配的在职同事", Modifier.padding(16.dp)) }
                }
            }
        },
        confirmButton = {
            Button({ confirm = true }, enabled = name.isNotBlank() && selected.isNotEmpty()) {
                Text("下一步")
            }
        },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GroupInfoScreen(state: MainUiState, viewModel: MainViewModel) {
    val chat = state.selectedChat?.takeIf { it.group } ?: return
    val group = state.groups.firstOrNull { it.id == chat.id }
    val canManage = canManageGroup(group?.role)
    var editOpen by remember { mutableStateOf(false) }
    var inviteOpen by remember { mutableStateOf(false) }
    var announcementOpen by remember { mutableStateOf(false) }
    var policyOpen by remember { mutableStateOf(false) }
    var memberAction by remember { mutableStateOf<GroupMember?>(null) }
    var exitAction by remember { mutableStateOf<String?>(null) }
    var memberQuery by remember { mutableStateOf("") }
    var memberFilter by remember { mutableStateOf("ALL") }
    val visibleMembers = remember(state.groupMembers, memberQuery, memberFilter) {
        filterGroupMembers(state.groupMembers, memberQuery, memberFilter)
    }
    val summary = remember(group, state.groupMembers) {
        groupCollaborationSummary(
            role = group?.role,
            reportedMemberCount = group?.memberCount ?: 0,
            members = state.groupMembers,
            muteAll = group?.muteAll == true,
            visibility = group?.memberListVisibility,
        )
    }
    val memberCounts = remember(state.groupMembers) { groupMemberFilterCounts(state.groupMembers) }
    BackHandler(onBack = viewModel::closeGroupInfo)
    Surface(Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("群聊详情") },
                    navigationIcon = {
                        IconButton(viewModel::closeGroupInfo) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回")
                        }
                    },
                )
            },
        ) { padding ->
            LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    ElevatedCard(
                        Modifier.fillMaxWidth(),
                        colors = CardDefaults.elevatedCardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                        ),
                    ) {
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Groups, null, tint = MaterialTheme.colorScheme.primary)
                                Column(Modifier.padding(start = 12.dp).weight(1f)) {
                                    Text(group?.title ?: chat.title, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                                    Text("内部群 · ${summary.memberCount} 位成员 · ${summary.roleLabel}",
                                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                }
                            }
                            Text(group?.description?.takeIf(String::isNotBlank) ?: "暂无群简介",
                                color = MaterialTheme.colorScheme.onPrimaryContainer)
                            HorizontalDivider()
                            Text(summary.governanceLabel, fontSize = 11.sp,
                                color = if (group?.muteAll == true) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onPrimaryContainer)
                            Text("当前可见 ${summary.visibleMembers} 人 · 管理者 ${summary.managers} 人 · 已禁言 ${summary.mutedMembers} 人",
                                fontSize = 11.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                }
                if (canManage) item {
                    Row(Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AssistChip({ editOpen = true }, { Text("编辑资料") })
                        AssistChip({ inviteOpen = true }, { Text("邀请成员") })
                        AssistChip({ announcementOpen = true }, { Text("发布公告") })
                        AssistChip({ policyOpen = true }, { Text("群治理") })
                    }
                }
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Text(
                            groupMemberAccessGuidance(group?.role, group?.memberListVisibility),
                            modifier = Modifier.padding(14.dp),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                item { Text("群成员 ${visibleMembers.size}/${state.groupMembers.size}", style = MaterialTheme.typography.titleMedium) }
                item {
                    OutlinedTextField(
                        memberQuery, { memberQuery = it.take(80) }, Modifier.fillMaxWidth(),
                        placeholder = { Text("搜索姓名或账号") }, leadingIcon = { Icon(Icons.Default.Search, null) },
                        singleLine = true,
                    )
                }
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        groupMemberFilters().forEach { option ->
                            FilterChip(
                                selected = memberFilter == option.first,
                                onClick = { memberFilter = option.first },
                                label = { Text("${option.second} ${memberCounts.getValue(option.first)}") },
                            )
                        }
                    }
                }
                items(visibleMembers, key = { it.userId }) { member ->
                    val isSelf = member.userId == state.session?.userId
                    val manageable = canManageGroupMember(group?.role, member.role, isSelf)
                    val muteStatus = groupMuteStatusLabel(member.mutedUntil)
                    val memberModifier = Modifier
                        .semantics(mergeDescendants = true) {
                            contentDescription = groupMemberAccessibilityLabel(
                                member = member,
                                isSelf = isSelf,
                                manageable = manageable,
                                muteStatus = muteStatus,
                            )
                        }
                        .then(
                            if (manageable) Modifier.clickable(
                                role = Role.Button,
                                onClickLabel = "管理${member.displayName}",
                            ) { memberAction = member }
                            else Modifier,
                        )
                    ListItem(
                        headlineContent = { Text(member.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(member.username) },
                        trailingContent = {
                            Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(groupRoleLabel(member.role) + if (isSelf) " · 我" else "", fontSize = 12.sp)
                                    if (manageable) Icon(Icons.Default.ChevronRight, "管理成员", Modifier.size(18.dp))
                                }
                                muteStatus?.let { status ->
                                    Text(status, fontSize = 10.sp, color = MaterialTheme.colorScheme.error)
                                }
                            }
                        },
                        modifier = memberModifier,
                    )
                }
                if (state.groupMembers.isEmpty()) item { Text("暂无可见成员，或成员列表受群策略限制") }
                else if (visibleMembers.isEmpty()) item { Text("没有匹配的群成员，请调整关键词或筛选") }
                item {
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    if (group?.role == "OWNER") {
                        OutlinedButton({ exitAction = "DISSOLVE" }, Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                            Text("解散群聊")
                        }
                    } else {
                        OutlinedButton({ exitAction = "LEAVE" }, Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                            Text("退出群聊")
                        }
                    }
                }
            }
        }
    }
    if (editOpen && group != null) {
        EditGroupProfileDialog(
            groupName = group.title,
            description = group.description,
            onDismiss = { editOpen = false },
            onSave = { name, description ->
                editOpen = false
                viewModel.updateGroupProfile(name, description)
            },
        )
    }
    if (inviteOpen) {
        LaunchedEffect(Unit) { viewModel.loadGroupCandidates() }
        val existing = state.groupMembers.mapTo(mutableSetOf()) { it.userId } + state.session?.userId.orEmpty()
        InviteGroupMembersDialog(
            groupName = group?.title ?: chat.title,
            directory = eligibleGroupCandidates(state.groupCandidates, existing),
            departments = state.departments,
            selectedDepartmentId = state.groupCandidateDepartmentId,
            loading = state.groupCandidatesLoading,
            onSelectDepartment = viewModel::loadGroupCandidates,
            onDismiss = { inviteOpen = false },
            onInvite = { ids -> inviteOpen = false; viewModel.inviteGroupMembers(ids) },
        )
    }
    if (announcementOpen) {
        PublishAnnouncementDialog(
            onDismiss = { announcementOpen = false },
            onPublish = { content ->
                announcementOpen = false
                viewModel.publishGroupAnnouncement(content)
            },
        )
    }
    if (policyOpen && group != null) {
        GroupPolicyDialog(
            muteAll = group.muteAll,
            visibility = group.memberListVisibility,
            onDismiss = { policyOpen = false },
            onSave = { muteAll, visibility ->
                policyOpen = false
                viewModel.updateGroupPolicy(muteAll, visibility)
            },
        )
    }
    memberAction?.let { member ->
        GroupMemberActionDialog(
            member = member,
            owner = group?.role == "OWNER",
            onDismiss = { memberAction = null },
            onAction = { action ->
                memberAction = null
                when (action) {
                    "REMOVE" -> viewModel.removeGroupMember(member.userId)
                    "PROMOTE" -> viewModel.changeGroupMemberRole(member.userId, "ADMIN")
                    "DEMOTE" -> viewModel.changeGroupMemberRole(member.userId, "MEMBER")
                    "TRANSFER" -> viewModel.transferGroupOwner(member.userId)
                    "MUTE" -> viewModel.updateGroupMemberMute(
                        member.userId, Instant.now().plus(24, ChronoUnit.HOURS).toString(),
                    )
                    "UNMUTE" -> viewModel.updateGroupMemberMute(member.userId, null)
                }
            },
        )
    }
    exitAction?.let { action ->
        AlertDialog(
            onDismissRequest = { exitAction = null },
            title = { Text(if (action == "DISSOLVE") "确认解散群聊？" else "确认退出群聊？") },
            text = { Text(if (action == "DISSOLVE")
                "群聊将立即停止使用，所有成员的会话文件访问会被撤销。该操作使用服务端 DISSOLVE 确认并写入审计。"
                else "退出后将无法继续查看群消息，群会话授予的文件访问也会被撤销。") },
            confirmButton = {
                Button({
                    exitAction = null
                    if (action == "DISSOLVE") viewModel.dissolveCurrentGroup() else viewModel.leaveCurrentGroup()
                }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) {
                    Text("确认执行")
                }
            },
            dismissButton = { TextButton({ exitAction = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun GroupPolicyDialog(
    muteAll: Boolean,
    visibility: String,
    onDismiss: () -> Unit,
    onSave: (Boolean, String) -> Unit,
) {
    var newMuteAll by remember { mutableStateOf(muteAll) }
    var newVisibility by remember { mutableStateOf(visibility) }
    var confirm by remember { mutableStateOf(false) }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("确认群治理变更？") },
            text = { Text(groupPolicyImpact(newMuteAll, newVisibility)) },
            confirmButton = { Button({ onSave(newMuteAll, newVisibility) }) { Text("确认变更") } },
            dismissButton = { TextButton({ confirm = false }) { Text("返回") } },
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
        "服务端将使用 CONFIRM_GOVERNANCE_CHANGE 确认并记录审计。"

@Composable
private fun GroupMemberActionDialog(
    member: GroupMember,
    owner: Boolean,
    onDismiss: () -> Unit,
    onAction: (String) -> Unit,
) {
    var pending by remember { mutableStateOf<String?>(null) }
    if (pending != null) {
        val action = pending!!
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(groupMemberActionLabel(action)) },
            text = { Text(groupMemberActionDescription(member.displayName, action)) },
            confirmButton = {
                Button({ onAction(action) }, colors = if (action in setOf("REMOVE", "TRANSFER"))
                    ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    else ButtonDefaults.buttonColors()) { Text("确认") }
            },
            dismissButton = { TextButton({ pending = null }) { Text("返回") } },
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
                TextButton({ pending = if (member.mutedUntil == null) "MUTE" else "UNMUTE" }) {
                    Text(if (member.mutedUntil == null) "禁言 24 小时" else "解除禁言")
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
    !isSelf && targetRole != "OWNER" && (actorRole == "OWNER" || actorRole == "ADMIN" && targetRole == "MEMBER")

internal fun groupMemberFilters(): List<Pair<String, String>> = listOf(
    "ALL" to "全部", "MANAGERS" to "管理者", "MUTED" to "已禁言",
)

internal fun filterGroupMembers(
    members: List<GroupMember>,
    query: String,
    filter: String,
): List<GroupMember> {
    val keyword = query.trim()
    return members.filter { member ->
        (keyword.isEmpty() || member.displayName.contains(keyword, true) || member.username.contains(keyword, true)) &&
            when (filter) {
                "MANAGERS" -> member.role in setOf("OWNER", "ADMIN")
                "MUTED" -> member.mutedUntil != null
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

internal fun groupMemberFilterCounts(members: List<GroupMember>): Map<String, Int> = mapOf(
    "ALL" to members.size,
    "MANAGERS" to members.count { it.role in setOf("OWNER", "ADMIN") },
    "MUTED" to members.count { it.mutedUntil != null },
)

internal fun groupMuteStatusLabel(
    mutedUntil: String?,
    now: Instant = Instant.now(),
    zoneId: ZoneId = ZoneId.systemDefault(),
): String? {
    if (mutedUntil == null) return null
    val end = runCatching { Instant.parse(mutedUntil) }.getOrNull() ?: return "已禁言"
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
    "MUTE" -> "“$name”将在未来 24 小时内不能发送群消息。服务端使用明确确认词处理。"
    "UNMUTE" -> "“$name”将恢复发送群消息的能力。"
    else -> "将对“$name”执行此角色变更，服务端会重新校验群主或管理员权限。"
}

@Composable
private fun PublishAnnouncementDialog(onDismiss: () -> Unit, onPublish: (String) -> Unit) {
    var content by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("确认发布群公告？") },
            text = { Text("公告将通知群成员并需要成员明确确认收到。发布记录会被审计。") },
            confirmButton = {
                Button({ onPublish(content.trim()) }) { Text("确认发布") }
            },
            dismissButton = { TextButton({ confirm = false }) { Text("返回修改") } },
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
private fun EditGroupProfileDialog(
    groupName: String,
    description: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
) {
    var name by remember { mutableStateOf(groupName) }
    var detail by remember { mutableStateOf(description) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑群资料") },
        text = {
            Column {
                OutlinedTextField(name, { name = it.take(80) }, Modifier.fillMaxWidth(),
                    label = { Text("群名称") }, singleLine = true)
                OutlinedTextField(detail, { detail = it.take(500) }, Modifier.fillMaxWidth().padding(top = 10.dp),
                    label = { Text("群简介") }, minLines = 3, maxLines = 6,
                    supportingText = { Text("${detail.length}/500") })
            }
        },
        confirmButton = {
            Button({ onSave(name, detail) }, enabled = name.isNotBlank() &&
                (name.trim() != groupName || detail.trim() != description)) { Text("保存") }
        },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

@Composable
private fun InviteGroupMembersDialog(
    groupName: String,
    directory: List<DirectoryMember>,
    departments: List<OrganizationDepartment>,
    selectedDepartmentId: String?,
    loading: Boolean,
    onSelectDepartment: (String?) -> Unit,
    onDismiss: () -> Unit,
    onInvite: (List<String>) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(emptyMap<String, DirectoryMember>()) }
    var confirm by remember { mutableStateOf(false) }
    val visible = remember(directory, query) { filterGroupCandidates(directory, query) }
    val selectionSummary = remember(selected) { groupCandidateSelectionSummary(selected.values) }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("确认邀请成员？") },
            text = { Text(groupCandidateConfirmationText(groupName, selected.values, inviting = true)) },
            confirmButton = {
                Button({ onInvite(selected.keys.toList()) }) { Text("确认邀请") }
            },
            dismissButton = { TextButton({ confirm = false }) { Text("返回修改") } },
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
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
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
                    if (visible.isEmpty()) item { Text("没有可邀请的在职同事", Modifier.padding(16.dp)) }
                }
            }
        },
        confirmButton = {
            Button({ confirm = true }, enabled = selected.isNotEmpty()) { Text("下一步") }
        },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

@Composable
private fun GroupCandidateSelectionPanel(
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
            Row(
                Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                summary.members.forEach { member ->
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
private fun DepartmentCandidateFilter(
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
): GroupCollaborationSummary = GroupCollaborationSummary(
    roleLabel = groupRoleLabel(role),
    memberCount = reportedMemberCount.coerceAtLeast(members.size).coerceAtLeast(0),
    visibleMembers = members.size,
    managers = members.count { it.role in setOf("OWNER", "ADMIN") },
    mutedMembers = members.count { it.mutedUntil != null },
    governanceLabel = listOf(
        if (muteAll) "全员禁言" else "正常发言",
        memberVisibilityLabel(visibility),
    ).joinToString(" · "),
)
