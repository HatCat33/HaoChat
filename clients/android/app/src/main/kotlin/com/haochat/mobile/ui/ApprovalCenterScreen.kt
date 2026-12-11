package com.haochat.mobile.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.haochat.mobile.*
import com.haochat.mobile.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ApprovalCenter(state: MainUiState, viewModel: MainViewModel) {
    var definitionPickerOpen by remember { mutableStateOf(false) }
    BackHandler(onBack = viewModel::closeApprovals)
    Surface(Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                HaoChatDetailTopBar(
                    title = if (state.selectedApproval == null) "审批中心" else "审批详情",
                    onBack = viewModel::closeApprovals,
                    subtitle = if (state.selectedApproval == null) "申请、待办与审批轨迹" else "服务端授权的审批详情",
                ) {
                        if (state.selectedApproval == null) {
                            TextButton({ definitionPickerOpen = true }) { Text("新建申请") }
                            IconButton(viewModel::loadApprovals) { Icon(Icons.Default.Refresh, "刷新审批") }
                        }
                }
            },
        ) { padding ->
            state.selectedApproval?.let {
                ApprovalDetail(it, state.selectedApprovalTaskId, state.directory, state.session?.userId,
                    viewModel, Modifier.padding(padding))
            } ?: ApprovalLists(state, viewModel, Modifier.padding(padding))
        }
    }
    if (definitionPickerOpen) {
        ApprovalDefinitionPicker(
            definitions = state.approvalDefinitions,
            onDismiss = { definitionPickerOpen = false },
            onSelect = { definitionPickerOpen = false; viewModel.loadApprovalDefinition(it) },
        )
    }
    state.selectedApprovalDefinition?.let { definition ->
        ApprovalSubmissionDialog(
            definition = definition,
            attachments = state.approvalDraftAttachments,
            onDismiss = viewModel::closeApprovalDefinition,
            onUploadAttachment = viewModel::uploadApprovalAttachment,
            onRemoveAttachment = viewModel::removeApprovalDraftAttachment,
            onError = viewModel::showError,
            onSubmit = viewModel::submitApproval,
        )
    }
}

