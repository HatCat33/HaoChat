package com.haochat.mobile.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.haochat.mobile.messaging.DiscoveryMatch
import com.haochat.mobile.messaging.MatchKind
import kotlinx.coroutines.launch

@Composable
internal fun DiscoveryCategories(
    matches: List<DiscoveryMatch>, messages: Int, selected: MatchKind?, select: (MatchKind?) -> Unit,
) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected == null, { select(null) }, { Text("消息 $messages") })
        MatchKind.entries.forEach { kind ->
            val count = matches.count { it.kind == kind }
            if (count > 0) FilterChip(selected == kind, { select(kind) }, { Text("${kind.label} $count") })
        }
    }
}

@Composable
internal fun DiscoveryMatchList(
    matches: List<DiscoveryMatch>, modifier: Modifier, back: () -> Unit, open: suspend (DiscoveryMatch) -> Unit,
) {
    BackHandler(onBack = back)
    key(matches.firstOrNull()?.kind) {
        val scope = rememberCoroutineScope()
        var loading by remember { mutableStateOf(false) }
        Column(modifier) {
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            LazyColumn(Modifier.fillMaxSize()) {
                items(matches, key = { it.id }) { match ->
                    ListItem(
                        headlineContent = { Text(match.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(match.subtitle) },
                        leadingContent = { Icon(when (match.kind) {
                            MatchKind.CONTACT -> Icons.Default.Person
                            MatchKind.GROUP -> Icons.Default.Groups
                            MatchKind.FILE -> Icons.Default.Description
                        }, null) },
                        modifier = Modifier.clickable(enabled = !loading) {
                            if (!loading) {
                                loading = true
                                scope.launch {
                                    try { open(match) } finally { loading = false }
                                }
                            }
                        },
                    )
                }
            }
        }
    }
}
