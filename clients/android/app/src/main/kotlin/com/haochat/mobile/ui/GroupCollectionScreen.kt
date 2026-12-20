package com.haochat.mobile.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.haochat.mobile.MainUiState
import com.haochat.mobile.MainViewModel
import com.haochat.mobile.model.CollectionTask
import com.haochat.mobile.group.GroupWorkspaceKind
import com.haochat.mobile.group.groupStatus
import com.haochat.mobile.group.editableAnswers
import com.haochat.mobile.group.matchesDraft
import com.haochat.mobile.group.GroupTaskFocus
import com.haochat.mobile.group.taskFocus
import com.haochat.mobile.group.GroupTaskFilter
import com.haochat.mobile.group.GroupTaskPhase
import com.haochat.mobile.group.taskView
import java.time.Instant

@Composable
internal fun GroupCollectionScreen(state: MainUiState, viewModel: MainViewModel) {
    BackHandler(onBack = viewModel::closeCollectionTasks)
    val status = state.groupStatus(GroupWorkspaceKind.COLLECTION)
    val now = rememberGroupTaskNow()
    var filter by remember(state.session, state.selectedChat?.id) { mutableStateOf(GroupTaskFilter.ALL) }
    var query by remember(state.session, state.selectedChat?.id) { mutableStateOf("") }
    val tasks = state.collectionTasks.map { it.taskView(now) }
    val focus = taskFocus(status.targetId, tasks)
    val visible = when (focus) {
        GroupTaskFocus.LIST -> state.collectionTasks.filterIndexed { i, _ -> tasks[i].matches(filter, query) }
        GroupTaskFocus.FOUND -> state.collectionTasks.filter { it.id == status.targetId }
        GroupTaskFocus.UNAVAILABLE -> emptyList()
    }
    var createOpen by remember(state.session, state.selectedChat?.id) { mutableStateOf(false) }
    var editing by remember(state.session, state.selectedChat?.id) { mutableStateOf<CollectionTask?>(null) }
    var closing by remember(state.session, state.selectedChat?.id) { mutableStateOf<CollectionTask?>(null) }
    var resultTarget by remember(state.session, state.selectedChat?.id) { mutableStateOf<Pair<String, Boolean>?>(null) }
    val canManage = state.groups.firstOrNull { it.id == state.selectedChat?.id }?.role in setOf("OWNER", "ADMIN")
    LaunchedEffect(status.receipt) {
        if (status.receipt == "资料收集已发布") createOpen = false
        if (status.receipt == "资料已提交") editing = null
    }
    LaunchedEffect(status.accessDenied) { if (status.accessDenied) { createOpen = false; editing = null; closing = null; resultTarget = null } }
    GroupWorkspaceScaffold("资料收集", "按要求填写，提交进度一目了然", status, if (focus == GroupTaskFocus.LIST) tasks.size else visible.size, canManage,
        "暂无资料收集", viewModel::closeCollectionTasks, { createOpen = true }, viewModel.collectionWorkspace::refresh, viewModel.collectionWorkspace::showAll) {
        if (focus == GroupTaskFocus.LIST) GroupTaskFilters(tasks, filter, query, false, !status.writing, { filter = it }, { query = it })
        if (visible.isEmpty()) GroupTaskNoMatches { filter = GroupTaskFilter.ALL; query = "" }
        else
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(visible, key = { it.id }) { task ->
                CollectionTaskCard(task, status.ready, {
                    if (task.taskView(Instant.now()).phase == GroupTaskPhase.ACTIVE) editing = task else resultTarget = task.id to true
                }, { closing = task }, { resultTarget = task.id to false }, now)
            }
        }
    }
    if (createOpen) CreateCollectionTaskDialog(status, viewModel.collectionWorkspace::refresh,
        { createOpen = false }, viewModel::createCollectionTask)
    editing?.let { snapshot ->
        val current = state.collectionTasks.firstOrNull { it.id == snapshot.id }
        val user = state.session?.userId.orEmpty()
        val same = current?.matchesDraft(snapshot, user) == true
        val permitted = current != null && current.groupId == state.selectedChat?.id &&
            current.editableAnswers(user) != null && !status.accessDenied
        if (permitted) key(snapshot.id, snapshot.mySubmission, snapshot.fields, snapshot.title, snapshot.description, snapshot.dueAt) {
            CollectionSubmissionDialog(snapshot, user, status,
                canSubmit = same && current?.taskView(now)?.phase == GroupTaskPhase.ACTIVE,
                changed = !same, onReload = { editing = current }, onRetry = viewModel.collectionWorkspace::refresh,
                onDismiss = { editing = null }) { viewModel.submitCollectionTask(snapshot, it) }
        } else if (!status.loading) {
            AlertDialog(onDismissRequest = { editing = null }, title = { Text("资料不可用") },
                text = { Text("任务或填写权限已变化，请关闭后刷新。") },
                confirmButton = { TextButton({ editing = null }) { Text("关闭") } })
        }
    }
    closing?.let { task -> ConfirmCloseGroupTask("关闭资料收集", task.title, { closing = null }) {
        closing = null
        viewModel.closeCollectionTask(task.id)
    } }
    resultTarget?.let { (taskId, ownOnly) ->
        CollectionResultsSheet(state.collectionTasks.firstOrNull { it.id == taskId }, state.session?.userId.orEmpty(), ownOnly,
            status, viewModel.collectionWorkspace::refresh, { resultTarget = null })
    }
}

@Composable
internal fun CollectionTaskCard(task: CollectionTask, enabled: Boolean, onFill: () -> Unit, onClose: () -> Unit,
    onViewResults: () -> Unit = {}, now: Instant = Instant.now()) {
    val phase = task.taskView(now).phase
    val active = phase == GroupTaskPhase.ACTIVE
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(task.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                GroupTaskStatus(phase.label)
            }
            if (task.description.isNotBlank()) Text(task.description, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("累计 ${task.submittedCount} 人提交 · 当前群 ${task.memberCount} 人 · ${task.fields.size} 项内容", style = MaterialTheme.typography.labelMedium)
            Text("截止 ${EventTime.SHORT.display(task.dueAt)}", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            task.mySubmission?.let {
                Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("你已提交", fontWeight = FontWeight.SemiBold)
                        Text(if (active) "截止前可以重新打开并更新自己的资料。" else "当前不可更新，仍可查看自己的提交内容。",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (active) Button(onFill, Modifier.fillMaxWidth(), enabled = enabled) {
                Text(if (task.mySubmission == null) "填写并提交" else "查看与更新我的资料")
            }
            else if (task.mySubmission != null) OutlinedButton(onFill, Modifier.fillMaxWidth(), enabled = enabled) { Text("查看我的提交") }
            if (task.canManage) {
                if (task.submissions.isNotEmpty()) {
                    HorizontalDivider()
                    Text("已收到 ${task.submissions.size} 份资料", style = MaterialTheme.typography.labelLarge)
                }
                OutlinedButton(onViewResults, Modifier.fillMaxWidth(), enabled = enabled) { Text("查看收集结果") }
                if (active) TextButton(onClose, enabled = enabled) { Text("关闭收集") }
            }
        }
    }
}



internal fun collectionStatusLabel(status: String): String = when (status) {
    "OPEN" -> "收集中"
    "CLOSED" -> "已关闭"
    else -> "已截止"
}
