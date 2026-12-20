package com.haochat.mobile.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.haochat.mobile.files.VersionComparison
import com.haochat.mobile.files.VersionContentMatch
import com.haochat.mobile.files.compareVersions
import com.haochat.mobile.files.defaultVersionPair
import com.haochat.mobile.model.FileVersion
import com.haochat.mobile.model.SecureFile

@Composable
internal fun FileVersionComparisonDialog(file: SecureFile, versions: List<FileVersion>, onDismiss: () -> Unit) {
    val defaults = defaultVersionPair(file, versions) ?: return
    var before by remember(file.id, defaults) { mutableIntStateOf(defaults.first) }
    var after by remember(file.id, defaults) { mutableIntStateOf(defaults.second) }
    val comparison = compareVersions(file, versions, before, after) ?: return
    AlertDialog(onDismissRequest = onDismiss, title = { Text("版本元数据比较") }, text = {
        Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(file.displayName, style = MaterialTheme.typography.titleSmall)
            Text("仅比较已授权的版本信息，不读取文件正文。", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            VersionSelector("基准版本", before, after, file.currentVersion, versions) { before = it }
            VersionSelector("对照版本", after, before, file.currentVersion, versions) { after = it }
            VersionComparisonContent(comparison, file.currentVersion)
        }
    }, confirmButton = { TextButton(onDismiss) { Text("完成") } })
}

@Composable
private fun VersionSelector(label: String, selected: Int, excluded: Int, current: Int, versions: List<FileVersion>, onChange: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({ open = true }, Modifier.fillMaxWidth()) {
            Text("$label：v$selected${if (selected == current) " · 当前" else ""}")
        }
        DropdownMenu(open, { open = false }) {
            versions.distinctBy { it.versionNo }.sortedByDescending { it.versionNo }.forEach { version ->
                DropdownMenuItem(text = { Text("v${version.versionNo}${if (version.versionNo == current) " · 当前" else ""}") },
                    enabled = version.versionNo != excluded, onClick = { onChange(version.versionNo); open = false })
            }
        }
    }
}

@Composable
internal fun VersionComparisonContent(comparison: VersionComparison, currentVersion: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val message = when (comparison.contentMatch) {
            VersionContentMatch.SAME -> "内容哈希一致"
            VersionContentMatch.DIFFERENT -> "内容哈希不同"
            VersionContentMatch.UNKNOWN -> "内容哈希不可判定"
        }
        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer) {
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(message, style = MaterialTheme.typography.titleSmall)
                val delta = comparison.byteDifference
                Text(if (delta.signum() == 0) "大小相同" else "对照版本${if (delta.signum() > 0) "增加" else "减少"} ${delta.abs()} 字节",
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        VersionMetadataBlock("基准", comparison.before, currentVersion)
        VersionMetadataBlock("对照", comparison.after, currentVersion)
    }
}

@Composable
private fun VersionMetadataBlock(label: String, version: FileVersion, currentVersion: Int) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("$label · v${version.versionNo}${if (version.versionNo == currentVersion) " · 当前" else ""}", style = MaterialTheme.typography.titleSmall)
            Text("大小：${formatBytes(version.sizeBytes)}（${version.sizeBytes} 字节）", style = MaterialTheme.typography.bodySmall)
            Text("类型：${version.mediaType}", style = MaterialTheme.typography.bodySmall)
            Text("创建：${EventTime.AUDIT.display(version.createdAt)}", style = MaterialTheme.typography.bodySmall)
            Text(fileVersionSourceLabel(version), style = MaterialTheme.typography.bodySmall)
            Text("SHA-256", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(version.sha256.takeIf { it.matches(Regex("[0-9a-fA-F]{64}")) }?.chunked(16)?.joinToString("\n") ?: "不可用",
                style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
        }
    }
}
