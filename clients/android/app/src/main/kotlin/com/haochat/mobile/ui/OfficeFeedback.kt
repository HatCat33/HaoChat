package com.haochat.mobile.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.haochat.mobile.office.OfficeStatus

@Composable
internal fun OfficeFeedback(status: OfficeStatus, retry: () -> Unit, opening: Boolean = false) {
    val problems = status.summary()
    if (opening || status.loading || status.writing) LinearProgressIndicator(Modifier.fillMaxWidth())
    val info = if (status.writing) "正在提交，请稍候…" else status.receipt
    info?.let {
        Text(it, Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
    }
    if (!status.loading && problems != null) {
        Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
            Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(problems, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                TextButton(retry, enabled = !status.writing) { Text("刷新") }
            }
        }
    }
}
