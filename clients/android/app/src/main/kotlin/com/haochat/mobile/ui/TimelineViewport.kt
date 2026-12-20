package com.haochat.mobile.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.haochat.mobile.MainUiState
import com.haochat.mobile.messaging.TimelineEdge
import com.haochat.mobile.messaging.ViewportRead
import com.haochat.mobile.messaging.newIncomingCount
import com.haochat.mobile.messaging.readTarget
import kotlinx.coroutines.delay

private fun LazyListState.tailEdge(): TimelineEdge? {
    val info = layoutInfo
    val tail = info.visibleItemsInfo.firstOrNull { it.index == 0 } ?: return null
    val id = tail.key as? String ?: return null
    return TimelineEdge(id, tail.offset, tail.size, info.viewportStartOffset + info.beforeContentPadding,
        info.viewportEndOffset - info.afterContentPadding, canScrollBackward, isScrollInProgress)
}

/** Watches a reverse-layout timeline. The UI reports visibility, never a guessed server cursor. */
@Composable
internal fun BoxScope.TimelineViewport(
    state: MainUiState,
    list: LazyListState,
    covered: Boolean,
    acknowledge: suspend (ViewportRead, () -> Boolean) -> Boolean,
    jump: () -> Unit,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateAsState()
    val window = LocalWindowInfo.current
    val foreground = window.isWindowFocused && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    val edge by remember(list) { derivedStateOf { list.tailEdge() } }
    val target = if (foreground && !covered) state.readTarget(edge) else null
    val latest = state.messages.lastOrNull() ?: return
    val visit = state.timelineVisit
    var seen by remember(visit) { mutableStateOf<Long?>(null) }
    var retry by remember(visit, latest.id) { mutableIntStateOf(0) }
    var failed by remember(visit, latest.id) { mutableStateOf(false) }
    val blocked by rememberUpdatedState(covered)
    LaunchedEffect(visit, latest.id, target?.sequence, retry) {
        if (target == null) return@LaunchedEffect
        fun visible(): Boolean = !blocked && window.isWindowFocused &&
            lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
            list.tailEdge()?.let { it.messageId == latest.id && it.readable() } == true
        delay(350)
        if (!visible()) return@LaunchedEffect
        seen = maxOf(seen ?: 0L, target.sequence)
        failed = !acknowledge(target, ::visible) && visible()
    }
    val away by remember(list) { derivedStateOf { list.canScrollBackward } }
    val pastLastRow by remember(list) { derivedStateOf { list.firstVisibleItemIndex > 0 } }
    val count = remember(state.messages, state.session?.userId, seen) {
        newIncomingCount(state.messages, state.session?.userId, seen)
    }
    if (covered) return
    val showRetry = failed && target != null
    if (showRetry || (away && (count > 0 || pastLastRow))) {
        FilledTonalButton(
            onClick = { if (showRetry) { failed = false; retry++ } else jump() },
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Icon(if (showRetry) Icons.Default.Refresh else Icons.Default.ArrowDownward, null, Modifier.size(17.dp))
            val label = when {
                showRetry -> "已读状态未同步，重试"
                count > 0 -> "${if (count > 99) "99+" else count} 条新消息"
                else -> "回到最新消息"
            }
            Text(label, Modifier.padding(start = 5.dp))
        }
    }
}
