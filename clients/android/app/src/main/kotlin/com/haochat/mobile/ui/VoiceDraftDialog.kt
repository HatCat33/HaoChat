package com.haochat.mobile.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private enum class DraftAction { REVIEW, DISCARD, RECORD_AGAIN }

@Composable
internal fun VoiceDraftDialog(
    duration: String,
    sending: Boolean,
    playing: Boolean,
    uploaded: Boolean,
    onPlay: () -> Unit,
    onStop: () -> Unit,
    onDiscard: () -> Unit,
    onRecord: () -> Unit,
    onSend: () -> Unit,
) {
    var action by remember { mutableStateOf(DraftAction.REVIEW) }
    if (action != DraftAction.REVIEW) {
        val again = action == DraftAction.RECORD_AGAIN
        AlertDialog(
            onDismissRequest = { action = DraftAction.REVIEW },
            title = { Text(if (again) "放弃当前录音并重录？" else "放弃这段录音？") },
            text = { Text(if (uploaded) "仅移除本机草稿，不会撤回服务器已收到的消息。" else "删除后无法恢复。") },
            confirmButton = {
                TextButton({ onDiscard(); if (again) onRecord() }) { Text(if (again) "确认重录" else "放弃录音") }
            },
            dismissButton = { TextButton({ action = DraftAction.REVIEW }) { Text("保留录音") } },
        )
        return
    }
    AlertDialog(
        onDismissRequest = { if (!sending) { onStop(); action = DraftAction.DISCARD } },
        title = { Text("确认语音消息") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FilledTonalButton(if (playing) onStop else onPlay, Modifier.fillMaxWidth(), enabled = !sending) {
                    Icon(if (playing) Icons.Default.Stop else Icons.Default.PlayArrow, null)
                    Text(if (playing) "停止试听 · $duration" else "试听 · $duration", Modifier.padding(start = 6.dp))
                }
                Text(if (uploaded) "录音已上传，重试将继续发送同一条语音。"
                    else "确认发送前，录音仅保存在本机。", style = MaterialTheme.typography.bodyMedium)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    TextButton({ onStop(); action = DraftAction.RECORD_AGAIN }, enabled = !sending) { Text("重录") }
                    TextButton({ onStop(); action = DraftAction.DISCARD }, enabled = !sending) { Text("放弃") }
                }
            }
        },
        confirmButton = {
            Button(onSend, enabled = !sending) { Text(if (sending) "发送中…" else if (uploaded) "重试发送" else "发送") }
        },
    )
}
