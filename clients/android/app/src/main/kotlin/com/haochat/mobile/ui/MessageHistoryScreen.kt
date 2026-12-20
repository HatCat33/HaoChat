package com.haochat.mobile.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.haochat.mobile.messaging.MessageHistory
import com.haochat.mobile.messaging.HistoryStep
import com.haochat.mobile.model.ChatMessage

internal fun historyMessageLabel(message: ChatMessage): String = when {
    message.recalledAt != null -> "此消息已撤回"
    message.messageType == "VOICE" -> "[语音]"
    message.messageType == "FILE" -> "[文件]"
    else -> message.content.ifBlank { "消息内容不可用" }
}

@Composable
internal fun MessageHistoryScreen(
    window: MessageHistory, self: String, back: () -> Unit, retry: () -> Unit, latest: () -> Unit,
    step: (HistoryStep) -> Unit, reference: (ChatMessage) -> Unit,
) {
    val available = !window.loading && window.error == null && window.items.isNotEmpty()
    var finding by remember(self, window.chatId, window.group, window.anchor, available) { mutableStateOf(false) }
    var query by remember(finding) { mutableStateOf("") }
    val hits = remember(query, window, self) { window.hits(query, self) }
    var hit by remember(query, hits) { mutableIntStateOf(0) }
    fun leaveFind() { finding = false; query = "" }
    val canReturn = !window.loading && window.referenceSources.isNotEmpty()
    fun navigateBack() {
        when {
            finding -> leaveFind()
            canReturn -> step(HistoryStep.SOURCE)
            else -> back()
        }
    }
    BackHandler { navigateBack() }
    // Keep the reading cursor untouched while navigating search matches.
    val reading = rememberLazyListState()
    val list = if (finding) rememberLazyListState() else reading
    val selected = hits.getOrNull(hit)
    LaunchedEffect(self, window.chatId, window.group, window.anchor, available) {
        val index = window.items.indexOfFirst { it.id == window.anchor }
        if (available && index >= 0) reading.scrollToItem(index, -reading.layoutInfo.viewportSize.height / 4)
    }
    LaunchedEffect(list, selected, query) {
        if (selected != null) list.scrollToItem(selected, -list.layoutInfo.viewportSize.height / 4)
        else if (finding && query.isBlank()) list.scrollToItem(reading.firstVisibleItemIndex,
            reading.firstVisibleItemScrollOffset)
    }
    val mark = SpanStyle(background = MaterialTheme.colorScheme.primary,
        color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.navigationBarsPadding().imePadding()) {
            HaoChatDetailTopBar("聊天记录 · ${window.title}", ::navigateBack) {
                if (!finding && canReturn) TextButton(back) { Text("关闭记录") }
                if (!finding && available) IconButton({ finding = true }) {
                    Icon(Icons.Default.Search, "查找本页记录")
                }
            }
            if (finding) HistoryFind(query, { query = it }, hits.size, hit, { hit = it }, ::leaveFind)
            when {
                window.loading -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                window.error != null -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(window.error)
                        TextButton(retry) { Text("重新定位") }
                    }
                }
                else -> LazyColumn(Modifier.fillMaxWidth().weight(1f), state = list,
                    contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(window.items, key = { it.id }) { message ->
                        val name = window.sender(message, self)
                        val label = when (message.id) {
                            window.origin -> " · 原消息"
                            window.anchor -> " · 当前定位"
                            else -> ""
                        }
                        val color = when {
                            message.id == selected?.let { window.items[it].id } -> MaterialTheme.colorScheme.tertiaryContainer
                            label.isNotEmpty() -> MaterialTheme.colorScheme.primaryContainer
                            else -> MaterialTheme.colorScheme.surface
                        }
                        Surface(shape = MaterialTheme.shapes.medium, color = color) {
                            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Avatar(name, size = 36)
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    val term = if (message.recalledAt == null) query else ""
                                    Text(markedHistoryText(name, term, mark), fontWeight = FontWeight.SemiBold)
                                    Text(EventTime.CALL.display(message.createdAt) + label,
                                        style = MaterialTheme.typography.labelMedium)
                                    if (window.reference(message) != null) {
                                        TextButton({ reference(message) }) { Text("查看引用消息") }
                                    }
                                    Text(markedHistoryText(historyMessageLabel(message),
                                        if (message.messageType == "TEXT" && message.content.isNotBlank()) term else "", mark))
                                    if (message.editedAt != null && message.recalledAt == null) {
                                        Text("已编辑", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (finding) return@Column
            HorizontalDivider()
            if (canReturn) {
                TextButton({ step(HistoryStep.SOURCE) }, Modifier.fillMaxWidth()) {
                    Text("返回引用来源 · ${window.referenceSources.size} 层")
                }
            }
            if (window.origin != window.anchor || window.adjacent(HistoryStep.EARLIER) != null ||
                window.adjacent(HistoryStep.LATER) != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    TextButton({ step(HistoryStep.EARLIER) }, enabled = window.adjacent(HistoryStep.EARLIER) != null) {
                        Text("更早记录")
                    }
                    TextButton({ step(HistoryStep.ORIGIN) }, enabled = window.adjacent(HistoryStep.ORIGIN) != null) {
                        Text("回到原消息")
                    }
                    TextButton({ step(HistoryStep.LATER) }, enabled = window.adjacent(HistoryStep.LATER) != null) {
                        Text("后续记录")
                    }
                }
            }
            TextButton(latest, Modifier.fillMaxWidth()) {
                Text(if (window.hasNewMessages) "有新消息 · 回到最新" else "打开会话查看最新消息")
            }
        }
    }
}
