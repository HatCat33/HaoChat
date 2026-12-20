package com.haochat.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.haochat.mobile.group.GroupWorkspaceState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GroupWorkspaceScaffold(
    title: String,
    subtitle: String,
    status: GroupWorkspaceState,
    count: Int,
    canManage: Boolean,
    emptyTitle: String,
    onBack: () -> Unit,
    onCreate: () -> Unit,
    onRefresh: () -> Unit,
    onShowAll: () -> Unit,
    operationLabel: String = "正在提交…",
    content: @Composable ColumnScope.() -> Unit,
) {
    Scaffold(topBar = {
        HaoChatDetailTopBar(title, onBack, subtitle = subtitle) {
            IconButton(onRefresh, enabled = !status.writing && !status.loading) { Icon(Icons.Default.Refresh, "刷新$title") }
            if (canManage && status.targetId == null) IconButton(onCreate, enabled = status.ready) { Icon(Icons.Default.Add, "创建$title") }
        }
    }) { padding ->
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(padding)) {
            if (status.writing) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(operationLabel, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall)
            }
            status.receipt?.let {
                Text(it, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.primary)
            }
            status.error?.let {
                Surface(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.errorContainer) {
                    Column(Modifier.padding(12.dp)) {
                        Text(it, color = MaterialTheme.colorScheme.onErrorContainer)
                        TextButton(onRefresh, enabled = !status.writing && !status.loading) { Text("重新加载") }
                    }
                }
            }
            if (status.targetId != null && !status.loading && status.error == null) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (count == 0) "当前列表中找不到该任务" else "来自群聊 · $title",
                        Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    TextButton(onShowAll, enabled = !status.writing) { Text("查看全部") }
                }
            }
            when {
                status.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                count == 0 && status.error != null -> Unit
                count == 0 && status.targetId != null -> EmptyState("任务暂不可用", "请刷新核对或查看全部任务", Modifier.weight(1f))
                count == 0 -> EmptyState(emptyTitle, if (canManage) "点击右上角创建" else "等待群管理员创建", Modifier.weight(1f))
                else -> content()
            }
        }
    }
}

@Composable
internal fun ConfirmCloseGroupTask(title: String, subject: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) },
        text = { Text("确定关闭“$subject”？关闭后群成员将不能继续提交，已有记录会保留。") },
        confirmButton = { Button(onConfirm, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) { Text("确认关闭") } },
        dismissButton = { TextButton(onDismiss) { Text("取消") } })
}

@Composable
internal fun GroupTaskStatus(label: String) {
    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.secondaryContainer) {
        Text(label, Modifier.padding(horizontal = 10.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer)
    }
}
