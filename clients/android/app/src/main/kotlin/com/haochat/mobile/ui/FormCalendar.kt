package com.haochat.mobile.ui

import android.app.DatePickerDialog
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.haochat.mobile.approvalDate
import java.time.LocalDate

@Composable
internal fun FormCalendar(label: String, value: String, onValue: (String) -> Unit) {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    val latest by rememberUpdatedState(onValue)
    IconButton({ open = true }) { Icon(Icons.Default.DateRange, "选择$label") }
    if (open) DisposableEffect(context) {
        val initial = approvalDate(value) ?: LocalDate.now()
        val picker = DatePickerDialog(context, { _, year, month, day ->
            latest(LocalDate.of(year, month + 1, day).toString())
        }, initial.year, initial.monthValue - 1, initial.dayOfMonth)
        picker.setOnDismissListener { open = false }
        picker.show()
        onDispose { picker.setOnDismissListener(null); picker.dismiss() }
    }
}
