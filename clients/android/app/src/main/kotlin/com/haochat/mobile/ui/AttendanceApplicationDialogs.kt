package com.haochat.mobile.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.haochat.mobile.model.*

@Composable
internal fun LeaveApplicationDialog(
    leaveTypes: List<LeaveType>,
    balances: List<LeaveBalance>,
    definitions: List<ApprovalDefinitionSummary>,
    onDismiss: () -> Unit,
    onSubmit: (String, String, String, String, Int?, String, String) -> Unit,
) {
    var typeId by remember { mutableStateOf<String?>(null) }
    var start by remember { mutableStateOf("") }
    var end by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf("DAY") }
    var minutes by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    var definitionId by remember { mutableStateOf<String?>(definitions.singleOrNull()?.id) }
    val type = leaveTypes.firstOrNull { it.id == typeId }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("提交请假申请") },
        text = {
            LazyColumn(Modifier.heightIn(max = 560.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item { ChoiceField("假期类型", type?.name, leaveTypes.map { it.id to it.name }) { typeId = it } }
                type?.let { selected ->
                    item {
                        val balance = balances.firstOrNull { it.leaveTypeId == selected.id }
                        Text(
                            "最小单位 ${formatAttendanceMinutes(selected.minimumUnitMinutes)}" +
                                (balance?.let { " · 剩余 ${formatAttendanceMinutes(it.remainingMinutes)}" } ?: "") +
                                if (selected.proofRequired) " · 需要证明，请使用 Web 提交附件" else "",
                            fontSize = 11.sp,
                            color = if (selected.proofRequired) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                item { DateTextField("开始日期", start) { start = it } }
                item { DateTextField("结束日期", end) { end = it } }
                item { ChoiceField("请假单位", attendanceDurationUnitLabel(unit), listOf(
                    "DAY" to "全天", "HALF_DAY" to "半天", "HOUR" to "按小时",
                )) { unit = it } }
                if (unit == "HOUR") item {
                    OutlinedTextField(minutes, { minutes = it.filter(Char::isDigit).take(5) }, Modifier.fillMaxWidth(),
                        label = { Text("请假分钟数") }, singleLine = true)
                }
                item {
                    OutlinedTextField(reason, { reason = it.take(1000) }, Modifier.fillMaxWidth(),
                        label = { Text("请假事由") }, minLines = 3, maxLines = 6,
                        supportingText = { Text("${reason.length}/1000") })
                }
                item { ChoiceField("审批流程", definitions.firstOrNull { it.id == definitionId }?.name,
                    definitions.map { it.id to it.name }) { definitionId = it } }
                if (definitions.isEmpty()) item {
                    Text("企业尚未发布 LEAVE 审批流程，当前无法提交。", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                { onSubmit(typeId!!, start, end, unit, minutes.toIntOrNull(), reason, definitionId!!) },
                enabled = typeId != null && definitionId != null && start.isNotBlank() && end.isNotBlank() &&
                    reason.isNotBlank() && type?.proofRequired != true,
            ) { Text("提交申请") }
        },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

@Composable
internal fun AttendanceCorrectionDialog(
    policy: AttendanceRequestPolicy?,
    definitions: List<ApprovalDefinitionSummary>,
    initialDate: String = "",
    onDismiss: () -> Unit,
    onSubmit: (String, String, String, String, String) -> Unit,
) {
    var date by remember(initialDate) { mutableStateOf(initialDate) }
    var type by remember { mutableStateOf("CLOCK_CORRECTION") }
    var status by remember { mutableStateOf("NORMAL") }
    var reason by remember { mutableStateOf("") }
    var definitionId by remember { mutableStateOf<String?>(definitions.singleOrNull()?.id) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("补卡或考勤申诉") },
        text = {
            LazyColumn(Modifier.heightIn(max = 540.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item { policy?.let { Text("可申请最近 ${it.windowDays} 天；每月补卡上限 ${it.monthlyLimit} 次",
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
                item { DateTextField("异常日期", date) { date = it } }
                item { ChoiceField("申请类型", attendanceCorrectionTypeLabel(type), listOf(
                    "CLOCK_CORRECTION" to "补卡申请", "APPEAL" to "考勤申诉",
                )) { type = it } }
                item { ChoiceField("申请调整为", attendanceStatusLabel(status), attendanceTargetStatuses().map {
                    it to attendanceStatusLabel(it)
                }) { status = it } }
                item {
                    OutlinedTextField(reason, { reason = it.take(1000) }, Modifier.fillMaxWidth(),
                        label = { Text("补卡或申诉原因") }, minLines = 3, maxLines = 6,
                        supportingText = { Text("${reason.length}/1000") })
                }
                item { ChoiceField("审批流程", definitions.firstOrNull { it.id == definitionId }?.name,
                    definitions.map { it.id to it.name }) { definitionId = it } }
                if (definitions.isEmpty()) item {
                    Text("企业尚未发布 CLOCK_CORRECTION 审批流程，当前无法提交。",
                        color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button({ onSubmit(date, type, status, reason, definitionId!!) },
                enabled = definitionId != null && date.isNotBlank() && reason.isNotBlank()) { Text("提交申请") }
        },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

@Composable
private fun DateTextField(label: String, value: String, onValue: (String) -> Unit) {
    OutlinedTextField(value, { onValue(it.take(10)) }, Modifier.fillMaxWidth(), label = { Text(label) },
        placeholder = { Text("例如 2026-12-06") }, singleLine = true)
}

@Composable
private fun ChoiceField(label: String, selected: String?, choices: List<Pair<String, String>>, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        Text(label, fontSize = 12.sp)
        Box {
            OutlinedButton({ expanded = true }, Modifier.fillMaxWidth(), enabled = choices.isNotEmpty()) {
                Text(selected ?: "请选择", Modifier.weight(1f))
                Icon(Icons.Default.ArrowDropDown, null)
            }
            DropdownMenu(expanded, { expanded = false }) {
                choices.forEach { (id, text) ->
                    DropdownMenuItem(text = { Text(text) }, onClick = { expanded = false; onSelect(id) })
                }
            }
        }
    }
}

internal fun attendanceDurationUnitLabel(unit: String): String = when (unit) {
    "DAY" -> "全天"
    "HALF_DAY" -> "半天"
    "HOUR" -> "按小时"
    else -> unit
}

internal fun attendanceTargetStatuses(): List<String> = listOf(
    "NORMAL", "LATE", "EARLY", "LATE_EARLY", "MISSING_IN", "MISSING_OUT", "MISSING_BOTH",
    "INSUFFICIENT_MINUTES", "LATE_INSUFFICIENT",
)
