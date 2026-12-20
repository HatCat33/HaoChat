package com.haochat.mobile.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.haochat.mobile.group.GroupManagementState

@Composable
internal fun GroupManagementFeedback(status: GroupManagementState, onRetry: () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (status.loading || status.writing) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(if (status.writing) "正在提交，请稍候…" else "正在读取群详情…", style = MaterialTheme.typography.bodySmall)
        }
        status.receipt?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        status.error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            TextButton(onRetry, enabled = !status.loading && !status.writing) { Text("刷新核对") }
        }
    }
}

@Composable
internal fun CandidateReadFeedback(loading: Boolean, error: String?, onRetry: () -> Unit) {
    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
    error?.let {
        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        TextButton(onRetry, enabled = !loading) { Text("重新加载候选人") }
    }
}
