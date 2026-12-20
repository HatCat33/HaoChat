package com.haochat.mobile.ui

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.haochat.mobile.MainUiState
import com.haochat.mobile.MainViewModel
import com.haochat.mobile.model.GroupCheckIn
import com.haochat.mobile.group.GroupWorkspaceKind
import com.haochat.mobile.group.GroupWorkspaceState
import com.haochat.mobile.group.groupStatus
import com.haochat.mobile.group.canRequestMakeup
import com.haochat.mobile.group.checkInMethodLabel
import com.haochat.mobile.group.GroupTaskFocus
import com.haochat.mobile.group.taskFocus
import com.haochat.mobile.group.GroupTaskFilter
import com.haochat.mobile.group.GroupTaskPhase
import com.haochat.mobile.group.taskView
import com.haochat.mobile.location.ForegroundLocationRequest
import com.haochat.mobile.location.LocationRequestState
import com.haochat.mobile.location.LocationSample
import com.haochat.mobile.location.currentLocation
import java.time.Instant

@Composable
internal fun GroupCheckInScreen(state: MainUiState, viewModel: MainViewModel) {
    BackHandler(onBack = viewModel::closeGroupCheckIns)
    val status = state.groupStatus(GroupWorkspaceKind.CHECK_IN)
    val now = rememberGroupTaskNow()
    var filter by remember(state.session, state.selectedChat?.id) { mutableStateOf(GroupTaskFilter.ALL) }
    var query by remember(state.session, state.selectedChat?.id) { mutableStateOf("") }
    val tasks = state.groupCheckIns.map { it.taskView(now) }
    val focus = taskFocus(status.targetId, tasks)
    val visible = when (focus) {
        GroupTaskFocus.LIST -> state.groupCheckIns.filterIndexed { i, _ -> tasks[i].matches(filter, query) }
        GroupTaskFocus.FOUND -> state.groupCheckIns.filter { it.id == status.targetId }
        GroupTaskFocus.UNAVAILABLE -> emptyList()
    }
    val ready by rememberUpdatedState(status.ready)
    var createOpen by remember(state.session, state.selectedChat?.id) { mutableStateOf(false) }
    var closing by remember(state.session, state.selectedChat?.id) { mutableStateOf<GroupCheckIn?>(null) }
    var managedId by remember(state.session, state.selectedChat?.id) { mutableStateOf<String?>(null) }
    var createError by remember(state.session, state.selectedChat?.id) { mutableStateOf<String?>(null) }
    var locationState by remember { mutableStateOf(LocationRequestState()) }
    val locating = locationState.locating
    val locationError = locationState.issue?.hint
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val locationRequest = remember(context, scope) {
        ForegroundLocationRequest(scope, { currentLocation(context) }, { locationState = it })
    }
    DisposableEffect(locationRequest, lifecycleOwner, state.session, state.selectedChat?.id) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) locationRequest.cancel()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            locationRequest.cancel()
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        locationRequest.permissionResult(grants.values.any { it })
    }
    fun locate(action: (LocationSample) -> Unit) {
        if (locating || !ready) return
        val guard = viewModel.checkInWorkspace.callbackGuard()
        if (locationRequest.begin({ guard() && ready && lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) }, action)) {
            permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }
    val canManage = state.groups.firstOrNull { it.id == state.selectedChat?.id }?.role in setOf("OWNER", "ADMIN")
    LaunchedEffect(status.receipt) { if (status.receipt == "群签到已创建") createOpen = false }
    LaunchedEffect(status.accessDenied) { if (status.accessDenied) { createOpen = false; closing = null; managedId = null } }
    val displayedStatus = status.copy(writing = status.writing || locating)
    GroupWorkspaceScaffold("群签到", "了解本次定位用途后再签到", displayedStatus, if (focus == GroupTaskFocus.LIST) tasks.size else visible.size, canManage,
        "暂无群签到", viewModel::closeGroupCheckIns, { createError = null; createOpen = true }, viewModel.checkInWorkspace::refresh, viewModel.checkInWorkspace::showAll,
        operationLabel = if (locating) "正在获取当前位置，请稍候…" else "正在提交…") {
        locationError?.let { Text(it, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.error) }
        if (focus == GroupTaskFocus.LIST) GroupTaskFilters(tasks, filter, query, true, !displayedStatus.writing, { filter = it }, { query = it })
        if (visible.isEmpty()) GroupTaskNoMatches { filter = GroupTaskFilter.ALL; query = "" }
        else
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(visible, key = { it.id }) { checkIn ->
                GroupCheckInCard(checkIn, displayedStatus, onLocate = {
                    locate { sample -> viewModel.submitGroupCheckIn(checkIn.id, sample.latitude, sample.longitude, sample.accuracyMeters) }
                }, onClose = { closing = checkIn },
                    onMakeup = { viewModel.requestGroupCheckInMakeup(checkIn.id, it) },
                    onManage = { managedId = checkIn.id },
                    onRetry = viewModel.checkInWorkspace::refresh, now = now)
            }
        }
    }
    if (createOpen) CreateGroupCheckInDialog(displayedStatus, locationError ?: createError, viewModel.checkInWorkspace::refresh,
        { createOpen = false }) { draft ->
        createError = null
        locate { sample ->
            createError = viewModel.createGroupCheckIn(draft, sample)
        }
    }
    closing?.let { task -> ConfirmCloseGroupTask("关闭签到", task.title, { closing = null }) {
        closing = null
        viewModel.closeGroupCheckIn(task.id)
    } }
    managedId?.let { id ->
        CheckInManagementSheet(state.groupCheckIns.firstOrNull { it.id == id }, status,
            viewModel.checkInWorkspace::refresh, { managedId = null }) { request, approve, note ->
            viewModel.decideGroupCheckInMakeup(id, request, approve, note)
        }
    }
}

