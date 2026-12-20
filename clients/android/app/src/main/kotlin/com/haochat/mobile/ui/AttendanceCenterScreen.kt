package com.haochat.mobile.ui

import com.haochat.mobile.office.OfficeSection
import com.haochat.mobile.office.OfficeStatus

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Rule
import androidx.compose.material.icons.automirrored.filled.ManageSearch
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.haochat.mobile.*
import com.haochat.mobile.model.*
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AttendanceCenter(state: MainUiState, viewModel: MainViewModel) {
    var application by remember { mutableStateOf<String?>(null) }
    var correctionDate by remember { mutableStateOf("") }
    var cancelLeave by remember { mutableStateOf<LeaveRequestSummary?>(null) }
    BackHandler(onBack = viewModel::closeAttendance)
    Surface(Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                HaoChatDetailTopBar("考勤日历", viewModel::closeAttendance, subtitle = "日历、打卡与申请") {
                        IconButton(viewModel::loadAttendance) { Icon(Icons.Default.Refresh, "刷新考勤") }
                }
            },
            bottomBar = {
                AttendanceQuickActions(
                    health = state.attendanceStatus,
                    onLeave = { application = "LEAVE" },
                    onCorrection = { correctionDate = ""; application = "CORRECTION" },
                    onClock = { application = "CLOCK" },
                )
            },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                OfficeFeedback(state.attendanceStatus, viewModel::loadAttendance)
                AttendanceOverview(
                    state = state,
                    onCancelLeave = { cancelLeave = it },
                    onPreviousMonth = { viewModel.changeAttendanceMonth(-1) },
                    onNextMonth = { viewModel.changeAttendanceMonth(1) },
                    onCurrentMonth = viewModel::returnToCurrentAttendanceMonth,
                    onCorrectResult = { date -> correctionDate = date; application = "CORRECTION" },
                    onOpenApproval = viewModel::openAttendanceApproval,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
    when (application) {
        "LEAVE" -> LeaveApplicationDialog(
            available = state.attendanceStatus.available(OfficeSection.TYPES, OfficeSection.FORMS, OfficeSection.BALANCE),
            leaveTypes = state.leaveTypes,
            balances = state.leaveBalances,
            definitions = state.approvalDefinitions.filter { it.templateCode == "LEAVE" },
            onDismiss = { application = null },
            onSubmit = { typeId, start, end, unit, minutes, reason, definitionId ->
                application = null
                viewModel.applyLeave(typeId, start, end, unit, minutes, reason, definitionId)
            },
        )
        "CORRECTION" -> AttendanceCorrectionDialog(
            available = state.attendanceStatus.available(OfficeSection.POLICY, OfficeSection.FORMS),
            policy = state.attendanceRequestPolicy,
            definitions = state.approvalDefinitions.filter { it.templateCode == "CLOCK_CORRECTION" },
            initialDate = correctionDate,
            onDismiss = { application = null },
            onSubmit = { date, type, status, reason, definitionId ->
                application = null
                viewModel.applyAttendanceCorrection(date, type, status, reason, definitionId)
            },
        )
        "CLOCK" -> AttendanceClockDialog(
            available = state.attendanceStatus.available(OfficeSection.TODAY),
            onDismiss = { application = null },
            onError = viewModel::showError,
            onSubmit = { input ->
                application = null
                viewModel.clockAttendance(
                    input.clockType, input.method, input.wifiIdentifier, input.latitude, input.longitude,
                    input.locationLabel, input.note, input.privacyAcknowledged,
                )
            },
        )
    }
    cancelLeave?.let { request ->
        LeaveCancellationDialog(
            request = request,
            onDismiss = { cancelLeave = null },
            onConfirm = { reason -> cancelLeave = null; viewModel.cancelApprovedLeave(request.id, reason) },
        )
    }
}

@Composable
private fun AttendanceQuickActions(health: OfficeStatus, onLeave: () -> Unit, onCorrection: () -> Unit, onClock: () -> Unit) {
    val specs = attendanceQuickActionSpecs()
    val actions = listOf(onLeave, onCorrection, onClock)
    val enabled = listOf(health.available(OfficeSection.TYPES, OfficeSection.FORMS, OfficeSection.BALANCE),
        health.available(OfficeSection.POLICY, OfficeSection.FORMS), health.available(OfficeSection.TODAY))
    val icons = listOf(Icons.Default.EventAvailable, Icons.AutoMirrored.Filled.Rule, Icons.Default.Fingerprint)
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 4.dp,
    ) {
        Column {
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                specs.forEachIndexed { index, spec ->
                    val isEnabled = enabled[index]
                    Column(
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = isEnabled, role = Role.Button, onClick = actions[index])
                            .padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            icons[index],
                            null,
                            Modifier.size(22.dp),
                            tint = when {
                                !isEnabled -> MaterialTheme.colorScheme.outline
                                spec.primary -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSurface
                            },
                        )
                        Text(
                            spec.label,
                            fontSize = 11.sp,
                            fontWeight = if (spec.primary) FontWeight.SemiBold else FontWeight.Normal,
                            color = when {
                                !isEnabled -> MaterialTheme.colorScheme.outline
                                spec.primary -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(top = 3.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AttendanceOverview(
    state: MainUiState,
    onCancelLeave: (LeaveRequestSummary) -> Unit,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onCurrentMonth: () -> Unit,
    onCorrectResult: (String) -> Unit,
    onOpenApproval: (String) -> Unit,
    modifier: Modifier,
) {
    var resultFilter by remember(state.attendanceMonth) { mutableStateOf("ALL") }
    val health = state.attendanceStatus
    val correctionAllowed = health.available(OfficeSection.POLICY, OfficeSection.FORMS)
    var leaveFilter by remember { mutableStateOf("ALL") }
    var correctionFilter by remember { mutableStateOf("ALL") }
    var selectedDate by rememberSaveable(state.attendanceMonth) { mutableStateOf<String?>(null) }
    var calendarExpanded by rememberSaveable(state.attendanceMonth) { mutableStateOf(true) }
    val visibleResults = remember(state.attendanceResults, resultFilter) {
        filterAttendanceResults(state.attendanceResults, resultFilter)
    }
    LazyColumn(
        modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            HaoChatCard {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onPreviousMonth) { Icon(Icons.Default.ChevronLeft, "上个月") }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(attendanceMonthLabel(state.attendanceMonth), fontSize = 20.sp,
                            fontWeight = FontWeight.Bold)
                        Text(health.hint(OfficeSection.MONTH) ?: attendanceMonthCompactSummary(state.attendanceSummary), fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onNextMonth, enabled = attendanceCanMoveToNextMonth(state.attendanceMonth)) {
                        Icon(Icons.Default.ChevronRight, "下个月")
                    }
                }
                if (state.attendanceMonth != java.time.YearMonth.now().toString()) {
                    TextButton(onCurrentMonth, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                        Text("回到本月")
                    }
                }
                if (calendarExpanded && health.hint(OfficeSection.DAYS) == null) {
                    AttendanceMonthCalendar(
                        days = attendanceCalendarDays(state.attendanceMonth, state.attendanceResults),
                        today = state.attendanceToday?.date,
                        selectedDate = selectedDate,
                        onSelect = { selectedDate = it },
                        embedded = true,
                    )
                }
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    Modifier.fillMaxWidth()
                        .semantics {
                            role = Role.Button
                            contentDescription = attendanceCalendarExpansionState(calendarExpanded)
                        }
                        .clickable(
                            role = Role.Button,
                            onClickLabel = if (calendarExpanded) "收起月历" else "展开月历",
                        ) { calendarExpanded = !calendarExpanded }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (calendarExpanded) "收起" else "展开月历",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Icon(
                        if (calendarExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        null,
                        Modifier.padding(start = 2.dp).size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        selectedDate?.takeIf { health.hint(OfficeSection.DAYS) == null }?.let { date ->
            item {
                AttendanceSelectedDay(
                    date = date,
                    result = state.attendanceResults.firstOrNull { it.date == date },
                    onDismiss = { selectedDate = null },
                    onCorrect = if (correctionAllowed) ({ onCorrectResult(date) }) else null,
                )
            }
        }
        item { HaoChatSectionHeader("今日考勤", subtitle = "打卡记录和排班均来自服务端") }
        item {
            val today = state.attendanceToday
            if (today == null) {
                HaoChatCard {
                    EmptyState(health.hint(OfficeSection.TODAY) ?: "暂无今日安排", "点击右上角刷新", Modifier.fillMaxWidth().padding(vertical = 24.dp))
                }
            } else {
                HaoChatCard {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(today.date, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            HaoChatStatusBadge(attendanceDayLabel(today))
                        }
                        Text(attendanceScheduleLabel(today), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (!today.assignmentReason.isNullOrBlank()) {
                            Text(today.assignmentReason, fontSize = 12.sp, color = MaterialTheme.colorScheme.outline)
                        }
                        HorizontalDivider(Modifier.padding(vertical = 6.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        Text(
                            if (today.records.isEmpty()) "今日暂无打卡记录"
                            else today.records.joinToString(" · ") {
                                "${attendanceClockTypeLabel(it.clockType)} ${EventTime.CLOCK.display(it.clockedAt)}"
                            },
                        )
                    }
                }
            }
        }
        item { HaoChatSectionHeader("假期余额", subtitle = "仅展示本人当前可用余额") }
        if (state.leaveBalances.isEmpty()) {
            item { Text(health.hint(OfficeSection.BALANCE) ?: "暂无可用假期余额", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            items(state.leaveBalances, key = { it.leaveTypeId }) { balance ->
                ListItem(
                    headlineContent = { Text(balance.name) },
                    supportingContent = { Text("已用 ${formatAttendanceMinutes(balance.usedMinutes)} / 共 ${formatAttendanceMinutes(balance.allocatedMinutes)}") },
                    trailingContent = {
                        Text(formatAttendanceMinutes(balance.remainingMinutes), color = MaterialTheme.colorScheme.primary)
                    },
                )
            }
        }
        item {
            HaoChatSectionHeader("每日结果", subtitle = "可按正常、异常、请假和休息筛选")
        }
        item {
            val summary = state.attendanceSummary
            if (summary == null) {
                Text(health.hint(OfficeSection.MONTH) ?: "暂无本月考勤汇总", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${summary.from} 至 ${summary.to}", fontWeight = FontWeight.SemiBold)
                        Text(attendanceSummaryLabel(summary), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (summary.correctedDays > 0) {
                            Text("其中 ${summary.correctedDays} 天有人工纠正记录", fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.outline)
                        }
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                attendanceResultFilters().forEach { option ->
                    FilterChip(resultFilter == option.first, { resultFilter = option.first },
                        label = { Text(option.second) })
                }
            }
        }
        if (visibleResults.isEmpty()) {
            item { Text(health.hint(OfficeSection.DAYS) ?: if (resultFilter == "ALL") "暂无本月每日结果" else "没有符合筛选条件的结果",
                color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            items(visibleResults.asReversed(), key = { it.date }) { result ->
                ListItem(
                    headlineContent = { Text(result.date) },
                    supportingContent = {
                        Text(listOfNotNull(result.shiftName, result.statusDescription.takeIf { it.isNotBlank() },
                            "${result.clockCount} 次打卡").joinToString(" · "))
                    },
                    trailingContent = {
                        Column(horizontalAlignment = Alignment.End) {
                            Text(attendanceStatusLabel(result.statusCode), color = MaterialTheme.colorScheme.primary)
                            if (result.corrected) Text("已纠正", fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.outline)
                            if (correctionAllowed && canRequestAttendanceCorrection(result)) {
                                TextButton({ onCorrectResult(result.date) }, contentPadding = PaddingValues(0.dp)) {
                                    Text("补卡/申诉")
                                }
                            }
                        }
                    },
                )
            }
        }
        item { HaoChatSectionHeader("我的申请", subtitle = "请假申请及其审批状态") }
        item {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                attendanceRequestFilters().forEach { option ->
                    FilterChip(leaveFilter == option.first, { leaveFilter = option.first },
                        label = { Text(option.second) })
                }
            }
        }
        val visibleLeaves = filterLeaveRequests(state.leaveRequests, leaveFilter)
        if (visibleLeaves.isEmpty()) {
            item { Text(health.hint(OfficeSection.LEAVES) ?: if (leaveFilter == "ALL") "暂无请假申请" else "没有符合筛选条件的请假申请",
                color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            items(visibleLeaves, key = { it.id }) { request ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(request.leaveTypeName, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Text(attendanceRequestStatusLabel(request.status), color = MaterialTheme.colorScheme.primary)
                        }
                        Text("${request.startDate} 至 ${request.endDate}")
                        Text(
                            "${formatAttendanceMinutes(request.requestedMinutes)} · ${request.reason}",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (request.status == "APPROVED" && health.available(OfficeSection.LEAVES)) {
                            TextButton({ onCancelLeave(request) }, contentPadding = PaddingValues(0.dp)) {
                                Text("申请销假")
                            }
                        }
                        TextButton({ onOpenApproval(request.approvalInstanceId) },
                            contentPadding = PaddingValues(0.dp)) { Text("查看审批流程") }
                    }
                }
            }
        }
        item { HaoChatSectionHeader("我的补卡与申诉", subtitle = "异常结果的纠正申请及审批状态") }
        item {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                attendanceRequestFilters().forEach { option ->
                    FilterChip(correctionFilter == option.first, { correctionFilter = option.first },
                        label = { Text(option.second) })
                }
            }
        }
        val visibleCorrections = filterCorrectionRequests(state.attendanceCorrections, correctionFilter)
        if (visibleCorrections.isEmpty()) {
            item { Text(health.hint(OfficeSection.CORRECTIONS) ?: if (correctionFilter == "ALL") "暂无补卡或申诉申请" else "没有符合筛选条件的申请",
                color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            items(visibleCorrections, key = { it.id }) { request ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth()) {
                            Text(attendanceCorrectionTypeLabel(request.requestType), fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f))
                            Text(attendanceRequestStatusLabel(request.status), color = MaterialTheme.colorScheme.primary)
                        }
                        Text("${request.date} · ${attendanceStatusLabel(request.originalStatusCode)} → ${attendanceStatusLabel(request.requestedStatusCode)}")
                        Text(request.reason, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton({ onOpenApproval(request.approvalInstanceId) },
                            contentPadding = PaddingValues(0.dp)) { Text("查看审批流程") }
                    }
                }
            }
        }
        item {
            Text(
                "移动端支持 Wi-Fi/外勤打卡、请假、销假、补卡和申诉；管理配置和报表导出仍请使用受控 Web 入口。",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AttendanceMonthCalendar(
    days: List<AttendanceCalendarDay>,
    today: String?,
    selectedDate: String?,
    onSelect: (String) -> Unit,
    embedded: Boolean = false,
) {
    val content: @Composable () -> Unit = {
        Column(Modifier.padding(horizontal = 4.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth()) {
                listOf("一", "二", "三", "四", "五", "六", "日").forEach { label ->
                    Text(label, Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            days.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    week.forEach { day ->
                        val dayLabel = attendanceCalendarDayAccessibilityLabel(day, today, selectedDate)
                        val daySelectable = day.inSelectedMonth && day.date != null
                        Box(
                            Modifier.weight(1f).heightIn(min = 48.dp)
                                .semantics(mergeDescendants = true) {
                                    contentDescription = dayLabel
                                    if (day.date == selectedDate) selected = true
                                    if (!day.inSelectedMonth) disabled()
                                }
                                .then(
                                    if (daySelectable) Modifier.clickable(
                                        role = Role.Button,
                                        onClickLabel = "查看$dayLabel",
                                    ) { day.date?.let(onSelect) }
                                    else Modifier,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (day.dayOfMonth != null) {
                                val isToday = day.date == today
                                Surface(
                                    modifier = Modifier.size(34.dp),
                                    shape = CircleShape,
                                    color = when {
                                        day.date == selectedDate -> MaterialTheme.colorScheme.primary
                                        isToday -> Color(0xFF00B8A9)
                                        else -> Color.Transparent
                                    },
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(if (isToday) "今" else day.dayOfMonth.toString(), fontSize = 13.sp,
                                            fontWeight = if (isToday || day.date == selectedDate) FontWeight.Bold else FontWeight.Medium,
                                            color = when {
                                                day.date == selectedDate || isToday -> Color.White
                                                day.inSelectedMonth -> MaterialTheme.colorScheme.onSurface
                                                else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
                                            })
                                        day.statusCode?.let {
                                            Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp).size(5.dp)
                                                .clip(CircleShape).background(if (isToday || day.date == selectedDate) Color.White else attendanceStatusColor(it)))
                                        }
                                        if (day.corrected) Text("修", Modifier.align(Alignment.TopEnd).padding(1.dp),
                                            fontSize = 7.sp, color = if (isToday || day.date == selectedDate) Color.White else MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                AttendanceLegend(Color(0xFF28A76F), "正常")
                AttendanceLegend(Color(0xFFE6A23C), "异常")
                AttendanceLegend(MaterialTheme.colorScheme.primary, "请假")
                AttendanceLegend(MaterialTheme.colorScheme.outline, "休息")
                Text("修 已纠正", fontSize = 10.sp, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
    if (embedded) content() else Card(Modifier.fillMaxWidth()) { content() }
}

@Composable
private fun AttendanceSelectedDay(
    date: String,
    result: AttendanceDailyResult?,
    onDismiss: () -> Unit,
    onCorrect: (() -> Unit)?,
) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(attendanceSelectedDayTitle(date), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                IconButton(onDismiss, Modifier.size(minimumTouchTargetDp.dp)) {
                    Icon(Icons.Default.Close, "关闭日期详情")
                }
            }
            if (result == null) {
                Text("服务端未返回这一天的考勤结果。未返回不等于缺卡或异常。",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(attendanceStatusLabel(result.statusCode), color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold)
                    if (result.corrected) Text(" · 已纠正", fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.outline)
                }
                Text(result.statusDescription.ifBlank { "暂无结果说明" })
                Text(listOfNotNull(result.shiftName, "${result.clockCount} 次打卡").joinToString(" · "),
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (onCorrect != null && canRequestAttendanceCorrection(result)) {
                    Button(onCorrect, Modifier.align(Alignment.End)) { Text("申请补卡/申诉") }
                }
            }
        }
    }
}

@Composable
private fun AttendanceLegend(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(color))
        Text(label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp))
    }
}

private fun attendanceStatusColor(status: String): Color = when (attendanceStatusGroup(status)) {
    "NORMAL" -> Color(0xFF28A76F)
    "LEAVE" -> Color(0xFF3267E3)
    "REST" -> Color(0xFF7D8799)
    else -> Color(0xFFE6A23C)
}

@Composable
private fun LeaveCancellationDialog(
    request: LeaveRequestSummary,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("确认销假？") },
        text = {
            Column {
                Text("${request.leaveTypeName} · ${request.startDate} 至 ${request.endDate}。服务端只允许销掉本人已批准的请假，并恢复余额。")
                OutlinedTextField(reason, { reason = it.take(500) }, Modifier.fillMaxWidth().padding(top = 10.dp),
                    label = { Text("销假原因") }, minLines = 3, maxLines = 6)
            }
        },
        confirmButton = {
            Button({ onConfirm(reason) }, enabled = reason.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) {
                Text("确认销假")
            }
        },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

internal fun attendanceWorkbenchSubtitle(today: AttendanceToday?): String = when {
    today == null -> "今日安排与假期"
    today.nonWorking -> today.calendarName ?: "今日休息"
    today.shiftName != null -> today.shiftName
    else -> "今日未排班"
}

internal fun attendanceQuickActionSpecs(): List<AttendanceQuickActionSpec> = listOf(
    AttendanceQuickActionSpec("LEAVE", "请假", false),
    AttendanceQuickActionSpec("CORRECTION", "补卡/申诉", false),
    AttendanceQuickActionSpec("CLOCK", "打卡", true),
)

internal fun attendanceCanMoveToNextMonth(
    month: String,
    current: YearMonth = YearMonth.now(),
): Boolean = runCatching { YearMonth.parse(month).isBefore(current) }.getOrDefault(false)

internal fun attendanceMonthCompactSummary(summary: AttendanceResultSummary?): String = when {
    summary == null -> "月度结果由服务端生成，未返回不等于异常"
    else -> "正常 ${summary.normalDays} · 异常 ${summary.abnormalDays} · 请假 ${summary.leaveDays} · 休息 ${summary.nonWorkingDays}"
}

internal fun attendanceDayLabel(today: AttendanceToday): String = when {
    today.nonWorking -> "休息日"
    today.records.isNotEmpty() -> "已打卡"
    today.shiftName != null -> "待打卡"
    else -> "未排班"
}

internal fun attendanceScheduleLabel(today: AttendanceToday): String = when {
    today.nonWorking -> today.calendarName ?: "非工作日"
    today.shiftName != null -> listOfNotNull(
        today.groupName,
        today.shiftName,
        if (today.startTime != null && today.endTime != null) "${today.startTime}–${today.endTime}" else null,
    ).joinToString(" · ")
    else -> "未找到生效的考勤组或班次"
}

internal fun attendanceClockTypeLabel(type: String): String = when (type) {
    "IN" -> "上班"
    "OUT" -> "下班"
    else -> type
}

internal fun attendanceRequestStatusLabel(status: String): String = when (status) {
    "PENDING" -> "审批中"
    "APPROVED" -> "已通过"
    "REJECTED" -> "已拒绝"
    "CANCELLED" -> "已取消"
    else -> status
}

internal fun attendanceCorrectionTypeLabel(type: String): String = when (type) {
    "CLOCK_CORRECTION" -> "补卡申请"
    "APPEAL" -> "考勤申诉"
    else -> type
}

internal fun attendanceStatusLabel(status: String): String = when (status) {
    "NORMAL" -> "正常"
    "LATE" -> "迟到"
    "EARLY" -> "早退"
    "LATE_EARLY" -> "迟到且早退"
    "MISSING_IN" -> "缺上班卡"
    "MISSING_OUT" -> "缺下班卡"
    "MISSING_BOTH" -> "缺上下班卡"
    "INSUFFICIENT_MINUTES" -> "工时不足"
    "LATE_INSUFFICIENT" -> "迟到且工时不足"
    "LEAVE" -> "请假"
    "NON_WORKING" -> "休息日"
    "UNASSIGNED" -> "未排班"
    else -> status
}

internal fun attendanceSummaryLabel(summary: AttendanceResultSummary): String =
    "出勤 ${summary.workingDays} 天 · 正常 ${summary.normalDays} 天 · 异常 ${summary.abnormalDays} 天 · " +
        "请假 ${summary.leaveDays} 天 · 休息 ${summary.nonWorkingDays} 天"

internal fun attendanceCalendarCollapseSummary(
    summary: AttendanceResultSummary?,
    selectedDate: String?,
    selectedResult: AttendanceDailyResult?,
): String = when {
    selectedDate != null && selectedResult != null ->
        "${attendanceSelectedDayTitle(selectedDate)} · ${attendanceStatusLabel(selectedResult.statusCode)}"
    selectedDate != null -> "${attendanceSelectedDayTitle(selectedDate)} · 服务端暂无结果"
    summary != null -> "正常 ${summary.normalDays} · 异常 ${summary.abnormalDays} · 请假 ${summary.leaveDays} · 休息 ${summary.nonWorkingDays}"
    else -> "选择日期可查看服务端返回的考勤结果"
}

internal fun attendanceMonthLabel(raw: String): String = runCatching {
    val month = java.time.YearMonth.parse(raw)
    "${month.year}年${month.monthValue}月"
}.getOrDefault(raw)

internal fun attendanceResultFilters(): List<Pair<String, String>> = listOf(
    "ALL" to "全部", "NORMAL" to "正常", "ABNORMAL" to "异常", "LEAVE" to "请假", "REST" to "休息/未排班",
)

internal fun attendanceStatusGroup(status: String): String = when (status) {
    "NORMAL" -> "NORMAL"
    "LEAVE" -> "LEAVE"
    "NON_WORKING", "UNASSIGNED" -> "REST"
    else -> "ABNORMAL"
}

internal fun attendanceCalendarDays(
    month: String,
    results: List<AttendanceDailyResult>,
): List<AttendanceCalendarDay> {
    val yearMonth = runCatching { java.time.YearMonth.parse(month) }.getOrNull() ?: return emptyList()
    val byDate = results.mapNotNull { result ->
        runCatching { java.time.LocalDate.parse(result.date) }.getOrNull()
            ?.takeIf { java.time.YearMonth.from(it) == yearMonth }
            ?.let { it to result }
    }.toMap()
    val leading = yearMonth.atDay(1).dayOfWeek.value - 1
    val occupied = leading + yearMonth.lengthOfMonth()
    val cellCount = if (occupied <= 35) 35 else 42
    val firstCell = yearMonth.atDay(1).minusDays(leading.toLong())
    return (0 until cellCount).map { index ->
        val date = firstCell.plusDays(index.toLong())
        val inSelectedMonth = java.time.YearMonth.from(date) == yearMonth
        val result = if (inSelectedMonth) byDate[date] else null
        AttendanceCalendarDay(
            date.toString(), date.dayOfMonth, result?.statusCode, result?.corrected == true, inSelectedMonth,
        )
    }
}

internal fun attendanceSelectedDayTitle(date: String): String = runCatching {
    val parsed = java.time.LocalDate.parse(date)
    "${parsed.monthValue}月${parsed.dayOfMonth}日 · ${listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")[parsed.dayOfWeek.value - 1]}"
}.getOrDefault(date)

internal fun filterAttendanceResults(
    results: List<AttendanceDailyResult>,
    filter: String,
): List<AttendanceDailyResult> = results.filter { result ->
    when (filter) {
        "NORMAL" -> result.statusCode == "NORMAL"
        "LEAVE" -> result.statusCode == "LEAVE"
        "REST" -> result.statusCode in setOf("NON_WORKING", "UNASSIGNED")
        "ABNORMAL" -> result.statusCode !in setOf("NORMAL", "LEAVE", "NON_WORKING", "UNASSIGNED")
        else -> true
    }
}

internal fun canRequestAttendanceCorrection(result: AttendanceDailyResult): Boolean =
    !result.corrected && result.statusCode !in setOf("NORMAL", "LEAVE", "NON_WORKING", "UNASSIGNED")

internal fun attendanceRequestFilters(): List<Pair<String, String>> = listOf(
    "ALL" to "全部", "PENDING" to "审批中", "APPROVED" to "已通过",
    "REJECTED" to "已拒绝", "CANCELLED" to "已取消",
)

internal fun filterLeaveRequests(
    requests: List<LeaveRequestSummary>,
    status: String,
): List<LeaveRequestSummary> = if (status == "ALL") requests else requests.filter { it.status == status }

internal fun filterCorrectionRequests(
    requests: List<AttendanceCorrectionRequest>,
    status: String,
): List<AttendanceCorrectionRequest> = if (status == "ALL") requests else requests.filter { it.status == status }

internal fun formatAttendanceMinutes(minutes: Int): String {
    val sign = if (minutes < 0) "-" else ""
    val absolute = kotlin.math.abs(minutes)
    val days = absolute / 480
    val remainder = absolute % 480
    val hours = remainder / 60
    val minutePart = remainder % 60
    return sign + buildList {
        if (days > 0) add("${days}天")
        if (hours > 0) add("${hours}小时")
        if (minutePart > 0 || isEmpty()) add("${minutePart}分钟")
    }.joinToString("")
}
