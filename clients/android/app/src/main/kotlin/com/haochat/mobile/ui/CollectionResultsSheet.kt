package com.haochat.mobile.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.haochat.mobile.group.GroupWorkspaceState
import com.haochat.mobile.group.collectionAnswers
import com.haochat.mobile.group.filterCollectionSubmissions
import com.haochat.mobile.group.visibleCollectionSubmissions
import com.haochat.mobile.model.CollectionSubmission
import com.haochat.mobile.model.CollectionTask

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CollectionResultsSheet(task: CollectionTask?, actorId: String, ownOnly: Boolean,
    status: GroupWorkspaceState, onRetry: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        CollectionResultsContent(task, actorId, ownOnly, status, onRetry,
            Modifier.fillMaxWidth().fillMaxHeight(0.92f).navigationBarsPadding())
    }
}

@Composable
internal fun CollectionResultsContent(task: CollectionTask?, actorId: String, ownOnly: Boolean,
    status: GroupWorkspaceState, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    var query by remember(task?.id, actorId) { mutableStateOf("") }
    var selectedId by remember(task?.id, actorId) { mutableStateOf<String?>(null) }
    val safeToShow = !status.loading && !status.blocked && !status.accessDenied
    val visible = if (task != null && safeToShow) visibleCollectionSubmissions(task, actorId, ownOnly) else emptyList()
    val personal = ownOnly || task?.canManage != true
    val selected = if (personal) visible.firstOrNull() else visible.firstOrNull { it.id == selectedId }
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!personal && selectedId != null) IconButton({ selectedId = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回提交列表") }
            Column(Modifier.weight(1f)) {
                Text(if (personal) "我的提交资料" else "收集结果", style = MaterialTheme.typography.titleLarge)
                task?.title?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        HorizontalDivider()
        when {
            status.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            !safeToShow || task == null -> Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(status.error ?: "该任务当前不可查看，请返回或刷新核对。", color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onRetry, enabled = !status.writing && !status.loading) { Text("刷新核对") }
            }
            selected != null -> CollectionSubmissionDetail(task, selected, Modifier.weight(1f))
            personal -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) { Text("你尚未提交资料。") }
            selectedId != null -> Column(Modifier.padding(24.dp)) {
                Text("该条材料当前不可查看。")
                TextButton({ selectedId = null }) { Text("返回提交列表") }
            }
            else -> {
                OutlinedTextField(query, { query = it.take(120) }, Modifier.fillMaxWidth().padding(16.dp),
                    label = { Text("按提交人姓名查找") }, leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true)
                val filtered = filterCollectionSubmissions(visible, query)
                Text("${filtered.size} 条${if (query.isNotBlank()) "匹配结果" else "提交记录"} · 最近更新在前",
                    Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (filtered.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(if (query.isBlank()) "暂时没有提交记录。" else "没有匹配的提交人。")
                } else LazyColumn(Modifier.weight(1f)) {
                    items(filtered, key = { it.id }) { submission ->
                        Row(Modifier.fillMaxWidth().clickable { selectedId = submission.id }
                            .padding(horizontal = 16.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(submission.submitterDisplayName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                Text("更新于 ${EventTime.SHORT.display(submission.updatedAt)}", style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    }
                }
            }
        }
    }
}

@Composable
internal fun CollectionSubmissionDetail(task: CollectionTask, submission: CollectionSubmission, modifier: Modifier = Modifier) {
    LazyColumn(modifier.fillMaxWidth(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(submission.submitterDisplayName, style = MaterialTheme.typography.titleMedium)
                Text("首次提交 ${EventTime.AUDIT.display(submission.submittedAt)}", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("最近更新 ${EventTime.AUDIT.display(submission.updatedAt)}", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("只读查看 · ${collectionStatusLabel(task.status)}", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary)
            }
        }
        items(collectionAnswers(task.fields, submission), key = { it.field.fieldKey }) { answer ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HorizontalDivider()
                Text(answer.field.label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(answer.value.ifBlank { "未填写" }, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}
