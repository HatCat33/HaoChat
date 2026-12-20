package com.haochat.mobile.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.haochat.mobile.MainUiState
import com.haochat.mobile.MainViewModel
import com.haochat.mobile.model.GroupPoll
import com.haochat.mobile.group.GroupWorkspaceKind
import com.haochat.mobile.group.GroupWorkspaceState
import com.haochat.mobile.group.groupStatus
import com.haochat.mobile.group.PollDraft
import com.haochat.mobile.group.PollResultRule
import com.haochat.mobile.group.pollDeadlineProblem
import com.haochat.mobile.group.GroupTaskFocus
import com.haochat.mobile.group.taskFocus
import com.haochat.mobile.group.GroupTaskFilter
import com.haochat.mobile.group.GroupTaskPhase
import com.haochat.mobile.group.taskView
import com.haochat.mobile.group.voteSelection
import java.time.Instant
import java.time.temporal.ChronoUnit

@Composable
internal fun GroupPollScreen(state: MainUiState, viewModel: MainViewModel) {
    BackHandler(onBack = viewModel::closeGroupPolls)
    val status = state.groupStatus(GroupWorkspaceKind.POLL)
    val now = rememberGroupTaskNow()
    var filter by remember(state.session, state.selectedChat?.id) { mutableStateOf(GroupTaskFilter.ALL) }
    var query by remember(state.session, state.selectedChat?.id) { mutableStateOf("") }
    val tasks = state.groupPolls.map { it.taskView(now) }
    val focus = taskFocus(status.targetId, tasks)
    val visible = when (focus) {
        GroupTaskFocus.LIST -> state.groupPolls.filterIndexed { i, _ -> tasks[i].matches(filter, query) }
        GroupTaskFocus.FOUND -> state.groupPolls.filter { it.id == status.targetId }
        GroupTaskFocus.UNAVAILABLE -> emptyList()
    }
    var createOpen by remember(state.session, state.selectedChat?.id) { mutableStateOf(false) }
    var closePoll by remember(state.session, state.selectedChat?.id) { mutableStateOf<GroupPoll?>(null) }
    val canManage = state.groups.firstOrNull { it.id == state.selectedChat?.id }?.role in setOf("OWNER", "ADMIN")
    LaunchedEffect(status.receipt) { if (status.receipt == "投票已创建") createOpen = false }
    LaunchedEffect(status.accessDenied) { if (status.accessDenied) { createOpen = false; closePoll = null } }
    GroupWorkspaceScaffold("群投票", "结果按发起人设置的规则展示", status, if (focus == GroupTaskFocus.LIST) tasks.size else visible.size, canManage,
        "暂无群投票", viewModel::closeGroupPolls, { createOpen = true }, viewModel.pollWorkspace::refresh, viewModel.pollWorkspace::showAll) {
        if (focus == GroupTaskFocus.LIST) GroupTaskFilters(tasks, filter, query, false, !status.writing, { filter = it }, { query = it })
        if (visible.isEmpty()) GroupTaskNoMatches { filter = GroupTaskFilter.ALL; query = "" }
        else
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(visible, key = { it.id }) { poll ->
                GroupPollCard(poll, status.ready, { viewModel.voteGroupPoll(poll, it) }, { closePoll = poll }, now)
            }
        }
    }
    if (createOpen) CreateGroupPollDialog(status, viewModel.pollWorkspace::refresh, { createOpen = false }) { draft ->
        viewModel.createGroupPoll(draft.title, draft.description, draft.multiple, draft.anonymous,
            draft.closesAt.toString(), draft.options, draft.resultRule.name, draft.maxChoices)
    }
    closePoll?.let { poll ->
        ConfirmCloseGroupTask("关闭投票", poll.title, { closePoll = null }) {
            closePoll = null
            viewModel.closeGroupPoll(poll.id)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GroupPollCard(poll: GroupPoll, enabled: Boolean, onVote: (List<String>) -> Unit, onClose: () -> Unit,
    now: Instant = Instant.now()) {
    var selected by remember(poll.id, poll.options.filter { it.selectedByMe }.map { it.id }) {
        mutableStateOf(poll.options.filter { it.selectedByMe }.map { it.id }.toSet())
    }
    val phase = poll.taskView(now).phase
    val active = phase == GroupTaskPhase.ACTIVE && enabled
    val ordered = poll.voteSelection(selected, now)
    var review by remember(poll, selected, active) { mutableStateOf(false) }
    if (review && active && ordered != null) {
        AlertDialog(onDismissRequest = { review = false }, title = { Text("确认投票") },
            text = {
                LazyColumn(Modifier.heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item { Text(poll.title, style = MaterialTheme.typography.titleMedium) }
                    item { Text(if (poll.anonymous) "匿名投票" else "非匿名投票") }
                    items(poll.options.filter { it.id in selected }) { Text("• ${it.label}") }
                    if (poll.options.any { it.selectedByMe }) item { Text("提交后将替换上次选择。") }
                }
            }, confirmButton = { Button({
                if (review) { review = false; onVote(ordered) }
            }) { Text("确认投票") } }, dismissButton = { TextButton({ review = false }) { Text("返回修改") } })
    }
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(poll.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                GroupTaskStatus(phase.label)
            }
            if (poll.description.isNotBlank()) Text(poll.description, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("${if (poll.pollType == "SINGLE") "单选" else "最多选 ${poll.maxChoices} 项"} · ${if (poll.anonymous) "匿名投票" else "非匿名投票"}",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!poll.resultsVisible) Text(PollResultRule.entries.firstOrNull { it.name == poll.resultVisibility }?.explanation
                ?: "选项票数暂不可见。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            poll.options.forEach { option ->
                val chosen = option.id in selected
                val selectable = active && (chosen || poll.pollType == "SINGLE" || selected.size < poll.maxChoices)
                Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
                    color = if (chosen) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow) {
                    Column(Modifier.selectable(selected = chosen, enabled = selectable,
                        role = if (poll.pollType == "SINGLE") Role.RadioButton else Role.Checkbox,
                        onClick = {
                            selected = when {
                                poll.pollType == "SINGLE" -> setOf(option.id)
                                chosen -> selected - option.id
                                selected.size < poll.maxChoices -> selected + option.id
                                else -> selected
                            }
                        }).padding(horizontal = 10.dp, vertical = 6.dp)) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (poll.pollType == "SINGLE") RadioButton(chosen, onClick = null, enabled = selectable)
                            else Checkbox(chosen, onCheckedChange = null, enabled = selectable)
                            Text(option.label, Modifier.weight(1f).padding(horizontal = 10.dp))
                            if (poll.resultsVisible && option.voteCount != null) Text("${option.voteCount} 票", style = MaterialTheme.typography.labelMedium)
                        }
                        if (poll.resultsVisible && poll.participantCount > 0 && option.voteCount != null) LinearProgressIndicator(
                            progress = { (option.voteCount.toFloat() / poll.participantCount).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp))
                    }
                }
            }
            Text("${poll.participantCount} 人参与 · 截止 ${EventTime.SHORT.display(poll.closesAt)}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (active && poll.pollType == "MULTIPLE") {
                Text("已选 ${selected.size} / ${poll.maxChoices}" +
                    if (selected.size >= poll.maxChoices) " · 已达上限，取消一项后可重选" else "",
                    style = MaterialTheme.typography.bodySmall)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ review = true }, enabled = active && ordered != null) {
                    Text(if (poll.options.any { it.selectedByMe }) "更新选择" else "提交投票")
                }
                if (poll.canManage && phase == GroupTaskPhase.ACTIVE) OutlinedButton(onClose, enabled = enabled) { Text("提前关闭") }
            }
        }
    }
}

