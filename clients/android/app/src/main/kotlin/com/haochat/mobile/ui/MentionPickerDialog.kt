package com.haochat.mobile.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.haochat.mobile.group.MentionSelection
import com.haochat.mobile.model.GroupMember

@Composable
internal fun MentionPickerDialog(
    members: List<GroupMember>,
    currentUserId: String?,
    initial: MentionSelection,
    canMentionAll: Boolean,
    onApply: (MentionSelection) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var draft by remember(initial) { mutableStateOf(initial) }
    val visible = remember(members, currentUserId, query) {
        filterMentionMembers(members, currentUserId, query)
    }
    val issue = remember(members, draft, currentUserId, canMentionAll) {
        draft.issue(members, currentUserId, canMentionAll)
    }
    val selected = remember(draft, members) { members.filter { it.userId in draft.people } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("提及群成员") },
        text = {
            Column {
                OutlinedTextField(query, { query = it.take(80) }, Modifier.fillMaxWidth(),
                    placeholder = { Text("姓名或账号", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Default.Close, "清除搜索") }
                    }, singleLine = true)
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    if (issue != null) item { Text(issue, color = MaterialTheme.colorScheme.error) }
                    if (draft.everyone || draft.people.isNotEmpty()) item {
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TextButton({ draft = MentionSelection() }) { Text("清空") }
                            if (draft.everyone) Text("已选所有人")
                            selected.forEach { person ->
                                InputChip(true, { draft = draft.toggle(person.userId) },
                                    label = { Text(person.displayName, maxLines = 1) },
                                    trailingIcon = { Icon(Icons.Default.Close, "移除${person.displayName}") })
                            }
                        }
                    }
                    if (canMentionAll && query.isBlank()) item {
                        MentionRow("所有人", "与指定成员互斥", draft.everyone) { draft = draft.toggleAll() }
                    }
                    items(visible, key = { it.userId }) { member ->
                        MentionRow(member.displayName, "@${member.username} · ${groupRoleLabel(member.role)}",
                            member.userId in draft.people) { draft = draft.toggle(member.userId) }
                    }
                    if (visible.isEmpty()) item {
                        Text(if (query.isBlank()) "暂无可提及成员" else "没有匹配的成员", Modifier.padding(12.dp))
                    }
                }
            }
        },
        confirmButton = {
            Button({ onApply(draft) }, enabled = issue == null) {
                Text(if (draft.everyone) "完成 · 所有人" else "完成 · ${draft.people.size}")
            }
        },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

@Composable
private fun MentionRow(title: String, subtitle: String, checked: Boolean, toggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox) { toggle() }
        .heightIn(min = 58.dp).padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, onCheckedChange = null)
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