@Composable
internal fun GroupCheckInCard(checkIn: GroupCheckIn, status: GroupWorkspaceState,
        onLocate: () -> Unit, onClose: () -> Unit, onMakeup: (String) -> Unit,
        onManage: () -> Unit, onRetry: () -> Unit, now: Instant = Instant.now()) {
    val phase = checkIn.taskView(now).phase
    var makeupOpen by remember(checkIn.id) { mutableStateOf(false) }
    var acknowledge by remember(checkIn.id) { mutableStateOf(false) }
    LaunchedEffect(status.receipt) { if (status.receipt == "补签申请已提交") makeupOpen = false }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text(checkIn.title, fontWeight = FontWeight.Bold)
                    Text("累计 ${checkIn.signedCount} 人签到 · 当前群 ${checkIn.memberCount} 人 · ${checkIn.radiusMeters} 米范围",
                        style = MaterialTheme.typography.labelMedium)
                }
                GroupTaskStatus(phase.label)
            }
            Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium) {
                Text("定位用途：${checkIn.purposeNotice}", Modifier.fillMaxWidth().padding(10.dp),
                    color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            Text("开始 ${EventTime.SHORT.display(checkIn.startsAt)}\n结束 ${EventTime.SHORT.display(checkIn.endsAt)}", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (checkIn.signedByMe) {
                Text("已${checkInMethodLabel(checkIn.myMethod)}", color = MaterialTheme.colorScheme.primary)
                checkIn.mySignedAt?.let { Text(EventTime.AUDIT.display(it), style = MaterialTheme.typography.bodySmall) }
            }
            else if (phase == GroupTaskPhase.ACTIVE) {
                Row { Checkbox(acknowledge, { acknowledge = it }); Text("我已了解并同意本次定位用途", Modifier.padding(top = 12.dp)) }
                Button(onLocate, enabled = acknowledge && status.ready) { Text("获取当前位置并签到") }
            } else if (checkIn.canRequestMakeup(now)) {
                OutlinedButton({ makeupOpen = true }, enabled = status.ready) { Text("申请补签") }
            } else if (phase == GroupTaskPhase.CLOSED && checkIn.myMakeupStatus != "PENDING") {
                Text("已提前关闭；原定结束时间后可申请补签。", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (phase in setOf(GroupTaskPhase.REFRESH_REQUIRED, GroupTaskPhase.UNKNOWN)) {
                TextButton(onRetry, enabled = status.ready) { Text("刷新签到状态") }
            }
            if (checkIn.myMakeupStatus != null) Text("我的补签：${makeupStatusLabel(checkIn.myMakeupStatus)}",
                style = MaterialTheme.typography.labelMedium)
            if (checkIn.canManage) {
                OutlinedButton(onManage, Modifier.fillMaxWidth(), enabled = status.ready) {
                    Text("签到记录与补签管理${checkIn.makeupRequests.count { it.status == "PENDING" }.takeIf { it > 0 }?.let { " · $it 待办" }.orEmpty()}")
                }
                if (phase in setOf(GroupTaskPhase.ACTIVE, GroupTaskPhase.UPCOMING)) OutlinedButton(onClose, enabled = status.ready) {
                    Text("提前关闭")
                }
                Text("补签由群管理员核实后处理，普通成员只能查看自己的签到情况。",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (makeupOpen) MakeupRequestDialog(status, onRetry, { makeupOpen = false }, onMakeup)
}



@Composable
private fun MakeupRequestDialog(status: GroupWorkspaceState, onRetry: () -> Unit, onDismiss: () -> Unit, onSubmit: (String) -> Unit) {
    var reason by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = { if (!status.writing) onDismiss() }, title = { Text("申请补签") }, text = {
        Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState())) {
            OutlinedTextField(reason, { reason = it.take(500) }, enabled = !status.writing, label = { Text("补签原因") }, minLines = 3)
            status.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (status.blocked) TextButton(onRetry, enabled = !status.writing && !status.loading) { Text("刷新核对") }
        }
    }, confirmButton = { Button({ onSubmit(reason) }, enabled = status.ready && reason.isNotBlank()) {
        Text(if (status.writing) "正在提交…" else "提交")
    } }, dismissButton = { TextButton(onDismiss, enabled = !status.writing) { Text("取消") } })
}



internal fun groupCheckInStatusLabel(status: String): String = when (status) {
    "PENDING" -> "未开始"
    "OPEN" -> "进行中"
    "CLOSED" -> "已关闭"
    else -> "已结束"
}

internal fun makeupStatusLabel(status: String): String = when (status) {
    "PENDING" -> "待审批"
    "APPROVED" -> "已批准"
    "REJECTED" -> "已拒绝"
    else -> "已取消"
}