@Composable
private fun CreateGroupPollDialog(status: GroupWorkspaceState, onRetry: () -> Unit, onDismiss: () -> Unit,
        onCreate: (PollDraft) -> Unit) {
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var optionsText by remember { mutableStateOf("") }
    var multiple by remember { mutableStateOf(false) }
    var anonymous by remember { mutableStateOf(false) }
    var maxChoices by remember { mutableStateOf("2") }
    var resultRule by remember { mutableStateOf(PollResultRule.ALWAYS) }
    var closesAt by remember { mutableStateOf(Instant.now().plus(24, ChronoUnit.HOURS)) }
    var deadlineSelectionValid by remember { mutableStateOf(true) }
    val options = optionsText.lines().map(String::trim).filter(String::isNotEmpty)
    AlertDialog(onDismissRequest = { if (!status.writing) onDismiss() }, title = { Text("创建群投票") }, text = {
        Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(title, { title = it.take(200) }, enabled = !status.writing, label = { Text("投票标题") })
            OutlinedTextField(description, { description = it.take(1000) }, enabled = !status.writing, label = { Text("说明（可选）") })
            OutlinedTextField(optionsText, { optionsText = it.take(3000) }, enabled = !status.writing,
                label = { Text("选项，每行一个（2–12 个）") }, minLines = 3)
            Row { Checkbox(multiple, { multiple = it }, enabled = !status.writing); Text("允许多选", Modifier.padding(top = 12.dp)) }
            if (multiple) OutlinedTextField(maxChoices, { maxChoices = it.filter(Char::isDigit).take(2) }, enabled = !status.writing,
                label = { Text("每人最多选几项") }, singleLine = true)
            Row { Checkbox(anonymous, { anonymous = it }, enabled = !status.writing); Text("匿名投票", Modifier.padding(top = 12.dp)) }
            Text("结果可见规则", style = MaterialTheme.typography.labelLarge)
            PollResultRule.entries.forEach { rule ->
                Row(Modifier.fillMaxWidth().selectable(resultRule == rule, enabled = !status.writing,
                    role = Role.RadioButton, onClick = { resultRule = rule }), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(resultRule == rule, onClick = null, enabled = !status.writing)
                    Text(rule.label, Modifier.padding(start = 8.dp))
                }
            }
            Text(resultRule.explanation, style = MaterialTheme.typography.bodySmall)
            GroupDeadlinePicker(closesAt, !status.writing, { deadlineSelectionValid = it }) { closesAt = it }
            Text("已填写 ${options.size} 个选项，选项不能重复。", style = MaterialTheme.typography.labelSmall)
            status.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (status.blocked) TextButton(onRetry, enabled = !status.writing && !status.loading) { Text("刷新核对") }
        }
    }, confirmButton = { Button({ onCreate(PollDraft(title, description, multiple, if (multiple) maxChoices.toIntOrNull() ?: 1 else 1,
        anonymous, closesAt, options, resultRule)) },
        enabled = status.ready && title.isNotBlank() && options.size in 2..12 && options.distinct().size == options.size &&
            options.all { it.length <= 200 } && deadlineSelectionValid && pollDeadlineProblem(closesAt) == null &&
            (!multiple || (maxChoices.toIntOrNull() ?: 0) in 1..options.size)) {
            Text(if (status.writing) "正在创建…" else "创建")
        } }, dismissButton = { TextButton(onDismiss, enabled = !status.writing) { Text("取消") } })
}

internal fun groupPollStatusLabel(status: String): String = when (status) {
    "OPEN" -> "进行中"
    "CLOSED" -> "已关闭"
    else -> "已截止"
}
