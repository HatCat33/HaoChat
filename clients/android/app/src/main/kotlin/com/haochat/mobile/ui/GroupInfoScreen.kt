package com.haochat.mobile.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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
import com.haochat.mobile.group.GroupMuteState
import com.haochat.mobile.group.groupMuteState
import com.haochat.mobile.model.GroupMember
import java.time.Instant
import java.time.temporal.ChronoUnit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GroupInfoScreen(state: MainUiState, viewModel: MainViewModel) {
    val chat = state.selectedChat?.takeIf { it.group } ?: return
    val management by viewModel.groupManagement.state.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, state.session, chat.id) {
        var visitGuard = viewModel.groupManagement.callbackGuard()
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && visitGuard()) viewModel.groupManagement.close()
            if (event == Lifecycle.Event.ON_START && !viewModel.groupManagement.state.value.loading) {
                viewModel.groupManagement.enter()
                visitGuard = viewModel.groupManagement.callbackGuard()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer); if (visitGuard()) viewModel.groupManagement.close() }
    }
    val group = management.snapshot?.group
    val members = management.snapshot?.members.orEmpty()
    val now = rememberGroupTaskNow()
    val activeMuteIds = members.filter { groupMuteState(it.mutedUntil, now) == GroupMuteState.ACTIVE }.map { it.userId }
    val canManage = canManageGroup(group?.role)
    var editOpen by remember(state.session, chat.id) { mutableStateOf(false) }
    var inviteOpen by remember(state.session, chat.id) { mutableStateOf(false) }
    var announcementOpen by remember(state.session, chat.id) { mutableStateOf(false) }
    var policyOpen by remember(state.session, chat.id) { mutableStateOf(false) }
    var memberAction by remember(state.session, chat.id) { mutableStateOf<GroupMember?>(null) }
    var exitAction by remember(state.session, chat.id) { mutableStateOf<String?>(null) }
    var memberQuery by remember(state.session, chat.id) { mutableStateOf("") }
    var memberFilter by remember(state.session, chat.id) { mutableStateOf("ALL") }
    LaunchedEffect(canManage, management.receipt, management.snapshot) {
        if (!canManage || management.receipt != null) {
            editOpen = false; inviteOpen = false; announcementOpen = false; policyOpen = false; memberAction = null
        }
        if (management.snapshot == null || management.receipt != null) exitAction = null
        memberAction = memberAction?.takeIf { selected -> members.any { current ->
            current.userId == selected.userId && current.role == selected.role &&
                canManageGroupMember(group?.role, current.role, current.userId == state.session?.userId)
        } }
    }
    val visibleMembers = remember(members, memberQuery, memberFilter, activeMuteIds) {
        filterGroupMembers(members, memberQuery, memberFilter, now)
    }
    val summary = remember(group, members, activeMuteIds) {
        groupCollaborationSummary(
            role = group?.role,
            reportedMemberCount = group?.memberCount ?: 0,
            members = members,
            muteAll = group?.muteAll == true,
            visibility = group?.memberListVisibility,
            now = now,
        )
    }
    val memberCounts = remember(members, memberQuery, activeMuteIds) {
        groupMemberFilterCounts(filterGroupMembers(members, memberQuery, "ALL", now), now)
    }
    val back: () -> Unit = {
        when {
            memberQuery.isNotEmpty() -> memberQuery = ""
            memberFilter != "ALL" -> memberFilter = "ALL"
            else -> viewModel.closeGroupInfo()
        }
    }
    BackHandler(onBack = back)
    Surface(Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                HaoChatDetailTopBar("群聊详情", back) {
                    IconButton(viewModel.groupManagement::refresh, enabled = !management.loading && !management.writing) {
                        Icon(Icons.Default.Refresh, "刷新群详情")
                    }
                }
            },
        ) { padding ->
            LazyColumn(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(padding),
                contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (management.loading || management.writing || management.error != null || management.receipt != null) item {
                    GroupManagementFeedback(management, viewModel.groupManagement::refresh)
                }
                if (management.snapshot != null) {
                    item {
                        HaoChatCard {
                            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Avatar(group?.title ?: chat.title, Icons.Default.Groups, size = 48)
                                    Column(Modifier.padding(start = 12.dp).weight(1f)) {
                                        Text(group?.title ?: chat.title, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                                        Text("${groupTypeLabel(group?.groupType ?: "STANDARD")} · ${summary.memberCount} 位成员 · ${summary.roleLabel}",
                                            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                Text(group?.description?.takeIf(String::isNotBlank) ?: "暂无群简介",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                                Text(summary.governanceLabel, fontSize = 11.sp,
                                    color = if (group?.muteAll == true) MaterialTheme.colorScheme.error
                                    else MaterialTheme.colorScheme.primary)
                                Text("当前可见 ${summary.visibleMembers} 人 · 管理者 ${summary.managers} 人 · 已禁言 ${summary.mutedMembers} 人",
                                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    if (canManage) item {
                        Row(Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AssistChip({ editOpen = true }, { Text("编辑资料") }, enabled = management.ready)
                            AssistChip({ inviteOpen = true }, { Text("邀请成员") }, enabled = management.ready)
                            AssistChip({ announcementOpen = true }, { Text("发布公告") }, enabled = management.ready)
                            AssistChip({ policyOpen = true }, { Text("群治理") }, enabled = management.ready)
                        }
                    }
                    item {
                        HaoChatCard {
                            Text(
                                groupMemberAccessGuidance(group?.role, group?.memberListVisibility),
                                modifier = Modifier.padding(14.dp),
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    item { Text("群成员 ${visibleMembers.size}/${members.size}", style = MaterialTheme.typography.titleMedium) }
                    item {
                        HaoChatSearchBar(
                            value = memberQuery,
                            onValueChange = { memberQuery = it.take(80) },
                            placeholder = "搜索姓名或账号",
                        )
                    }
                    item {
                        Row(Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        val manageable = management.ready && canManageGroupMember(group?.role, member.role, isSelf)
                        val muteStatus = groupMuteStatusLabel(member.mutedUntil, now)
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
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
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
                                modifier = memberModifier.weight(1f),
                            )
                            if (!isSelf && !state.mentionAll) {
                                val selected = member.userId in state.mentionedUserIds
                                IconButton(
                                    onClick = { viewModel.mentionFromGroupInfo(member, chat.id, state.timelineVisit) },
                                    enabled = management.ready && !selected,
                                ) {
                                    Icon(if (selected) Icons.Default.Check else Icons.Default.AlternateEmail,
                                        if (selected) "已提及${member.displayName}" else "在群聊中提及${member.displayName}")
                                }
                            }
                        }
                    }
                    if (members.isEmpty()) item { Text("暂无可见成员，或成员列表受群策略限制") }
                    else if (visibleMembers.isEmpty()) item { Text("没有匹配的群成员，请调整关键词或筛选") }
                    item {
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        if (group?.role == "OWNER") {
                            OutlinedButton({ exitAction = "DISSOLVE" }, Modifier.fillMaxWidth(), enabled = management.ready,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                                Text("解散群聊")
                            }
                        } else {
                            OutlinedButton({ exitAction = "LEAVE" }, Modifier.fillMaxWidth(), enabled = management.ready,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                                Text("退出群聊")
                            }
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
                viewModel.updateGroupProfile(name, description)
            },
            status = management, onRetry = viewModel.groupManagement::refresh,
        )
    }
    if (inviteOpen) {
        DisposableEffect(state.session, chat.id) {
            viewModel.openGroupCandidates()
            val guard = viewModel.groupCandidatesController.callbackGuard()
            onDispose { if (guard()) viewModel.closeGroupCandidates() }
        }
        val existing = members.mapTo(mutableSetOf()) { it.userId } + state.session?.userId.orEmpty()
        InviteGroupMembersDialog(
            groupName = group?.title ?: chat.title,
            directory = eligibleGroupCandidates(state.groupCandidates, existing),
            departments = state.departments,
            selectedDepartmentId = state.groupCandidateDepartmentId,
            loading = state.groupCandidatesLoading,
            onSelectDepartment = viewModel::loadGroupCandidates,
            onDismiss = { inviteOpen = false },
            onInvite = viewModel::inviteGroupMembers,
            status = management, onRetry = viewModel.groupManagement::refresh,
            candidatesError = state.groupCandidatesError,
            onRetryCandidates = { viewModel.loadGroupCandidates(state.groupCandidateDepartmentId) },
        )
    }
    if (announcementOpen) {
        PublishAnnouncementDialog(
            onDismiss = { announcementOpen = false },
            onPublish = { content ->
                viewModel.publishGroupAnnouncement(content)
            },
            status = management, onRetry = viewModel.groupManagement::refresh,
        )
    }
    if (policyOpen && group != null) {
        GroupPolicyDialog(
            muteAll = group.muteAll,
            visibility = group.memberListVisibility,
            onDismiss = { policyOpen = false },
            onSave = { muteAll, visibility ->
                viewModel.updateGroupPolicy(muteAll, visibility)
            },
            status = management, onRetry = viewModel.groupManagement::refresh,
        )
    }
    memberAction?.let { member ->
        GroupMemberActionDialog(
            member = member,
            owner = group?.role == "OWNER",
            onDismiss = { memberAction = null },
            onAction = { action ->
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
            status = management, onRetry = viewModel.groupManagement::refresh,
            now = now,
        )
    }
    exitAction?.let { action ->
        AlertDialog(
            onDismissRequest = { if (!management.writing) exitAction = null },
            title = { Text(if (action == "DISSOLVE") "确认解散群聊？" else "确认退出群聊？") },
            text = { Column { Text(if (action == "DISSOLVE")
                "群聊将立即停止使用，所有成员通过本群获得的文件访问会被撤销。解散操作会记录日志。"
                else "退出后将无法继续查看群消息，群会话授予的文件访问也会被撤销。")
                GroupManagementFeedback(management, viewModel.groupManagement::refresh)
            } },
            confirmButton = {
                Button({
                    if (action == "DISSOLVE") viewModel.dissolveCurrentGroup() else viewModel.leaveCurrentGroup()
                }, enabled = management.ready, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) {
                    Text("确认执行")
                }
            },
            dismissButton = { TextButton({ exitAction = null }, enabled = !management.writing) { Text("取消") } },
        )
    }
}
