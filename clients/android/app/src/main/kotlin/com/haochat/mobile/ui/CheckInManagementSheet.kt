package com.haochat.mobile.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.haochat.mobile.group.GroupWorkspaceState
import com.haochat.mobile.group.canDecideMakeup
import com.haochat.mobile.group.checkInMethodLabel
import com.haochat.mobile.group.visibleCheckInRecords
import com.haochat.mobile.group.visibleMakeupRequests
import com.haochat.mobile.model.GroupCheckIn

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CheckInManagementSheet(checkIn: GroupCheckIn?, status: GroupWorkspaceState, onRetry: () -> Unit,
    onDismiss: () -> Unit, onDecide: (String, Boolean, String) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        CheckInManagementContent(checkIn, status, onRetry, onDecide,
            Modifier.fillMaxWidth().fillMaxHeight(0.92f).navigationBarsPadding())
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CheckInManagementContent(checkIn: GroupCheckIn?, status: GroupWorkspaceState, onRetry: () -> Unit,
    onDecide: (String, Boolean, String) -> Unit, modifier: Modifier = Modifier) {
    var section by remember(checkIn?.id) { mutableStateOf("RECORDS") }
    var query by remember(checkIn?.id) { mutableStateOf("") }
    var filter by remember(checkIn?.id) { mutableStateOf("PENDING") }
    var decision by remember(checkIn?.id) { mutableStateOf<Pair<String, Boolean>?>(null) }
    val safeToShow = checkIn?.canManage == true && !status.loading && !status.blocked && !status.accessDenied
    LaunchedEffect(safeToShow, checkIn?.makeupRequests) {
        if (!safeToShow || decision?.let { !canDecideMakeup(checkIn, it.first) } == true) decision = null
    }
    Column(modifier) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("签到管理", style = MaterialTheme.typography.titleLarge)
            checkIn?.title?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            Text("仅当前群管理员可查看，不展示精确位置。", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!safeToShow) {
            if (status.loading) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            else Column(Modifier.padding(24.dp)) {
                Text(status.error ?: "当前无权查看或任务已不可访问。")
                TextButton(onRetry, enabled = !status.writing) { Text("刷新核对") }
            }
        } else {
            FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(section == "RECORDS", { section = "RECORDS" }, label = { Text("签到记录 ${checkIn.records.size}") })
                FilterChip(section == "MAKEUP", { section = "MAKEUP" }, label = { Text("补签申请 ${checkIn.makeupRequests.count { it.status == "PENDING" }} 待办") })
            }
            OutlinedTextField(query, { query = it.take(120) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                label = { Text("按姓名查找") }, singleLine = true)
            if (status.writing) LinearProgressIndicator(Modifier.fillMaxWidth())
            status.receipt?.let { Text(it, Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodySmall) }
            if (section == "RECORDS") {
                val records = visibleCheckInRecords(checkIn, query)
                if (records.isEmpty()) CheckInEmpty("没有匹配的签到记录。", Modifier.weight(1f))
                else LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp)) {
                    items(records, key = { it.userId }) { record ->
                        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(record.displayName, style = MaterialTheme.typography.titleSmall)
                            Text(checkInMethodLabel(record.method), style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary)
                            Text(EventTime.AUDIT.display(record.signedAt), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        HorizontalDivider()
                    }
                }
            } else {
                FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("PENDING" to "待处理", "APPROVED" to "已批准", "REJECTED" to "已拒绝", "ALL" to "全部").forEach { (value, label) ->
                        FilterChip(filter == value, { filter = value }, label = { Text(label) })
                    }
                }
                val requests = visibleMakeupRequests(checkIn, query, filter)
                if (requests.isEmpty()) CheckInEmpty("没有匹配的补签申请。", Modifier.weight(1f))
                else LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(requests, key = { it.id }) { request ->
                        OutlinedCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(request.requesterDisplayName, style = MaterialTheme.typography.titleSmall)
                                GroupTaskStatus(makeupStatusLabel(request.status))
                                Text(request.reason)
                                Text("申请于 ${EventTime.SHORT.display(request.createdAt)}", style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                request.decisionNote?.takeIf { it.isNotBlank() }?.let { Text("处理说明：$it", style = MaterialTheme.typography.bodySmall) }
                                request.decidedAt?.let { Text("处理于 ${EventTime.SHORT.display(it)}", style = MaterialTheme.typography.bodySmall) }
                                if (request.status == "PENDING") FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button({ decision = request.id to true }, enabled = status.ready) { Text("批准补签") }
                                    OutlinedButton({ decision = request.id to false }, enabled = status.ready) { Text("拒绝申请") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    decision?.let { (id, approve) ->
        val request = checkIn?.makeupRequests?.firstOrNull { it.id == id && it.status == "PENDING" }
        if (safeToShow && request != null && canDecideMakeup(checkIn, id)) {
            var note by remember(id, approve) { mutableStateOf("") }
            AlertDialog(onDismissRequest = { decision = null }, title = { Text(if (approve) "确认批准补签" else "确认拒绝申请") },
                text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("申请人：${request.requesterDisplayName}")
                    Text("原因：${request.reason}")
                    Text(if (approve) "批准后将新增审批补签记录，原定位记录不会被改写。" else "拒绝后本次申请结束，申请人可核对后重新申请。",
                        style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(note, { note = it.take(500) }, label = { Text("处理说明（可选）") }, minLines = 2)
                } }, confirmButton = { Button({
                    decision = null
                    onDecide(id, approve, note.ifBlank { if (approve) "群管理员核实后批准" else "群管理员核实后拒绝" })
                }, enabled = status.ready) { Text("确认${if (approve) "批准" else "拒绝"}") } },
                dismissButton = { TextButton({ decision = null }) { Text("取消") } })
        }
    }
}

@Composable
private fun CheckInEmpty(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { Text(text) }
}
