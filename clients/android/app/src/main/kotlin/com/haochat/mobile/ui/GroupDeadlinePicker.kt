package com.haochat.mobile.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.haochat.mobile.group.localPollDeadline
import com.haochat.mobile.group.groupDeadlineProblem
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GroupDeadlinePicker(
    deadline: Instant,
    enabled: Boolean,
    onValidityChange: (Boolean) -> Unit,
    maximumDays: Long = 90,
    initialPresetHours: Long? = 24,
    title: String = "截止时间",
    onChange: (Instant) -> Unit,
) {
    val context = LocalContext.current
    val zone = ZoneId.systemDefault()
    var preset by remember { mutableStateOf(initialPresetHours) }
    var dateOpen by remember { mutableStateOf(false) }
    var timeOpen by remember { mutableStateOf(false) }
    var selectedDate by remember { mutableStateOf(deadline.atZone(zone).toLocalDate()) }
    var error by remember { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(1L to "1 小时", 24L to "24 小时", 72L to "3 天", 168L to "7 天").forEach { (hours, label) ->
                FilterChip(preset == hours, {
                    preset = hours
                    error = null
                    onValidityChange(true)
                    onChange(Instant.now().plus(Duration.ofHours(hours)))
                }, enabled = enabled, label = { Text(label) })
            }
        }
        OutlinedButton({ dateOpen = true }, enabled = enabled) { Text("自定义日期与时间") }
        Text(EventTime.AUDIT.display(deadline.toString()), style = MaterialTheme.typography.bodySmall)
        Text("按设备时区 ${zone.id} 显示", style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        (error ?: groupDeadlineProblem(deadline, maxDays = maximumDays))?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
    if (dateOpen && enabled) DisposableEffect(context) {
        val local = deadline.atZone(zone)
        val dialog = DatePickerDialog(context, { _, year, month, day ->
            selectedDate = LocalDate.of(year, month + 1, day)
            dateOpen = false
            timeOpen = true
        }, local.year, local.monthValue - 1, local.dayOfMonth)
        dialog.datePicker.minDate = LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli()
        dialog.datePicker.maxDate = Instant.now().plus(Duration.ofDays(maximumDays)).toEpochMilli()
        dialog.setOnDismissListener { dateOpen = false }
        dialog.show()
        onDispose { dialog.dismiss() }
    }
    if (timeOpen && enabled) DisposableEffect(context, selectedDate) {
        val local = deadline.atZone(zone)
        val dialog = TimePickerDialog(context, { _, hour, minute ->
            val selected = localPollDeadline(selectedDate, LocalTime.of(hour, minute), zone)
            preset = null
            if (selected == null) {
                error = "该时间处于时区切换间隙，请重新选择截止时间后再创建。"
                onValidityChange(false)
            }
            else {
                error = groupDeadlineProblem(selected, maxDays = maximumDays)
                onValidityChange(error == null)
                onChange(selected)
            }
            timeOpen = false
        }, local.hour, local.minute, DateFormat.is24HourFormat(context))
        dialog.setOnDismissListener { timeOpen = false }
        dialog.show()
        onDispose { dialog.dismiss() }
    }
}
