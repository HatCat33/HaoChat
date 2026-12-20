package com.haochat.mobile.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.haochat.mobile.MainUiState
import com.haochat.mobile.MainViewModel
import com.haochat.mobile.model.BusinessSpace
import com.haochat.mobile.office.*

@Composable
internal fun BusinessSpaceCenter(state: MainUiState, viewModel: MainViewModel) {
    val controller = viewModel.spaces
    val spaces = state.businessSpaces
    var query by remember(state.session) { mutableStateOf("") }
    var filter by remember(state.session) { mutableStateOf(SpaceFilter.ALL) }
    var pending by remember(state.session, state.spacesLoading) { mutableStateOf<SpaceDecision?>(null) }
    val matches = remember(spaces, filter, query) { spaces.matching(filter, query) }
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(query, filter) { list.scrollToItem(0) }
    val busy = state.spacesLoading || state.spacesWriting
    BackHandler(onBack = viewModel::closeBusinessSpaces)
    Surface(Modifier.fillMaxSize()) {
        Scaffold(topBar = {
            HaoChatDetailTopBar("业务空间", viewModel::closeBusinessSpaces,
                subtitle = "区域协作与加入审批") {
                IconButton(controller::refresh, enabled = !busy) { Icon(Icons.Default.Refresh, "刷新业务空间") }
            }
        }) { padding ->
            LazyColumn(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(padding), state = list,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item("status") {
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    state.spacesReceipt?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                    state.spacesIssue?.let {
                        Text(it, color = MaterialTheme.colorScheme.error)
                        TextButton(controller::refresh) { Text("重新加载") }
                    }
                    if (state.spacesWriting) Text("正在确认操作结果…")
                }
                if (state.spacesIssue != null || state.spacesLoading) return@LazyColumn
                item("filter") {
                    HaoChatSearchBar(
                        value = query,
                        onValueChange = { query = it.take(80) },
                        placeholder = "搜索空间或区域",
                    )
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SpaceFilter.entries.forEach { option ->
                            FilterChip(filter == option, { filter = option },
                                { Text("${option.title} ${spaces.matching(option, query).size}") })
                        }
                    }
                    if (!busy && matches.isEmpty()) Text(
                        if (spaces.isEmpty()) "暂无可见业务空间" else "没有符合条件的空间",
                        Modifier.padding(vertical = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                matches.forEach { space ->
                    item("space-${space.id}") {
                        HaoChatCard {
                            SpaceDetails(space, !busy) { pending = it }
                            if (space.pendingRequests.isNotEmpty()) {
                                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                                space.pendingRequests.forEach { request ->
                                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                                        Text("${request.requesterDisplayName} · ${EventTime.SHORT.display(request.createdAt)}",
                                            style = MaterialTheme.typography.labelLarge)
                                        Text(request.reason?.takeIf { it.isNotBlank() } ?: "未填写申请说明",
                                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                                            TextButton({ pending = SpaceDecision(space, SpaceAction.REJECT, request) },
                                                enabled = !busy) { Text("拒绝") }
                                            FilledTonalButton({ pending = SpaceDecision(space, SpaceAction.APPROVE, request) },
                                                enabled = !busy && space.status == "ACTIVE") { Text("批准加入") }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    pending?.let { decision ->
        SpaceConfirmation(decision, { pending = null }) {
            pending = null
            controller.submit(decision, it)
        }
    }
}

@Composable
private fun SpaceDetails(space: BusinessSpace, enabled: Boolean, onAction: (SpaceDecision) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(space.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f))
            val status = if (space.status == "ACTIVE") businessSpaceJoinRuleLabel(space.joinRule) else "已停用"
            HaoChatStatusBadge("${businessSpaceMembershipLabel(space.membershipStatus)} · $status")
        }
        if (space.description.isNotBlank()) Text(space.description, style = MaterialTheme.typography.bodyMedium)
        if (space.regions.isNotEmpty()) Text("区域 " + space.regions.joinToString("、") { it.name },
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        space.availableAction()?.let { action ->
            OutlinedButton({ onAction(SpaceDecision(space, action)) }, enabled = enabled) { Text(action.title) }
        }
        if (space.pendingRequests.isNotEmpty()) Text("待审批 · ${space.pendingRequests.size}",
            style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun SpaceConfirmation(decision: SpaceDecision, dismiss: () -> Unit, submit: (String) -> Unit) {
    var reason by remember(decision) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(decision.action.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(decision.space.name, fontWeight = FontWeight.Bold)
                decision.request?.let {
                    Text("申请人 ${it.requesterDisplayName} · ${EventTime.SHORT.display(it.createdAt)}")
                    Text(it.reason ?: "未填写申请说明")
                }
                when (decision.action) {
                    SpaceAction.APPLY -> OutlinedTextField(reason, { if (it.length <= 500) reason = it },
                        label = { Text("申请说明（可选）") }, supportingText = { Text("${reason.length}/500") })
                    SpaceAction.JOIN -> Text("确认后直接成为空间成员。")
                    SpaceAction.LEAVE -> Text("退出后可能无法再看到该空间，重新加入需符合空间规则。")
                    SpaceAction.CANCEL -> Text("撤销后将不再等待本次审批。")
                    SpaceAction.APPROVE -> Text("批准后申请人将成为空间成员。")
                    SpaceAction.REJECT -> Text("拒绝后将结束本次申请。")
                }
            }
        },
        confirmButton = { Button({ submit(reason) }, enabled = decision.valid(reason)) { Text(decision.action.title) } },
        dismissButton = { TextButton(dismiss) { Text("返回") } },
    )
}

internal fun businessSpaceMembershipLabel(status: String): String = when (status) {
    "MEMBER" -> "已加入"
    "PENDING" -> "待审批"
    else -> "未加入"
}

internal fun businessSpaceJoinRuleLabel(rule: String): String = when (rule) {
    "OPEN" -> "开放加入"
    "APPROVAL" -> "审批加入"
    else -> "仅邀请加入"
}
