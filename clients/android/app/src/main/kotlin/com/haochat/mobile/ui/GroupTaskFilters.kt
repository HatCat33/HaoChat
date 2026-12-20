package com.haochat.mobile.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.haochat.mobile.group.GroupTaskFilter
import com.haochat.mobile.group.GroupTaskView
import java.time.Instant
import kotlinx.coroutines.delay

/** Foreground display clock only: no network, location, persistence or background polling. */
@Composable
internal fun rememberGroupTaskNow(): Instant {
    val owner = LocalLifecycleOwner.current
    val now by produceState(Instant.now(), owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = Instant.now()
                delay(1_000)
            }
        }
    }
    return now
}

@Composable
internal fun GroupTaskFilters(
    tasks: List<GroupTaskView>, filter: GroupTaskFilter, query: String, includeUpcoming: Boolean,
    enabled: Boolean, onFilter: (GroupTaskFilter) -> Unit, onQuery: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedTextField(query, { onQuery(it.take(200)) }, Modifier.fillMaxWidth(), enabled = enabled,
            label = { Text("搜索标题或说明") }, singleLine = true,
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = { if (query.isNotEmpty()) IconButton({ onQuery("") }, enabled = enabled) { Icon(Icons.Default.Close, "清空搜索") } })
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GroupTaskFilter.entries.filter { includeUpcoming || it != GroupTaskFilter.UPCOMING }.forEach { choice ->
                FilterChip(filter == choice, { onFilter(choice) }, enabled = enabled,
                    label = { Text("${choice.label} ${tasks.count { it.matches(choice, query) }}") })
            }
        }
        Text("仅筛选当前已加载的群任务", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun ColumnScope.GroupTaskNoMatches(onReset: () -> Unit) {
    Column(Modifier.fillMaxWidth().weight(1f).padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("没有符合条件的任务", style = MaterialTheme.typography.titleMedium)
        Text("可以更换状态或清空搜索。", color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onReset) { Text("查看全部任务") }
    }
}
