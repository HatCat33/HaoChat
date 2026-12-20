package com.haochat.mobile.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.haochat.mobile.messaging.MessageHistory
import com.haochat.mobile.model.ChatMessage

internal fun MessageHistory.sender(message: ChatMessage, self: String) = when {
    message.senderUserId == self -> "我"
    !message.senderDisplayName.isNullOrBlank() -> message.senderDisplayName
    group -> "群成员"
    else -> title
}

internal fun MessageHistory.hits(input: String, self: String): List<Int> {
    val query = input.trim()
    if (query.isEmpty() || loading || error != null) return emptyList()
    return items.indices.filter { index ->
        val message = items[index]
        message.recalledAt == null && (sender(message, self).contains(query, ignoreCase = true) ||
            message.messageType == "TEXT" && message.content.contains(query, ignoreCase = true))
    }
}

internal fun markedHistoryText(text: String, input: String, style: SpanStyle): AnnotatedString {
    val term = input.trim()
    if (term.isEmpty()) return AnnotatedString(text)
    return buildAnnotatedString {
        append(text)
        var start = text.indexOf(term, ignoreCase = true)
        while (start >= 0) {
            val end = start + term.length
            addStyle(style, start, end)
            start = text.indexOf(term, end, ignoreCase = true)
        }
    }
}

internal fun historyHitStep(index: Int, count: Int, delta: Int): Int? =
    if (count <= 0) null else Math.floorMod(index + delta, count)

@Composable
internal fun HistoryFind(query: String, update: (String) -> Unit, count: Int, index: Int,
    move: (Int) -> Unit, close: () -> Unit) {
    val focus = remember { FocusRequester() }
    val manager = LocalFocusManager.current
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        OutlinedTextField(query, { update(it.take(80)) }, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true,
            label = { Text("查找本页") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { manager.clearFocus() }),
            trailingIcon = {
                if (query.isNotEmpty()) IconButton({ update(""); focus.requestFocus() }) {
                    Icon(Icons.Default.Close, "清空查找文字")
                }
            })
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(when {
                query.isBlank() -> "文字或发送人"
                count == 0 -> "未找到"
                else -> "${index + 1} / $count"
            }, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.labelMedium)
            fun step(delta: Int) {
                manager.clearFocus()
                historyHitStep(index, count, delta)?.let(move)
            }
            IconButton({ step(-1) }, enabled = count > 1) {
                Icon(Icons.Default.KeyboardArrowUp, "上一条匹配")
            }
            IconButton({ step(1) }, enabled = count > 1) {
                Icon(Icons.Default.KeyboardArrowDown, "下一条匹配")
            }
            TextButton(close) { Text("结束查找") }
        }
    }
}
