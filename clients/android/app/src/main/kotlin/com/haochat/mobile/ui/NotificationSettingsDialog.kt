package com.haochat.mobile.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.haochat.mobile.NotificationDraft
import com.haochat.mobile.model.NotificationPreference
import com.haochat.mobile.notificationCategories
import com.haochat.mobile.notificationTime

@Composable
internal fun NotificationSettingsDialog(
    saved: NotificationPreference,
    saving: Boolean,
    issue: String?,
    onDismiss: () -> Unit,
    onSave: (NotificationDraft) -> Unit,
) {
    val initial = remember(saved) { NotificationDraft(saved) }
    var draft by remember(saved) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("通知偏好") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("定时免打扰", Modifier.weight(1f))
                    Switch(draft.quiet, { draft = draft.copy(quiet = it) }, enabled = !saving)
                }
                if (draft.quiet) {
                    TimeEntry("开始", draft.start, !saving) { draft = draft.copy(start = it) }
                    TimeEntry("结束", draft.end, !saving) { draft = draft.copy(end = it) }
                    if (draft.problem == null) {
                        val end = if (draft.crossesMidnight) "次日 " else ""
                        Text("每天 ${draft.start} 至 $end${draft.end}", color = MaterialTheme.colorScheme.primary)
                    }
                }
                draft.problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                HorizontalDivider()
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("通知显示正文")
                        Text(if (saved.enterprisePreviewEnabled) "关闭后隐藏消息内容" else "企业已强制隐藏正文",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(saved.enterprisePreviewEnabled && draft.preview,
                        { draft = draft.copy(preview = it) }, enabled = !saving && saved.enterprisePreviewEnabled)
                }
                Text("静音以下分类的系统提醒", style = MaterialTheme.typography.titleSmall)
                Text("免打扰按设备当地时间生效，结束后补发仍未读的提醒。群内提及归入群协作。应用内未读保留，系统提醒始终隐藏正文。",
                    style = MaterialTheme.typography.bodySmall)
                notificationCategories.forEach { (key, title) ->
                    val checked = key in draft.muted
                    Row(Modifier.fillMaxWidth().toggleable(checked, enabled = !saving, role = Role.Checkbox) {
                        draft = draft.copy(muted = if (it) draft.muted + key else draft.muted - key)
                    }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked, onCheckedChange = null, enabled = !saving)
                        Text(title, Modifier.padding(start = 12.dp))
                    }
                }
                if (saving) LinearProgressIndicator(Modifier.fillMaxWidth())
                issue?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button({ onSave(draft) }, enabled = !saving && draft != initial && draft.problem == null) {
                Text(if (saving) "保存中" else if (issue == null) "保存" else "重试保存")
            }
        },
        dismissButton = { TextButton(onDismiss, enabled = !saving) { Text("取消") } },
    )
}

@Composable
private fun TimeEntry(title: String, value: String, enabled: Boolean, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = { if (it.length <= 8) onChange(it) },
        label = { Text("$title HH:mm") }, enabled = enabled, singleLine = true,
        isError = notificationTime(value) == null, modifier = Modifier.fillMaxWidth(),
    )
}
