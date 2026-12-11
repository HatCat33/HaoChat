package com.haochat.mobile.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.haochat.mobile.MainUiState
import com.haochat.mobile.MainViewModel
import com.haochat.mobile.MessageDiscoveryView
import com.haochat.mobile.model.MessageDiscoveryItem
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal data class DiscoverySummary(val direct: Int, val groups: Int, val files: Int)
internal data class DiscoverySection(val code: String, val title: String, val items: List<MessageDiscoveryItem>)
internal data class DiscoveryScopePresentation(val title: String, val description: String, val scoped: Boolean)

internal fun discoveryScopePresentation(
    conversationId: String?,
    group: Boolean?,
    scopeTitle: String?,
): DiscoveryScopePresentation = if (conversationId != null && group != null) {
    DiscoveryScopePresentation(
        title = scopeTitle?.takeIf(String::isNotBlank) ?: "当前会话",
        description = "仅查当前${if (group) "群聊" else "单聊"}的可见记录",
        scoped = true,
    )
} else DiscoveryScopePresentation("企业消息查找", "检索当前账号有权查看的单聊、群聊与文件消息", false)

internal fun discoveryItemAccessibilityLabel(item: MessageDiscoveryItem): String = buildList {
    add(if (item.messageType == "FILE") "文件消息" else if (item.group) "群聊消息" else "单聊消息")
    add(messageDiscoveryText(item))
    add("点击回到原会话")
}.joinToString("，")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MessageDiscoveryScreen(state: MainUiState, viewModel: MainViewModel) {
    BackHandler(onBack = viewModel::closeMessageDiscovery)
    var filter by rememberSaveable(state.messageDiscoveryView) { mutableStateOf("ALL") }
    val scope = discoveryScopePresentation(
        state.messageDiscoveryConversationId,
        state.messageDiscoveryConversationGroup,
        state.messageDiscoveryScopeTitle,
    )
    Surface(Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(if (scope.scoped) "查找当前聊天" else "企业消息查找") },
                    navigationIcon = {
                        IconButton(viewModel::closeMessageDiscovery) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回")
                        }
                    },
                    actions = {
                        if (state.messageDiscoveryView == MessageDiscoveryView.FAVORITES) {
                            IconButton(viewModel::loadFavoriteMessages) { Icon(Icons.Default.Refresh, "刷新收藏") }
                        }
                    },
                )
            },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                if (state.messageDiscoveryConversationId != null) {
                    ListItem(
                        headlineContent = { Text(scope.title) },
                        supportingContent = { Text(scope.description) },
                        leadingContent = { Icon(Icons.Default.Search, null) },
                        trailingContent = {
                            TextButton(viewModel::clearMessageDiscoveryScope) { Text("查全部") }
                        },
                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    )
                } else {
                    Text(
                        scope.description,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TabRow(selectedTabIndex = state.messageDiscoveryView.ordinal) {
                    Tab(state.messageDiscoveryView == MessageDiscoveryView.SEARCH,
                        { viewModel.selectMessageDiscoveryView(MessageDiscoveryView.SEARCH) },
                        text = { Text("消息搜索") })
                    Tab(state.messageDiscoveryView == MessageDiscoveryView.FAVORITES,
                        { viewModel.selectMessageDiscoveryView(MessageDiscoveryView.FAVORITES) },
                        text = { Text("我的收藏 ${state.favoriteMessages.size}") })
                }
                when (state.messageDiscoveryView) {
                    MessageDiscoveryView.SEARCH -> SearchMessages(state, viewModel, filter) { filter = it }
                    MessageDiscoveryView.FAVORITES -> {
                        val scopedFavorites = remember(
                            state.favoriteMessages,
                            state.messageDiscoveryConversationId,
                            state.messageDiscoveryConversationGroup,
                        ) {
                            scopeDiscoveryItems(state.favoriteMessages, state.messageDiscoveryConversationId,
                                state.messageDiscoveryConversationGroup)
                        }
                        DiscoveryFilterBar(filter, { filter = it }, scopedFavorites)
                        val visible = remember(scopedFavorites, filter) {
                            filterDiscoveryItems(scopedFavorites, filter)
                        }
                        DiscoveryItems(visible,
                            if (filter == "ALL") "暂无收藏" else "此分类暂无收藏",
                            if (filter == "ALL") "你在单聊和群聊中收藏的消息会显示在这里" else "可切换其他分类查看",
                            Modifier.weight(1f), viewModel::openDiscoveredMessage)
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchMessages(
    state: MainUiState,
    viewModel: MainViewModel,
    filter: String,
    onFilter: (String) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            state.messageDiscoveryQuery,
            viewModel::searchMessages,
            Modifier.fillMaxWidth().padding(16.dp),
            label = { Text("搜索消息") },
            placeholder = { Text("至少输入 2 个字符") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = {
                if (state.messageDiscoverySearching) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            },
            singleLine = true,
        )
        val scopedResults = remember(
            state.messageSearchResults,
            state.messageDiscoveryConversationId,
            state.messageDiscoveryConversationGroup,
        ) {
            scopeDiscoveryItems(state.messageSearchResults, state.messageDiscoveryConversationId,
                state.messageDiscoveryConversationGroup)
        }
        DiscoveryFilterBar(filter, onFilter, scopedResults)
        val visible = remember(scopedResults, filter) {
            filterDiscoveryItems(scopedResults, filter)
        }
        val empty = if (visible.isEmpty() && scopedResults.isNotEmpty() && filter != "ALL")
            "此分类暂无消息" to "可切换其他分类查看搜索结果"
        else messageSearchEmptyState(state.messageDiscoveryQuery, visible)
        DiscoveryItems(visible, empty.first, empty.second, Modifier.weight(1f), viewModel::openDiscoveredMessage)
    }
}

@Composable
private fun DiscoveryFilterBar(
    selected: String,
    onSelect: (String) -> Unit,
    items: List<MessageDiscoveryItem>,
) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        discoveryFilters().forEach { option ->
            FilterChip(
                selected = selected == option.first,
                onClick = { onSelect(option.first) },
                label = { Text("${option.second} ${filterDiscoveryItems(items, option.first).size}") },
            )
        }
    }
}

@Composable
private fun DiscoveryItems(
    items: List<MessageDiscoveryItem>,
    emptyTitle: String,
    emptySubtitle: String,
    modifier: Modifier,
    onOpen: (MessageDiscoveryItem) -> Unit,
) {
    if (items.isEmpty()) {
        Box(modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) {
            Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                Icon(Icons.Default.Bookmark, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.outline)
                Text(emptyTitle, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp))
                Text(emptySubtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        return
    }
    val summary = remember(items) { discoverySummary(items) }
    val sections = remember(items) { discoverySections(items) }
    LazyColumn(modifier, contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Card(Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Column(Modifier.padding(16.dp)) {
                    Text("${items.size} 条可见结果", fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Text("单聊 ${summary.direct} · 群聊 ${summary.groups} · 文件 ${summary.files}",
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Text("仅可回到当前仍可见且类型匹配的会话", fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
        }
        sections.forEach { section ->
            item(key = "discovery-section-${section.code}") {
                Text("${section.title} · ${section.items.size}", fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 4.dp))
            }
            items(section.items, key = { "${it.group}-${it.messageId}" }) { item ->
                Card(
                    Modifier.fillMaxWidth().semantics {
                        contentDescription = discoveryItemAccessibilityLabel(item)
                        role = Role.Button
                    }.clickable { onOpen(item) },
                ) {
                    ListItem(
                        headlineContent = {
                            Text(messageDiscoveryText(item), maxLines = 3, overflow = TextOverflow.Ellipsis)
                        },
                        supportingContent = {
                            Text("${if (item.group) "群聊" else "单聊"} · ${formatDiscoveryTime(item.timestamp)}",
                                fontSize = 11.sp)
                        },
                        leadingContent = {
                            Icon(if (item.messageType == "FILE") Icons.Default.Description
                                else if (item.group) Icons.Default.Groups else Icons.Default.Person, null)
                        },
                        trailingContent = { Icon(Icons.Default.ChevronRight, "打开原会话") },
                    )
                }
            }
        }
    }
}

internal fun messageSearchEmptyState(
    query: String,
    items: List<MessageDiscoveryItem>,
): Pair<String, String> = when {
    query.length < 2 -> "搜索聊天记录" to "输入至少 2 个字符，同时检索单聊和群聊"
    items.isEmpty() -> "未找到消息" to "请尝试其他关键词"
    else -> "" to ""
}

internal fun messageDiscoveryText(item: MessageDiscoveryItem): String = when {
    item.recalled -> "消息已撤回"
    item.messageType == "FILE" -> item.content.ifBlank { "文件消息" }
    item.content.isBlank() -> "无文本内容"
    else -> item.content
}

internal fun discoveryFilters(): List<Pair<String, String>> = listOf(
    "ALL" to "全部", "DIRECT" to "单聊", "GROUP" to "群聊", "FILE" to "文件",
)

internal fun filterDiscoveryItems(
    items: List<MessageDiscoveryItem>,
    filter: String,
): List<MessageDiscoveryItem> = items.filter { item ->
    when (filter) {
        "DIRECT" -> !item.group && item.messageType != "FILE"
        "GROUP" -> item.group && item.messageType != "FILE"
        "FILE" -> item.messageType == "FILE"
        else -> true
    }
}

internal fun scopeDiscoveryItems(
    items: List<MessageDiscoveryItem>,
    conversationId: String?,
    group: Boolean?,
): List<MessageDiscoveryItem> = if (conversationId == null || group == null) items else
    items.filter { it.conversationId == conversationId && it.group == group }

internal fun discoverySummary(items: List<MessageDiscoveryItem>): DiscoverySummary = DiscoverySummary(
    direct = items.count { !it.group && it.messageType != "FILE" },
    groups = items.count { it.group && it.messageType != "FILE" },
    files = items.count { it.messageType == "FILE" },
)

internal fun discoverySections(items: List<MessageDiscoveryItem>): List<DiscoverySection> = listOfNotNull(
    items.filter { !it.group && it.messageType != "FILE" }.takeIf { it.isNotEmpty() }
        ?.let { DiscoverySection("DIRECT", "单聊消息", it.sortedByDescending(MessageDiscoveryItem::timestamp)) },
    items.filter { it.group && it.messageType != "FILE" }.takeIf { it.isNotEmpty() }
        ?.let { DiscoverySection("GROUP", "群聊消息", it.sortedByDescending(MessageDiscoveryItem::timestamp)) },
    items.filter { it.messageType == "FILE" }.takeIf { it.isNotEmpty() }
        ?.let { DiscoverySection("FILE", "文件消息", it.sortedByDescending(MessageDiscoveryItem::timestamp)) },
)

private fun formatDiscoveryTime(raw: String): String = runCatching {
    DateTimeFormatter.ofPattern("M月d日 HH:mm").format(Instant.parse(raw).atZone(ZoneId.systemDefault()))
}.getOrDefault(raw)