@Composable
private fun ApprovalDefinitionPicker(
    definitions: List<ApprovalDefinitionSummary>,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val visible = remember(definitions, query) { filterApprovalDefinitions(definitions, query) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择审批类型") },
        text = {
            Column {
                OutlinedTextField(query, { query = it.take(100) }, Modifier.fillMaxWidth(),
                    placeholder = { Text("搜索审批类型") }, leadingIcon = { Icon(Icons.Default.Search, null) },
                    singleLine = true)
                LazyColumn(Modifier.heightIn(max = 420.dp).padding(top = 8.dp)) {
                items(visible, key = { it.id }) { definition ->
                    ListItem(
                        headlineContent = { Text(definition.name) },
                        supportingContent = { Text(definition.description.ifBlank { "按企业审批流程提交" }) },
                        trailingContent = { Text("v${definition.currentVersion}", fontSize = 11.sp) },
                        modifier = Modifier.clickable { onSelect(definition.id) },
                    )
                }
                if (visible.isEmpty()) item { Text(if (definitions.isEmpty()) "暂无已发布且可用的审批类型"
                    else "没有匹配的审批类型", Modifier.padding(16.dp)) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

internal fun filterApprovalDefinitions(
    definitions: List<ApprovalDefinitionSummary>,
    query: String,
): List<ApprovalDefinitionSummary> {
    val keyword = query.trim()
    if (keyword.isEmpty()) return definitions
    return definitions.filter { definition ->
        listOfNotNull(definition.name, definition.description, definition.templateCode)
            .any { it.contains(keyword, ignoreCase = true) }
    }
}

@Composable
private fun ApprovalSubmissionDialog(
    definition: ApprovalDefinition,
    attachments: List<SecureFile>,
    onDismiss: () -> Unit,
    onUploadAttachment: (String, String, ByteArray) -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onError: (String) -> Unit,
    onSubmit: (String, Map<String, String>) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by remember(definition.id) { mutableStateOf("") }
    var values by remember(definition.id) { mutableStateOf(emptyMap<String, String>()) }
    val unsupported = definition.fields.any { it.type !in setOf("TEXT", "NUMBER", "DATE", "SELECT") }
    val attachmentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        val type = context.contentResolver.getType(uri) ?: "application/octet-stream"
                        val name = queryDisplayName(context, uri)
                        val bytes = context.contentResolver.openInputStream(uri)?.use(::readLimited)
                            ?: error("无法读取所选文件")
                        Triple(name, type, bytes)
                    }
                }.onSuccess { (name, type, bytes) -> onUploadAttachment(name, type, bytes) }
                    .onFailure { onError(it.message ?: "无法读取所选文件") }
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(definition.name) },
        text = {
            LazyColumn(Modifier.heightIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (definition.description.isNotBlank()) item {
                    Text(definition.description, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                item {
                    OutlinedTextField(title, { title = it.take(200) }, Modifier.fillMaxWidth(),
                        label = { Text("申请标题 *") }, singleLine = true,
                        supportingText = { Text("${title.length}/200") })
                }
                items(definition.fields, key = { it.key }) { field ->
                    ApprovalFieldInput(field, values[field.key].orEmpty()) { value ->
                        values = values + (field.key to value)
                    }
                }
                if (unsupported) item {
                    Text("该审批包含当前客户端暂不支持的字段，请使用 Web 入口提交。",
                        color = MaterialTheme.colorScheme.error)
                }
                item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("审批附件 ${attachments.size}/10", fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f))
                        TextButton(
                            onClick = { attachmentLauncher.launch(arrayOf("*/*")) },
                            enabled = canAddApprovalAttachment(attachments.size),
                        ) { Text("添加文件") }
                    }
                    Text("文件先进入安全文件库；提交后仅向当前审批参与者授予预览权限。",
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                items(attachments, key = { it.id }) { file ->
                    ListItem(
                        headlineContent = { Text(file.displayName, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(formatBytes(file.sizeBytes)) },
                        leadingContent = { Icon(fileMediaIcon(file.mediaType), null) },
                        trailingContent = {
                            IconButton({ onRemoveAttachment(file.id) }) { Icon(Icons.Default.Close, "移除附件") }
                        },
                    )
                }
            }
        },
        confirmButton = {
            Button({ onSubmit(title, values) }, enabled = title.isNotBlank() && !unsupported) { Text("提交申请") }
        },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

internal fun canAddApprovalAttachment(count: Int): Boolean = count in 0..9

@Composable
private fun ApprovalFieldInput(field: ApprovalFormField, value: String, onValue: (String) -> Unit) {
    if (field.type == "SELECT") {
        var expanded by remember(field.key) { mutableStateOf(false) }
        Column {
            Text("${field.label}${if (field.required) " *" else ""}", fontSize = 12.sp)
            Box {
                OutlinedButton({ expanded = true }, Modifier.fillMaxWidth()) {
                    Text(value.ifBlank { "请选择" }, Modifier.weight(1f))
                    Icon(Icons.Default.ArrowDropDown, null)
                }
                DropdownMenu(expanded, { expanded = false }) {
                    field.options.forEach { option ->
                        DropdownMenuItem(text = { Text(option) }, onClick = { expanded = false; onValue(option) })
                    }
                }
            }
        }
    } else {
        OutlinedTextField(
            value = value,
            onValueChange = { onValue(it.take(2000)) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("${field.label}${if (field.required) " *" else ""}") },
            placeholder = { Text(approvalFieldHint(field.type)) },
            minLines = if (field.type == "TEXT") 2 else 1,
            maxLines = if (field.type == "TEXT") 5 else 1,
            singleLine = field.type != "TEXT",
        )
    }
}

internal fun approvalFieldHint(type: String): String = when (type) {
    "NUMBER" -> "请输入数字"
    "DATE" -> "请输入日期，例如 2026-12-06"
    "TEXT" -> "请输入内容"
    else -> type
}

@Composable
private fun ApprovalLists(state: MainUiState, viewModel: MainViewModel, modifier: Modifier) {
    var query by rememberSaveable(state.approvalView) { mutableStateOf("") }
    var status by rememberSaveable(state.approvalView) { mutableStateOf("ALL") }
    Column(modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = state.approvalView.ordinal) {
            Tab(
                selected = state.approvalView == ApprovalView.TASKS,
                onClick = { viewModel.selectApprovalView(ApprovalView.TASKS) },
                text = { Text("待我审批 ${state.approvalTasks.count { it.status == "PENDING" }}") },
            )
            Tab(
                selected = state.approvalView == ApprovalView.MINE,
                onClick = { viewModel.selectApprovalView(ApprovalView.MINE) },
                text = { Text("我的申请 ${state.approvalInstances.size}") },
            )
            Tab(
                selected = state.approvalView == ApprovalView.WATCHING,
                onClick = { viewModel.selectApprovalView(ApprovalView.WATCHING) },
                text = { Text("我关注 ${state.watchingApprovalInstances.size}") },
            )
        }
        if (state.approvalView == ApprovalView.TASKS) {
            val summary = approvalQueueSummary(state.approvalTasks)
            HaoChatHeroCard(
                eyebrow = "审批待办",
                title = if (summary.pending == 0) "待办已处理完" else "${summary.pending} 项等待处理",
                supportingText = "已处理 ${summary.processed} 项 · 进入详情核对内容、附件和流程",
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                icon = Icons.Default.Approval,
            )
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it.take(100) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            label = { Text("搜索审批") },
            placeholder = { Text("标题、申请人、类型或节点") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            singleLine = true,
        )
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            approvalStatusFilters().forEach { option ->
                FilterChip(
                    selected = status == option.first,
                    onClick = { status = option.first },
                    label = { Text(option.second) },
                )
            }
        }
        when (state.approvalView) {
            ApprovalView.TASKS -> ApprovalTaskList(
                filterApprovalTasks(state.approvalTasks, query, status), viewModel, Modifier.weight(1f),
                filtered = query.isNotBlank() || status != "ALL",
            )
            ApprovalView.MINE -> ApprovalInstanceList(
                filterApprovalInstances(state.approvalInstances, query, status), viewModel, Modifier.weight(1f),
                filtered = query.isNotBlank() || status != "ALL",
            )
            ApprovalView.WATCHING -> ApprovalInstanceList(
                filterApprovalInstances(state.watchingApprovalInstances, query, status), viewModel,
                Modifier.weight(1f), emptyTitle = "暂无关注审批",
                emptyDescription = "流程中抄送给你的审批会显示在这里",
                filtered = query.isNotBlank() || status != "ALL",
            )
        }
        Text(
            "审批操作涉及业务状态变更，请在详情核对申请内容、附件和流程节点后处理。",
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Composable
private fun ApprovalTaskList(
    tasks: List<ApprovalTask>,
    viewModel: MainViewModel,
    modifier: Modifier,
    filtered: Boolean = false,
) {
    if (tasks.isEmpty()) {
        EmptyState(if (filtered) "未找到审批" else "暂无待办",
            if (filtered) "请调整关键词或状态" else "需要你处理的审批会显示在这里", modifier)
        return
    }
    LazyColumn(modifier, contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        approvalTaskSections(tasks).forEach { section ->
            item(key = "task-section-${section.title}") {
                Text("${section.title} · ${section.tasks.size}", fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp))
            }
            items(section.tasks, key = { it.id }) { task ->
                ApprovalCard(
                    title = task.title,
                    subtitle = "${task.applicantName} · ${task.stepName}",
                    status = task.status,
                    timestamp = task.createdAt,
                    onClick = { viewModel.openApproval(task.instanceId, task.id) },
                )
            }
        }
    }
}

@Composable
private fun ApprovalInstanceList(
    instances: List<ApprovalSummary>,
    viewModel: MainViewModel,
    modifier: Modifier,
    filtered: Boolean = false,
) {
    ApprovalInstanceList(instances, viewModel, modifier, "暂无申请", "你提交的审批会显示在这里", filtered)
}

@Composable
private fun ApprovalInstanceList(
    instances: List<ApprovalSummary>,
    viewModel: MainViewModel,
    modifier: Modifier,
    emptyTitle: String,
    emptyDescription: String,
    filtered: Boolean = false,
) {
    if (instances.isEmpty()) {
        EmptyState(if (filtered) "未找到审批" else emptyTitle,
            if (filtered) "请调整关键词或状态" else emptyDescription, modifier)
        return
    }
    LazyColumn(modifier, contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(instances, key = { it.id }) { instance ->
            ApprovalCard(
                title = instance.title,
                subtitle = instance.definitionName,
                status = instance.status,
                timestamp = instance.submittedAt,
                onClick = { viewModel.openApproval(instance.id) },
            )
        }
    }
}

internal fun approvalStatusFilters(): List<Pair<String, String>> = listOf(
    "ALL" to "全部", "PENDING" to "审批中", "APPROVED" to "已通过",
    "REJECTED" to "已拒绝", "CANCELLED" to "已取消",
)

internal fun filterApprovalTasks(
    tasks: List<ApprovalTask>,
    query: String,
    status: String,
): List<ApprovalTask> {
    val keyword = query.trim()
    return tasks.filter { task ->
        (status == "ALL" || task.status == status) &&
            (keyword.isEmpty() || listOf(task.title, task.applicantName, task.stepName)
                .any { it.contains(keyword, ignoreCase = true) })
    }
}

internal fun approvalQueueSummary(tasks: List<ApprovalTask>): ApprovalQueueSummary = ApprovalQueueSummary(
    pending = tasks.count { it.status == "PENDING" },
    processed = tasks.count { it.status != "PENDING" },
)

internal fun approvalTaskSections(tasks: List<ApprovalTask>): List<ApprovalTaskSection> = listOfNotNull(
    tasks.filter { it.status == "PENDING" }.takeIf { it.isNotEmpty() }
        ?.let { ApprovalTaskSection("待处理", it.sortedByDescending(ApprovalTask::createdAt)) },
    tasks.filter { it.status != "PENDING" }.takeIf { it.isNotEmpty() }
        ?.let { ApprovalTaskSection("已处理", it.sortedByDescending(ApprovalTask::createdAt)) },
)

internal fun filterApprovalInstances(
    instances: List<ApprovalSummary>,
    query: String,
    status: String,
): List<ApprovalSummary> {
    val keyword = query.trim()
    return instances.filter { instance ->
        (status == "ALL" || instance.status == status) &&
            (keyword.isEmpty() || listOf(instance.title, instance.applicantName, instance.definitionName)
                .any { it.contains(keyword, ignoreCase = true) })
    }
}

@Composable
private fun ApprovalCard(
    title: String,
    subtitle: String,
    status: String,
    timestamp: String,
    onClick: () -> Unit,
) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 2,
                    overflow = TextOverflow.Ellipsis)
                AssistChip(onClick = {}, enabled = false, label = { Text(approvalStatusLabel(status)) })
            }
            Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(formatApprovalTime(timestamp), fontSize = 11.sp, color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun ApprovalDetail(
    instance: ApprovalInstance,
    taskId: String?,
    directory: List<DirectoryMember>,
    currentUserId: String?,
    viewModel: MainViewModel,
    modifier: Modifier,
) {
    var action by remember(instance.id, taskId) { mutableStateOf<String?>(null) }
    val summary = remember(instance) { approvalDetailSummary(instance) }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(instance.title, fontSize = 21.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f))
                        AssistChip(onClick = {}, enabled = false,
                            label = { Text(approvalStatusLabel(instance.status)) })
                    }
                    Text(instance.definitionName, color = MaterialTheme.colorScheme.primary)
                    Text("申请人：${instance.applicantName}", modifier = Modifier.padding(top = 12.dp))
                    Text("提交时间：${formatApprovalTime(instance.submittedAt)}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    HorizontalDivider(Modifier.padding(vertical = 12.dp))
                    Text(summary.stepLabel, fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary)
                    Text("已完成 ${summary.completedTasks}/${summary.totalTasks} 个节点 · " +
                        "表单 ${summary.formFields} 项 · 附件 ${summary.attachments} 个 · 轨迹 ${summary.traces} 条",
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (instance.formFields.isNotEmpty()) {
            item { HaoChatSectionHeader("申请内容", subtitle = "只展示当前账号有权查看的表单字段") }
            items(instance.formFields) { (key, value) ->
                ListItem(headlineContent = { Text(value) }, supportingContent = { Text(key) })
            }
        }
        if (instance.attachments.isNotEmpty()) {
            item { HaoChatSectionHeader("审批附件", subtitle = "附件访问受独立文件权限控制") }
            items(instance.attachments, key = { it.fileId }) { file ->
                Card(Modifier.fillMaxWidth().clickable { viewModel.openApprovalAttachment(file) }) {
                    ListItem(
                        headlineContent = { Text(file.displayName, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text("${formatBytes(file.sizeBytes)} · 受控访问") },
                        leadingContent = { Icon(fileMediaIcon(file.mediaType), null) },
                        trailingContent = { Icon(Icons.Default.ChevronRight, "查看审批附件") },
                    )
                }
            }
        }
        if (instance.tasks.isNotEmpty()) {
            item { HaoChatSectionHeader("流程节点", subtitle = "按服务端流程顺序展示") }
            items(instance.tasks, key = { it.id }) { task ->
                ListItem(
                    headlineContent = {
                        Text("${task.stepIndex + 1}. ${task.stepName} · ${task.assigneeName}")
                    },
                    supportingContent = {
                        Text(approvalTaskDescription(task))
                    },
                    leadingContent = { Icon(Icons.Default.AccountTree, null) },
                    trailingContent = {
                        AssistChip(onClick = {}, enabled = false,
                            label = { Text(approvalTaskStatusLabel(task.status, task.decision)) })
                    },
                )
            }
        }
        item { HaoChatSectionHeader("审批轨迹", subtitle = "操作记录不可由移动端修改") }
        if (instance.traces.isEmpty()) {
            item { Text("暂无审批操作记录", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            items(instance.traces) { trace ->
                ListItem(
                    headlineContent = { Text(approvalActionLabel(trace.action)) },
                    supportingContent = {
                        Text(listOfNotNull(trace.actorName, trace.opinion?.takeIf(String::isNotBlank),
                            formatApprovalTime(trace.createdAt)).joinToString(" · "))
                    },
                    leadingContent = { Icon(Icons.Default.History, null) },
                )
            }
        }
        if (taskId != null && instance.status == "PENDING") {
            item { HaoChatSectionHeader("处理此审批", subtitle = "请先核对申请内容、受控附件、流程节点和完整轨迹") }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton({ action = "REJECT" }, Modifier.weight(1f)) { Text("拒绝") }
                    Button({ action = "APPROVE" }, Modifier.weight(1f)) { Text("同意") }
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton({ action = "TRANSFER" }, Modifier.weight(1f)) { Text("转交") }
                    TextButton({ action = "RETURN" }, Modifier.weight(1f)) { Text("退回") }
                    TextButton({ action = "COUNTERSIGN" }, Modifier.weight(1f)) { Text("加签") }
                }
            }
        } else if (taskId == null && instance.status == "PENDING" && instance.applicantUserId == currentUserId) {
            item { HaoChatSectionHeader("申请操作", subtitle = "撤回和催办都会改变流程或通知处理人并留下审计记录") }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton({ action = "WITHDRAW" }, Modifier.weight(1f)) { Text("撤回申请") }
                    Button({ action = "REMIND" }, Modifier.weight(1f)) { Text("催办") }
                }
            }
        }
    }
    action?.let { selected ->
        when (selected) {
            "APPROVE", "REJECT" -> ApprovalDecisionDialog(
                decision = selected,
                onDismiss = { action = null },
                onConfirm = { opinion -> action = null; viewModel.decideApproval(selected, opinion) },
            )
            "WITHDRAW" -> ApprovalWithdrawDialog(
                onDismiss = { action = null },
                onConfirm = { reason -> action = null; viewModel.withdrawApproval(reason) },
            )
            "REMIND" -> AlertDialog(
                onDismissRequest = { action = null },
                title = { Text("发送催办提醒？") },
                text = { Text("将通知当前审批处理人。请避免频繁催办，操作会被记录。") },
                confirmButton = { Button({ action = null; viewModel.remindApproval() }) { Text("确认催办") } },
                dismissButton = { TextButton({ action = null }) { Text("取消") } },
            )
            "TRANSFER", "COUNTERSIGN" -> ApprovalAssigneeDialog(
                mode = selected,
                candidates = directory.filter { it.id != currentUserId && it.status == "ACTIVE" },
                onDismiss = { action = null },
                onConfirm = { userId, reason ->
                    action = null
                    if (selected == "TRANSFER") viewModel.transferApproval(userId, reason)
                    else viewModel.countersignApproval(userId, reason)
                },
            )
            "RETURN" -> ApprovalReturnDialog(
                onDismiss = { action = null },
                onConfirm = { reason -> action = null; viewModel.returnApproval(reason) },
            )
        }
    }
}

internal fun approvalTaskDescription(task: ApprovalTaskDetail): String {
    val mode = when (task.mode) {
        "SINGLE" -> "单人审批"
        "ANY" -> "或签"
        "ALL" -> "会签"
        else -> task.mode
    }
    return listOfNotNull(
        mode,
        "第 ${task.roundNo} 轮",
        task.opinion?.takeIf(String::isNotBlank),
        formatApprovalTime(task.decidedAt ?: task.createdAt),
    ).joinToString(" · ")
}

internal fun approvalDetailSummary(instance: ApprovalInstance): ApprovalDetailSummary {
    val total = instance.tasks.size
    val currentIndex = instance.currentStep.coerceAtLeast(0)
    val currentName = instance.tasks.firstOrNull { it.stepIndex == currentIndex }?.stepName
        ?: instance.tasks.firstOrNull { it.status == "PENDING" }?.stepName
    val stepLabel = when {
        total == 0 -> "暂无可见流程节点"
        instance.status == "PENDING" -> "当前节点：${currentName ?: "第 ${currentIndex + 1} 步"}"
        else -> "流程${approvalStatusLabel(instance.status)}"
    }
    return ApprovalDetailSummary(
        stepLabel = stepLabel,
        completedTasks = instance.tasks.count { it.status != "PENDING" },
        totalTasks = total,
        formFields = instance.formFields.size,
        attachments = instance.attachments.size,
        traces = instance.traces.size,
    )
}

internal fun approvalTaskStatusLabel(status: String, decision: String?): String = when (decision ?: status) {
    "APPROVE", "APPROVED" -> "已同意"
    "REJECT", "REJECTED" -> "已拒绝"
    "PENDING" -> "待处理"
    "CANCELLED" -> "已取消"
    else -> decision ?: status
}

@Composable
private fun ApprovalAssigneeDialog(
    mode: String,
    candidates: List<DirectoryMember>,
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var reason by remember { mutableStateOf("") }
    val visible = remember(candidates, query) {
        filterApprovalCandidates(candidates, query)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (mode == "TRANSFER") "转交审批待办" else "添加加签处理人") },
        text = {
            Column {
                OutlinedTextField(query, { query = it.take(80) }, Modifier.fillMaxWidth(),
                    placeholder = { Text("搜索同事") }, leadingIcon = { Icon(Icons.Default.Search, null) },
                    singleLine = true)
                LazyColumn(Modifier.heightIn(max = 220.dp)) {
                    items(visible, key = { it.id }) { member ->
                        ListItem(
                            headlineContent = { Text(member.displayName) },
                            supportingContent = { Text(member.username) },
                            leadingContent = {
                                RadioButton(selected = selectedId == member.id, onClick = { selectedId = member.id })
                            },
                            modifier = Modifier.clickable { selectedId = member.id },
                        )
                    }
                    if (visible.isEmpty()) item { Text("没有匹配的在职同事", Modifier.padding(16.dp)) }
                }
                OutlinedTextField(reason, { reason = it.take(1000) }, Modifier.fillMaxWidth(),
                    label = { Text(if (mode == "TRANSFER") "转交原因" else "加签原因") },
                    minLines = 2, maxLines = 5, supportingText = { Text("${reason.length}/1000") })
            }
        },
        confirmButton = {
            Button({ onConfirm(selectedId!!, reason) }, enabled = selectedId != null && reason.isNotBlank()) {
                Text(if (mode == "TRANSFER") "确认转交" else "确认加签")
            }
        },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

@Composable
private fun ApprovalReturnDialog(onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("退回到上一步？") },
        text = {
            Column {
                Text("只在流程存在已完成的上一步时允许退回。退回会重新生成处理任务并记录审计。")
                OutlinedTextField(reason, { reason = it.take(1000) }, Modifier.fillMaxWidth().padding(top = 12.dp),
                    label = { Text("退回原因") }, minLines = 3, maxLines = 6,
                    supportingText = { Text("${reason.length}/1000") })
            }
        },
        confirmButton = {
            Button({ onConfirm(reason) }, enabled = reason.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) {
                Text("确认退回")
            }
        },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

@Composable
private fun ApprovalDecisionDialog(
    decision: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var opinion by remember { mutableStateOf("") }
    val approve = decision == "APPROVE"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (approve) "确认同意审批？" else "确认拒绝审批？") },
        text = {
            Column {
                Text(if (approve) "同意后审批将进入下一节点或完成。" else "拒绝后本次审批将结束，请确认业务影响。")
                OutlinedTextField(opinion, { opinion = it.take(1000) }, Modifier.fillMaxWidth().padding(top = 12.dp),
                    label = { Text("审批意见") }, minLines = 3, maxLines = 7,
                    supportingText = { Text("${opinion.length}/1000") })
            }
        },
        confirmButton = {
            Button({ onConfirm(opinion) }, enabled = opinion.isNotBlank(),
                colors = if (approve) ButtonDefaults.buttonColors()
                    else ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) {
                Text(if (approve) "确认同意" else "确认拒绝")
            }
        },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

@Composable
private fun ApprovalWithdrawDialog(onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("确认撤回申请？") },
        text = {
            Column {
                Text("撤回后当前审批将终止，操作不可在客户端撤销。")
                OutlinedTextField(reason, { reason = it.take(1000) }, Modifier.fillMaxWidth().padding(top = 12.dp),
                    label = { Text("撤回原因") }, minLines = 3, maxLines = 7,
                    supportingText = { Text("${reason.length}/1000") })
            }
        },
        confirmButton = {
            Button({ onConfirm(reason) }, enabled = reason.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) {
                Text("确认撤回")
            }
        },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

internal fun approvalWorkbenchSubtitle(pendingTasks: Int, mine: Int): String = when {
    pendingTasks > 0 -> "$pendingTasks 项待处理"
    mine > 0 -> "$mine 项我的申请"
    else -> "待办与申请"
}

internal fun messageBusinessShortcuts(
    pendingApprovals: Int,
    pendingAnnouncements: Int,
): List<BusinessShortcut> = listOf(
    BusinessShortcut("审批", "查看待办", pendingApprovals.takeIf { it > 0 }?.let { "$it 项待办" }),
    BusinessShortcut("考勤", "今日安排"),
    BusinessShortcut("文件", "安全访问"),
    BusinessShortcut("公告", "群内通知", pendingAnnouncements.takeIf { it > 0 }?.let { "$it 条待确认" }),
)

internal fun workbenchOverview(
    pendingApprovals: Int,
    pendingAnnouncements: Int,
    availableFiles: Int,
    attendanceLabel: String,
    attendanceAvailable: Boolean = true,
): WorkbenchOverview {
    val approvals = pendingApprovals.coerceAtLeast(0)
    val announcements = pendingAnnouncements.coerceAtLeast(0)
    val pending = approvals + announcements
    val headline = if (pending == 0) "当前没有待处理事项" else "$pending 项事项待处理"
    val supporting = listOf(
        "考勤：$attendanceLabel",
        if (availableFiles > 0) "$availableFiles 个可用文件" else "暂无可用文件",
    ).joinToString(" · ")
    val action = when {
        approvals > 0 -> "APPROVAL" to "处理审批"
        announcements > 0 -> "ANNOUNCEMENT" to "确认公告"
        attendanceAvailable -> "ATTENDANCE" to "查看今日考勤"
        availableFiles > 0 -> "FILE" to "查看安全文件"
        else -> "ATTENDANCE" to "打开考勤"
    }
    return WorkbenchOverview(approvals, announcements, headline, supporting, action.first, action.second)
}

internal fun actionableApprovalCount(tasks: List<ApprovalTask>): Int = tasks.count { it.status == "PENDING" }

internal fun approvalStatusLabel(status: String): String = when (status) {
    "PENDING" -> "审批中"
    "APPROVED" -> "已通过"
    "REJECTED" -> "已拒绝"
    "WITHDRAWN" -> "已撤回"
    "CANCELLED" -> "已取消"
    else -> status
}

internal fun approvalActionLabel(action: String): String = when (action) {
    "SUBMITTED" -> "提交申请"
    "APPROVED" -> "审批通过"
    "REJECTED" -> "审批拒绝"
    "WITHDRAWN" -> "撤回申请"
    "TRANSFERRED" -> "转交审批"
    "RETURNED" -> "退回上一节点"
    "COUNTERSIGNED" -> "邀请会签"
    "REMINDER_SENT" -> "催办提醒"
    else -> action
}

private fun formatApprovalTime(raw: String): String = runCatching {
    DateTimeFormatter.ofPattern("M月d日 HH:mm").format(Instant.parse(raw).atZone(ZoneId.systemDefault()))
}.getOrDefault(raw)
