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
import androidx.compose.foundation.lazy.rememberLazyListState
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
internal fun DirectoryScreen(state: MainUiState, viewModel: MainViewModel, modifier: Modifier) {
    var query by rememberSaveable { mutableStateOf("") }
    var view by rememberSaveable { mutableStateOf("MEMBERS") }
    val members = remember(state.directory, query) { filterDirectoryMembers(state.directory, query) }
    val scope = remember(state.directory, state.departments, state.directoryDepartmentId) {
        directoryScopeSummary(state.directory, state.departments, state.directoryDepartmentId)
    }
    LaunchedEffect(query, state.directoryDepartmentId) {
        if (view == "MEMBERS") viewModel.searchDirectory(query)
    }
    Column(modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = if (view == "MEMBERS") 0 else 1) {
            Tab(view == "MEMBERS", { view = "MEMBERS" }, text = { Text("成员") })
            Tab(view == "ORGANIZATION", { view = "ORGANIZATION" }, text = { Text("组织") })
        }
        if (view == "ORGANIZATION") {
            HaoChatHeroCard(
                eyebrow = "企业通讯录",
                title = "企业组织",
                supportingText = "${scope.departmentCount} 个可见部门 · 点按部门查看成员",
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                icon = Icons.Default.AccountTree,
            )
            OrganizationDirectory(
                departments = state.departments,
                selectedId = state.directoryDepartmentId,
                onSelect = { id -> viewModel.selectDirectoryDepartment(id); view = "MEMBERS" },
                modifier = Modifier.weight(1f),
            )
            return@Column
        }
        HaoChatHeroCard(
            eyebrow = "企业通讯录",
            title = scope.title,
            supportingText = "${scope.activeMembers} 位在职 · ${scope.disabledMembers} 位停用",
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            icon = Icons.Default.AccountTree,
        ) {
            if (state.directoryDepartmentId != null) {
                TextButton({ viewModel.selectDirectoryDepartment(null) }) { Text("查看全部成员") }
            }
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it.take(80) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            placeholder = { Text("搜索姓名、账号或工号") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = {
                if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Default.Close, "清除搜索") }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
        )
        if (state.directorySearching) {
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
        }
        if (members.isEmpty()) {
            EmptyState(
                if (state.directory.isEmpty()) "暂无联系人" else "没有匹配的联系人",
                if (state.directory.isEmpty()) "企业通讯录加载后显示在这里" else "请尝试姓名、账号或工号",
            )
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
                item {
                    Text(
                        "组织成员 · ${members.size}",
                        Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                items(members, key = { it.id }) { member ->
                    ListItem(
                        modifier = Modifier.clickable(enabled = member.status == "ACTIVE" &&
                            member.id != state.session?.userId && !state.loading) {
                            viewModel.openDirectoryMember(member)
                        }.padding(horizontal = 4.dp),
                        headlineContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(member.displayName, fontWeight = FontWeight.Medium)
                                if (member.id == state.session?.userId) {
                                    SuggestionChip(
                                        onClick = {},
                                        enabled = false,
                                        label = { Text("我", fontSize = 10.sp) },
                                        modifier = Modifier.padding(start = 8.dp).height(26.dp),
                                    )
                                }
                            }
                        },
                        supportingContent = {
                            val department = directoryMemberDepartmentLabel(member, state.departments)
                            Text(listOfNotNull(member.employeeNo, "@${member.username}", department)
                                .joinToString(" · "), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                        leadingContent = { Avatar(member.displayName) },
                        trailingContent = {
                            if (member.status == "ACTIVE" && member.id != state.session?.userId) {
                                Icon(Icons.Default.ChatBubbleOutline, "发起单聊", tint = MaterialTheme.colorScheme.primary)
                            } else if (member.status != "ACTIVE") {
                                Text("已停用", fontSize = 12.sp, color = MaterialTheme.colorScheme.outline)
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun OrganizationDirectory(
    departments: List<OrganizationDepartment>,
    selectedId: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier,
) {
    val rows = remember(departments) { flattenDepartments(departments) }
    if (rows.isEmpty()) {
        EmptyState("暂无组织架构", "企业部门配置后会显示在这里", modifier)
        return
    }
    LazyColumn(modifier, contentPadding = PaddingValues(vertical = 10.dp)) {
        item {
            Text("按部门浏览", Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
        }
        items(rows, key = { it.department.id }) { row ->
            val childCount = departments.count { it.status == "ACTIVE" && it.parentId == row.department.id }
            ListItem(
                headlineContent = { Text(row.department.name) },
                supportingContent = { Text((if (row.depth == 0) "一级部门" else "${row.depth + 1} 级部门") +
                    if (childCount > 0) " · $childCount 个下级部门" else "") },
                leadingContent = { Icon(Icons.Default.CorporateFare, null) },
                trailingContent = {
                    if (row.department.id == selectedId) AssistChip(onClick = {}, enabled = false,
                        label = { Text("当前") })
                    else Icon(Icons.Default.ChevronRight, "查看部门成员")
                },
                modifier = Modifier.padding(start = (row.depth * 20).dp).clickable { onSelect(row.department.id) },
            )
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
) {
    val department = directoryMemberDepartmentLabel(member, departments)
    val manager = directoryMemberManagerLabel(member, directory)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("成员资料") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(member.displayName, size = 56)
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(member.displayName, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text("@${member.username}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                HorizontalDivider()
                ProfileValue("工号", member.employeeNo ?: "未设置")
                ProfileValue("主部门", department)
                ProfileValue("直属上级", manager)
                ProfileValue("账号状态", identityStatusLabel(member.status))
                Text("仅展示服务端允许的企业通讯录字段，不显示手机号、邮箱或内部标识。",
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.outline)
            }
        },
        confirmButton = {
            if (member.id != currentUserId && member.status == "ACTIVE") {
                Button(onChat) { Text("发起单聊") }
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
