package com.haochat.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.haochat.mobile.*
import com.haochat.mobile.model.BusinessSpace

@Composable
internal fun WorkbenchScreen(state: MainUiState, viewModel: MainViewModel, modifier: Modifier,
    listState: androidx.compose.foundation.lazy.LazyListState) {
    val agenda = remember(state.approvalTasks, state.announcements, state.groups) {
        workbenchAgenda(state.approvalTasks, state.announcements, state.groups.map { it.id }.toSet())
    }
    val busy = state.workbenchLoading
    val warning = state.workbenchWarning
    val verified = state.workbenchLoaded && !busy && warning == null
    LazyColumn(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), state = listState, contentPadding = PaddingValues(bottom = 20.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(agendaTitle(agenda.count, state.workbenchLoaded, busy, warning != null),
                    Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                IconButton(viewModel::loadWorkbench, enabled = !busy) { Icon(Icons.Default.Refresh, "刷新工作台") }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (warning != null) TextButton(viewModel::loadWorkbench, enabled = !busy,
                modifier = Modifier.padding(horizontal = 8.dp)) { Text("$warning · 重试") }
        }
        item {
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Column {
                    WorkbenchQueue("待我审批", agenda.taskCount, Icons.Default.Approval, verified,
                        onAll = {
                            viewModel.selectApprovalView(ApprovalView.TASKS)
                            viewModel.openApprovals()
                        })
                    agenda.tasks.forEach { task ->
                        AgendaItem(task.title, "${task.applicantName} · ${task.stepName}", task.createdAt) {
                            viewModel.openWorkbenchTask(task)
                        }
                    }
                }
            }
        }
        item {
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Column {
                    WorkbenchQueue("群公告", agenda.announcementCount, Icons.Default.Campaign, verified,
                        onAll = viewModel::openAnnouncements)
                    agenda.bulletins.forEach { item ->
                        AgendaItem(item.groupName, "${item.publishedByDisplayName} · 待确认", item.publishedAt) {
                            viewModel.announcementCenter.open(item.key)
                        }
                    }
                }
            }
        }
        item {
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Column {
                    Text("日常协作", Modifier.padding(start = 16.dp, top = 14.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    WorkspaceAction(Icons.Default.CalendarMonth, "考勤",
                        if (!verified && state.attendanceToday == null) "查看今日考勤" else attendanceWorkbenchSubtitle(state.attendanceToday),
                        viewModel::openAttendance)
                    HorizontalDivider(Modifier.padding(start = 56.dp), thickness = 0.5.dp)
                    WorkspaceAction(Icons.Default.Description, "文档中心", "我的文档、共享空间与草稿", viewModel::openDocumentCenter)
                    HorizontalDivider(Modifier.padding(start = 56.dp), thickness = 0.5.dp)
                    WorkspaceAction(Icons.Default.Folder, "安全文件",
                        if (!verified && state.fileLibrary.isEmpty()) "进入文件库" else fileLibrarySubtitle(state.fileLibrary),
                        viewModel::openFileLibrary)
                    HorizontalDivider(Modifier.padding(start = 56.dp), thickness = 0.5.dp)
                    WorkspaceAction(Icons.Default.Hub, "业务空间", businessSpaceWorkbenchSubtitle(state.businessSpaces),
                        viewModel::openBusinessSpaces)
                }
            }
        }
    }
}

@Composable
internal fun WorkbenchQueue(
    title: String, count: Int, icon: ImageVector, complete: Boolean, onAll: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "查看全部$title", onClick = onAll)
        .heightIn(min = 56.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Text(title, Modifier.padding(horizontal = 10.dp).weight(1f), fontWeight = FontWeight.SemiBold)
        if (count > 0) Badge { Text(if (count > 99) "99+" else count.toString()) }
        else if (complete) Text("暂无待办", style = MaterialTheme.typography.labelSmall)
        Icon(Icons.Default.ChevronRight, null, Modifier.padding(start = 6.dp))
    }
}

@Composable
internal fun AgendaItem(title: String, subtitle: String, rawTime: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
        .heightIn(min = 60.dp).padding(start = 50.dp, end = 16.dp, top = 6.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(subtitle, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(formatConversationTime(rawTime), Modifier.padding(start = 8.dp),
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    HorizontalDivider(Modifier.padding(start = 50.dp), thickness = 0.5.dp)
}

@Composable
private fun WorkspaceAction(icon: ImageVector, title: String, subtitle: String, action: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(role = Role.Button, onClick = action),
        headlineContent = { Text(title, fontWeight = FontWeight.SemiBold) },
        supportingContent = { Text(subtitle) },
        leadingContent = { Icon(icon, null, tint = MaterialTheme.colorScheme.primary) },
        trailingContent = { Icon(Icons.Default.ChevronRight, null) },
    )
}

internal fun businessSpaceWorkbenchSubtitle(spaces: List<BusinessSpace>): String = when {
    spaces.isEmpty() -> "区域协作与成员审批"
    spaces.any { it.pendingRequests.isNotEmpty() } -> "${spaces.sumOf { it.pendingRequests.size }} 项加入申请待处理"
    else -> "${spaces.size} 个可见空间"
}
