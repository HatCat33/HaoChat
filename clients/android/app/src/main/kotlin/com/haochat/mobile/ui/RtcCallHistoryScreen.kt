package com.haochat.mobile.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.haochat.mobile.media.CallFilter
import com.haochat.mobile.media.callRecords
import com.haochat.mobile.media.durationLabel
import com.haochat.mobile.media.historyChat
import com.haochat.mobile.media.missed
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.RtcCallHistory

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RtcCallHistoryScreen(state: MainUiState, onBack: () -> Unit, onRetry: () -> Unit,
    onChat: (RtcCallHistory) -> Unit) {
    var filter by remember(state.session) { mutableStateOf(CallFilter.ALL) }
    var query by remember(state.session) { mutableStateOf("") }
    val records = remember(state.rtcHistory, state.session, state.conversations, filter, query) {
        state.callRecords(filter, query)
    }
    var chosen by remember(records, state.rtcHistoryLoading) { mutableStateOf<RtcCallHistory?>(null) }
    BackHandler(onBack = onBack)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Column { Text("通话记录"); Text("仅通话元数据，不含媒体内容", style = MaterialTheme.typography.labelSmall) } },
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回聊天") } },
                actions = { IconButton(onRetry, enabled = !state.rtcHistoryLoading) { Icon(Icons.Default.Refresh, "刷新") } },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                state.rtcHistoryError != null -> HaoChatStatePanel(
                    HaoChatStatePresentation("通话记录暂不可用", state.rtcHistoryError, HaoChatStateTone.ERROR, "重试"),
                    Modifier.padding(16.dp), onRetry,
                )
                state.rtcHistory.isEmpty() && !state.rtcHistoryLoading -> HaoChatStatePanel(
                    HaoChatStatePresentation("暂无通话记录", "发起、未接或结束的通话会显示在这里。"),
                    Modifier.padding(16.dp),
                )
                else -> Column(Modifier.fillMaxSize()) {
                    OutlinedTextField(query, { query = it.take(100) },
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        label = { Text("搜索最近 50 条记录中的联系人") }, singleLine = true)
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CallFilter.entries.forEach { item ->
                            FilterChip(filter == item, { filter = item }, label = { Text(item.label) })
                        }
                    }
                    if (records.isEmpty() && !state.rtcHistoryLoading) {
                        TextButton({ query = ""; filter = CallFilter.ALL }) { Text("没有匹配记录，清空筛选") }
                    }
                    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(12.dp)) {
                        items(records, key = { it.id }) { record ->
                            val outgoing = record.initiatorUserId == state.session?.userId
                            val title = state.historyChat(record)?.title ?: "企业成员"
                            RtcHistoryRow(record, title, outgoing, record.missed(state.session?.userId.orEmpty())) {
                                chosen = record
                            }
                        }
                    }
                }
            }
            if (state.rtcHistoryLoading) LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
        }
    }
    chosen?.let { record ->
        val chat = state.historyChat(record)
        val busy = state.voiceDraft != null || state.voiceRecording || state.voiceSending ||
            state.mediaSending || state.messageSending
        AlertDialog(onDismissRequest = { chosen = null }, title = { Text(chat?.title ?: "通话详情") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(rtcHistoryStateLabel(record, record.initiatorUserId == state.session?.userId))
                    Text("发起  ${EventTime.CALL.display(record.createdAt)}")
                    record.endedAt?.let { Text("结束  ${EventTime.CALL.display(it)}") }
                    record.durationLabel()?.let { Text("连接状态持续  $it") }
                    Text("仅记录服务端通话状态，无法据此判断双方是否听到声音。")
                    if (chat == null) Text("当前未找到对应的文字会话")
                    if (busy) Text("请先处理当前会话的录音或发送任务")
                }
            },
            confirmButton = { TextButton({ onChat(record) }, enabled = chat != null && !busy) { Text("打开文字会话") } },
            dismissButton = { TextButton({ chosen = null }) { Text("关闭") } })
    }
}

@Composable
private fun RtcHistoryRow(record: RtcCallHistory, peerName: String, outgoing: Boolean, missed: Boolean,
    select: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = select)) {
        ListItem(
            headlineContent = { Text(peerName, fontWeight = FontWeight.SemiBold) },
            supportingContent = {
                Text("${rtcHistoryStateLabel(record, outgoing)} · ${EventTime.CALL.display(record.createdAt)}")
            },
            leadingContent = {
                Icon(
                    when {
                        missed -> Icons.AutoMirrored.Filled.CallMissed
                        outgoing -> Icons.AutoMirrored.Filled.CallMade
                        else -> Icons.AutoMirrored.Filled.CallReceived
                    },
                    if (missed) "未接来电" else if (outgoing) "呼出" else "呼入",
                    tint = if (missed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            },
        )
    }
}

internal fun rtcHistoryStateLabel(record: RtcCallHistory, outgoing: Boolean): String = when (record.state) {
    "TIMED_OUT" -> if (outgoing) "对方未接听" else "未接来电"
    "REJECTED" -> if (outgoing) "对方已拒绝" else "已拒绝"
    "BUSY" -> "忙线"
    "FAILED" -> "连接失败"
    "CANCELLED" -> "已取消"
    "ENDED" -> if (record.connectedAt == null) "未连接" else "已结束"
    "CONNECTED", "RECONNECTING", "CONNECTING" -> "进行中"
    "INVITING", "RINGING" -> "呼叫中"
    else -> "状态待更新"
}
