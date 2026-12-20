package com.haochat.mobile.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.filled.HowToVote
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.haochat.mobile.group.GroupSummaryState
import com.haochat.mobile.group.GroupTaskSummary
import com.haochat.mobile.group.GroupTaskShortcut
import com.haochat.mobile.group.GroupWorkspaceKind
import com.haochat.mobile.group.shortcut
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow

@Composable
internal fun GroupWorkspaceQuickBar(state: GroupSummaryState, onRefresh: () -> Unit,
    onPolls: () -> Unit, onCheckIns: () -> Unit, onCollections: () -> Unit,
    onFocus: (GroupSummaryState, GroupTaskShortcut) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (state.loading) {
                CircularProgressIndicator(Modifier.padding(8.dp).size(16.dp), strokeWidth = 2.dp)
                Text("正在读取群协作…", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else if (state.error != null) {
                Text(state.error, Modifier.weight(1f).padding(horizontal = 8.dp), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                val summary = state.summary
                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (summary != null && summary.groupId == state.groupId) {
                        PriorityTaskLink(state, onFocus)
                    }
                    WorkspaceChip("投票", summary?.polls, Icons.Default.HowToVote, onPolls)
                    WorkspaceChip("签到", summary?.checkIns, Icons.Default.LocationOn, onCheckIns)
                    WorkspaceChip("收集", summary?.collections, Icons.AutoMirrored.Filled.Assignment, onCollections)
                }
            }
            IconButton(onRefresh, enabled = !state.loading) { Icon(Icons.Default.Refresh, "刷新群协作摘要", Modifier.size(18.dp)) }
        }
    }
}

@Composable
private fun PriorityTaskLink(state: GroupSummaryState, onFocus: (GroupSummaryState, GroupTaskShortcut) -> Unit) {
    val task = state.summary?.shortcut(rememberGroupTaskNow()) ?: return
    val kind = when (task.kind) {
        GroupWorkspaceKind.POLL -> "投票"
        GroupWorkspaceKind.CHECK_IN -> "签到"
        GroupWorkspaceKind.COLLECTION -> "收集"
    }
    val label = if (task.pending) "待办 · $kind" else "进行中 · $kind"
    val title = task.link.title.replace('\n', ' ').replace('\r', ' ').trim()
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer) {
        Column(Modifier.widthIn(max = 212.dp).heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClickLabel = "打开群$kind") { onFocus(state, task) }
            .padding(horizontal = 10.dp, vertical = 4.dp), verticalArrangement = Arrangement.Center) {
            Text(title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("$label  ${EventTime.SHORT.display(task.link.endsAt)} 截止",
                style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun WorkspaceChip(label: String, summary: GroupTaskSummary?, icon: ImageVector, onOpen: () -> Unit) {
    AssistChip(onOpen, label = {
        Text(when {
            summary == null -> label
            summary.pendingForMeCount > 0 -> "$label · ${summary.pendingForMeCount} 待我处理"
            summary.activeCount > 0 -> "$label · ${summary.activeCount} 进行中"
            else -> label
        }, style = MaterialTheme.typography.labelMedium)
    }, leadingIcon = { Icon(icon, null, Modifier.size(16.dp)) })
}
