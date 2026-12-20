package com.haochat.mobile.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.haochat.mobile.model.DirectoryMember
import com.haochat.mobile.model.GroupTemplate
import com.haochat.mobile.model.OrganizationDepartment

import com.haochat.mobile.group.GroupCreation
import com.haochat.mobile.group.GROUP_INVITEE_LIMIT

@Composable
internal fun CandidateRoster(description: String, people: List<DirectoryMember>) {
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 380.dp)) {
        item { Text(description, Modifier.padding(bottom = 10.dp)) }
        items(people, key = { it.id }) { member ->
            HorizontalDivider()
            ListItem(headlineContent = { Text(member.displayName) },
                supportingContent = { Text(groupCandidateSupportingText(member)) })
        }
    }
}

@Composable
private fun RadioButtonRow(
    selected: Boolean,
    label: String,
    description: String,
    onSelect: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onSelect), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, onSelect)
        Column {
            Text(label, fontWeight = FontWeight.Medium)
            Text(description, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun CreateGroupDialog(
    directory: List<DirectoryMember>,
    departments: List<OrganizationDepartment>,
    selectedDepartmentId: String?,
    templates: List<GroupTemplate>,
    loading: Boolean,
    onSelectDepartment: (String?) -> Unit,
    onDismiss: () -> Unit,
    onReview: () -> Unit,
    creating: Boolean,
    issue: String?,
    onCreate: (GroupCreation) -> Unit,
    candidatesError: String? = null,
    onRetryCandidates: () -> Unit = {},
) {
    var name by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(emptyMap<String, DirectoryMember>()) }
    var confirm by remember { mutableStateOf(false) }
    var groupType by remember { mutableStateOf("STANDARD") }
    var chosen by remember { mutableStateOf<GroupTemplate?>(null) }
    val visible = remember(directory, query) { filterGroupCandidates(directory, query) }
    val selectionSummary = remember(selected) { groupCandidateSelectionSummary(selected.values) }
    val templateValid = chosen == null || templates.any { it == chosen }
    val valid = !creating && !loading && candidatesError == null && templateValid &&
        name.isNotBlank() && selected.size in 1..GROUP_INVITEE_LIMIT
    val description = chosen?.let { "模板“${it.name}” · ${groupTemplatePolicySummary(it)}" } ?: "未使用群模板"
    if (confirm) {
        AlertDialog(
            onDismissRequest = { if (!creating) confirm = false },
            title = { Text("确认创建${groupTypeLabel(groupType)}？") },
            text = {
                Column {
                    if (creating) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (issue != null) Text(issue, color = MaterialTheme.colorScheme.error)
                    if (!templateValid && !loading) Text("群模板已变更，请返回重新选择", color = MaterialTheme.colorScheme.error)
                    CandidateReadFeedback(loading, candidatesError, onRetryCandidates)
                    CandidateRoster(groupCandidateConfirmationText(name, selected.values, inviting = false) +
                        "\n$description", selectionSummary.members)
                }
            },
            confirmButton = {
                Button({ onCreate(GroupCreation(name.trim(), selected.values.toList(), groupType, chosen)) },
                    enabled = valid && issue == null) { Text(if (creating) "正在创建" else "确认创建") }
            },
            dismissButton = { TextButton({ confirm = false }, enabled = !creating) { Text("返回修改") } },
        )
        return
    }
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    AlertDialog(
        onDismissRequest = { if (!creating) onDismiss() },
        title = { Text("新建企业群") },
        text = {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 560.dp), state = list) {
                item {
                    OutlinedTextField(name, { name = it.take(120) }, Modifier.fillMaxWidth(),
                        label = { Text("群名称") }, singleLine = true)
                    Row(Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("STANDARD", "DEPARTMENT", "PROJECT", "BUSINESS_SPACE").forEach { type ->
                            FilterChip(groupType == type, { groupType = type; chosen = null },
                                label = { Text(groupTypeLabel(type)) })
                        }
                    }
                    if (templates.any { it.groupType == groupType } || chosen != null) {
                        RadioButtonRow(chosen == null, "不使用模板", "默认正常发言，成员列表全体可见") { chosen = null }
                        templates.filter { it.groupType == groupType }.forEach { template ->
                            RadioButtonRow(chosen == template, template.name, groupTemplatePolicySummary(template)) {
                                chosen = template
                            }
                        }
                    }
                    if (!templateValid && !loading) Text("群模板已变更，请重新选择", color = MaterialTheme.colorScheme.error)
                    DepartmentCandidateFilter(departments, selectedDepartmentId, onSelectDepartment)
                    OutlinedTextField(query, { query = it.take(80) }, Modifier.fillMaxWidth(),
                        placeholder = { Text("搜索同事") }, leadingIcon = { Icon(Icons.Default.Search, null) },
                        singleLine = true)
                    GroupCandidateSelectionPanel(selectionSummary, { selected = selected - it }, { selected = emptyMap() })
                    CandidateReadFeedback(loading, candidatesError, onRetryCandidates)
                    if (selected.size == GROUP_INVITEE_LIMIT) Text("已选满 499 人，请先移除再添加")
                }
                items(visible, key = { it.id }) { member ->
                    val checked = member.id in selected
                    val enabled = checked || selected.size < GROUP_INVITEE_LIMIT
                    ListItem(
                        headlineContent = { Text(member.displayName) },
                        supportingContent = { Text(groupCandidateSupportingText(member)) },
                        leadingContent = { Checkbox(checked, null, enabled = enabled) },
                        modifier = Modifier.toggleable(value = checked, enabled = enabled,
                            role = androidx.compose.ui.semantics.Role.Checkbox) {
                            selected = if (it) selected + (member.id to member) else selected - member.id
                        },
                    )
                }
                if (visible.isEmpty() && !loading && candidatesError == null) item { Text("没有匹配的在职同事", Modifier.padding(16.dp)) }
            }
        },
        confirmButton = {
            Button({
                onReview()
                confirm = true
            }, enabled = valid) { Text("核对名单 · ${selected.size}") }
        },
        dismissButton = { TextButton(onDismiss, enabled = !creating) { Text("取消") } },
    )
}
