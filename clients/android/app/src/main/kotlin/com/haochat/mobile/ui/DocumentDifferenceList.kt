package com.haochat.mobile.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.haochat.mobile.document.DifferencePage
import com.haochat.mobile.document.documentDifferencePage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun DocumentDifferenceList(
    shown: NativeDocumentEditorState, other: NativeDocumentEditorState, comparison: String, modifier: Modifier,
) {
    var page by remember(shown, other) { mutableIntStateOf(0) }
    key(page, shown, other) {
        val result by produceState<DifferencePage?>(null) {
            value = withContext(Dispatchers.Default) { documentDifferencePage(shown, other, page) }
        }
        val data = result
        if (data == null) Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        } else LazyColumn(modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 8.dp)) {
            if (data.changes.isEmpty()) item { Text("标题及正文内容一致") }
            items(data.changes, key = { it.location }) { change ->
                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(change.location, style = MaterialTheme.typography.titleSmall)
                    ComparisonValue("所选版本", change.shown)
                    ComparisonValue(comparison, change.other)
                    HorizontalDivider()
                }
            }
            if (page > 0 || data.hasNext) item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    TextButton({ page-- }, enabled = page > 0) { Text("上一页") }
                    Text("第 ${page + 1} 页")
                    TextButton({ page++ }, enabled = data.hasNext) { Text("下一页") }
                }
            }
        }
    }
}

@Composable
private fun ComparisonValue(side: String, value: String?) {
    Text(side, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
    if (value.isNullOrEmpty()) Text(if (value == null) "此处不存在" else "内容为空",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    else Text(value)
}
