package com.haochat.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.ManageSearch
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Forward
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.Rule
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.ActivityResult
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.haochat.mobile.*
import com.haochat.mobile.model.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.haochat.sync.StreamLimitExceededException
import com.haochat.sync.copyLimited
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter



@Composable
internal fun DirectoryScreen(state: MainUiState, viewModel: MainViewModel, modifier: Modifier,
    positions: HomePositions) {
    val controller = viewModel.directoryController
    val query = state.directoryQuery
    var organization by positions::organization
    var category by positions::category
    val members = remember(state.directory, query, category) {
        filterDirectoryMembers(filterDirectoryCategory(state.directory, category), query)
    }
    val scope = remember(state.directory, state.departments, state.directoryDepartmentId) {
        directoryScopeSummary(state.directory, state.departments, state.directoryDepartmentId)
    }
    val selected = state.directoryDepartmentId
    BackHandler(state.selectedDirectoryMember == null && !state.directoryActionPending &&
        (organization || query.isNotEmpty() || selected != null)) {
        when {
            organization -> organization = false
            query.isNotEmpty() -> controller.search("")
            else -> controller.selectDepartment(null)
        }
    }
    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column {
                HaoChatSegmentedControl(
                    options = listOf(
                        HaoChatSegmentOption("PEOPLE", "成员"),
                        HaoChatSegmentOption("ORG", "组织", scope.departmentCount),
                    ),
                    selectedKey = if (organization) "ORG" else "PEOPLE",
                    onSelect = { organization = it == "ORG" },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                if (!organization) {
                    HaoChatSearchBar(
                        value = query,
                        onValueChange = controller::search,
                        placeholder = "搜索姓名、账号或工号",
                        enabled = !state.directoryActionPending,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
        if (organization) {
            OrganizationDirectory(state.departments, selected, positions.departments, onSelect = { id ->
                if (!state.directoryActionPending) {
                    controller.selectDepartment(id)
                    category = ContactDirectoryCategory.INTERNAL
                    organization = false
                }
            }, modifier = Modifier.weight(1f))
            return@Column
        }
        val listState = positions.people
        LaunchedEffect(query, selected, category) {
            if (positions.changed(DirectoryFilter(query, selected, category))) listState.scrollToItem(0)
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState, contentPadding = PaddingValues(bottom = 16.dp)) {
            item(key = "scope") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AccountTree, null, tint = MaterialTheme.colorScheme.primary)
                    Text(scope.title, Modifier.padding(start = 8.dp).weight(1f), maxLines = 2,
                        overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                    if (selected != null) TextButton({ controller.selectDepartment(null) },
                        enabled = !state.directoryActionPending) { Text("全部成员") }
                }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    directoryCategories().forEach { (kind, label) ->
                        FilterChip(selected = category == kind, onClick = { category = kind },
                            label = { Text(label) })
                    }
                }
                if (state.directorySearching || state.directoryActionPending) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (!state.directorySearching && !state.directoryFailed) {
                    Text("${members.size} 人 · 仅展示企业授权范围内的资料",
                        Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (state.directoryFailed) item {
                TextButton(controller::refresh, Modifier.fillMaxWidth()) { Text("通讯录加载失败，点按重试") }
            } else if (members.isEmpty() && !state.directorySearching) item {
                Text(when {
                    query.isNotBlank() -> "本分类没有匹配的联系人，请切换分类或清除搜索"
                    category == ContactDirectoryCategory.FAVORITES -> "在成员资料中点按「设为常用」，即可在这里找到对方"
                    else -> "当前范围暂无可见联系人"
                }, Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(members, key = { "member-${it.id}" }) { member ->
                DirectoryPersonRow(member, state.session?.userId, state.departments,
                    enabled = !state.directoryActionPending, onOpen = { controller.show(member) })
            }
        }
    }
}

@Composable
internal fun DirectoryPersonRow(
    member: DirectoryMember,
    userId: String?,
    departments: List<OrganizationDepartment>,
    enabled: Boolean,
    onOpen: () -> Unit,
) {
    val interactive = member.canContact(userId)
    Surface(color = MaterialTheme.colorScheme.surface) {
        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier.clickable(enabled = interactive && enabled, role = Role.Button,
                onClickLabel = "查看成员资料", onClick = onOpen),
            headlineContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(member.displayName + if (member.id == userId) "（我）" else "",
                        fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false))
                    if (member.memberType != "INTERNAL") {
                        HaoChatStatusBadge(
                            memberTypeLabel(member.memberType),
                            modifier = Modifier.padding(start = 6.dp),
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                    }
                }
            },
            supportingContent = {
                val external = member.memberType != "INTERNAL"
                Text(directoryRowDescription(member, departments), maxLines = 2, overflow = TextOverflow.Ellipsis,
                    color = if (external) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant)
            },
            leadingContent = { Avatar(member.displayName, size = 44) },
            trailingContent = {
                when {
                    member.status != "ACTIVE" -> HaoChatStatusBadge("已停用",
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.outline)
                    member.blocked -> HaoChatStatusBadge("已拉黑",
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.error)
                    member.favorite -> Icon(Icons.Default.Star, "常用联系人", tint = MaterialTheme.colorScheme.primary)
                    interactive -> Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.outline)
                }
            },
        )
    }
    HorizontalDivider(Modifier.padding(start = 74.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun OrganizationDirectory(
    departments: List<OrganizationDepartment>,
    selectedId: String?,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onSelect: (String) -> Unit,
    modifier: Modifier,
) {
    val rows = remember(departments) { flattenDepartments(departments) }
    if (rows.isEmpty()) {
        EmptyState("暂无组织架构", "企业部门配置后会显示在这里", modifier)
        return
    }
    LazyColumn(modifier, state = listState, contentPadding = PaddingValues(vertical = 10.dp)) {
        item {
            Text("按部门浏览", Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
        }
        items(rows, key = { it.department.id }) { row ->
            val childCount = departments.count { it.status == "ACTIVE" && it.parentId == row.department.id }
            Surface(color = MaterialTheme.colorScheme.surface) {
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = { Text(row.department.name, fontWeight = FontWeight.Medium) },
                    supportingContent = { Text((if (row.depth == 0) "一级部门" else "${row.depth + 1} 级部门") +
                        if (childCount > 0) " · $childCount 个下级部门" else "") },
                    leadingContent = {
                        Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                            Icon(Icons.Default.CorporateFare, null, Modifier.padding(8.dp).size(20.dp),
                                tint = MaterialTheme.colorScheme.primary)
                        }
                    },
                    trailingContent = {
                        if (row.department.id == selectedId) HaoChatStatusBadge("当前")
                        else Icon(Icons.Default.ChevronRight, "查看部门成员", tint = MaterialTheme.colorScheme.outline)
                    },
                    modifier = Modifier.padding(start = (row.depth.coerceAtMost(5) * 16).dp).clickable { onSelect(row.department.id) },
                )
            }
            HorizontalDivider(Modifier.padding(start = (72 + row.depth.coerceAtMost(5) * 16).dp), thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
internal fun DirectoryMemberDialog(
    member: DirectoryMember,
    departments: List<OrganizationDepartment>,
    directory: List<DirectoryMember>,
    currentUserId: String?,
    onDismiss: () -> Unit,
    onChat: () -> Unit,
    onPreference: (Boolean, Boolean) -> Unit,
    pending: Boolean = false,
) {
    val department = directoryMemberDepartmentLabel(member, departments)
    val manager = directoryMemberManagerLabel(member, directory)
    var confirm by remember(member) { mutableStateOf(false) }
    if (confirm) {
        val action = if (member.blocked) "解除拉黑" else "拉黑"
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("确认$action？") },
            text = { Text("${member.displayName}（@${member.username}）" +
                if (member.blocked) "将从黑名单中移除。" else "将加入黑名单，不能从通讯录发起单聊。") },
            confirmButton = {
                TextButton({
                    confirm = false
                    onPreference(member.favorite, !member.blocked)
                }, enabled = !pending) { Text(action) }
            },
            dismissButton = { TextButton({ confirm = false }) { Text("取消") } },
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("成员资料") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(member.displayName, size = 56)
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(member.displayName, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text("@${member.username}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        externalIdentitySummary(member)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    }
                }
                HorizontalDivider()
                if (member.memberType == "INTERNAL") {
                    ProfileValue("工号", member.employeeNo ?: "未设置")
                    ProfileValue("主部门", department)
                    ProfileValue("直属上级", manager)
                } else {
                    ProfileValue("身份", memberTypeLabel(member.memberType))
                    ProfileValue("外部组织", member.externalOrganization ?: "未设置")
                    Text("外部联系人的工号、部门、直属上级、手机号和邮箱受企业策略保护。",
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                }
                ProfileValue("账号状态", identityStatusLabel(member.status))
                if (member.canContact(currentUserId)) {
                    HorizontalDivider()
                    TextButton({ onPreference(!member.favorite, member.blocked) }, enabled = !pending,
                        modifier = Modifier.fillMaxWidth()) {
                        Icon(if (member.favorite) Icons.Default.Star else Icons.Default.StarBorder, null)
                        Text(if (member.favorite) "取消常用" else "设为常用")
                    }
                    if (member.memberType != "INTERNAL") {
                        TextButton({ confirm = true }, enabled = !pending, modifier = Modifier.fillMaxWidth()) {
                            Text(if (member.blocked) "解除拉黑" else "拉黑", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                if (pending) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            if (member.canContact(currentUserId) && !member.blocked) {
                Button(onChat, enabled = !pending) { Text("发起单聊") }
            }
        },
        dismissButton = { TextButton(onDismiss) { Text("关闭") } },
    )
}

internal data class DepartmentRow(val department: OrganizationDepartment, val depth: Int)

internal fun flattenDepartments(departments: List<OrganizationDepartment>): List<DepartmentRow> {
    val active = departments.filter { it.status == "ACTIVE" }
    val children = active.groupBy { it.parentId }
    val rows = mutableListOf<DepartmentRow>()
    val visited = mutableSetOf<String>()
    fun append(parentId: String?, depth: Int) {
        children[parentId].orEmpty().sortedWith(compareBy<OrganizationDepartment> { it.sortOrder }.thenBy { it.name })
            .forEach { department ->
                if (visited.add(department.id)) {
                    rows += DepartmentRow(department, depth)
                    append(department.id, depth + 1)
                }
            }
    }
    append(null, 0)
    active.filter { it.id !in visited }.sortedWith(compareBy<OrganizationDepartment> { it.sortOrder }.thenBy { it.name })
        .forEach { if (visited.add(it.id)) rows += DepartmentRow(it, 0) }
    return rows
}

internal fun directoryMemberDepartmentLabel(
    member: DirectoryMember,
    departments: List<OrganizationDepartment>,
): String = departments.firstOrNull { it.id == member.primaryDepartmentId }?.name
    ?: if (member.primaryDepartmentId == null) "未设置" else "已设置（当前范围不可见）"

internal fun directoryMemberManagerLabel(
    member: DirectoryMember,
    directory: List<DirectoryMember>,
): String = directory.firstOrNull { it.id == member.managerUserId }?.displayName
    ?: if (member.managerUserId == null) "未设置" else "已设置（当前范围不可见）"
