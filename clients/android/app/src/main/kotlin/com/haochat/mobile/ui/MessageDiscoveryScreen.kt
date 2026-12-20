package com.haochat.mobile.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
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
import com.haochat.mobile.messaging.matches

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
} else DiscoveryScopePresentation("企业消息查找", "检索当前账号有权查看的单聊、群聊、语音与文件消息", false)

internal fun discoveryItemAccessibilityLabel(item: MessageDiscoveryItem): String = buildList {
    add(when (item.messageType) {
        "VOICE" -> "语音消息"
        "FILE" -> "文件消息"
        else -> if (item.group) "群聊消息" else "单聊消息"
    })
    add(messageDiscoveryText(item))
    add("点击回到原会话")
}.joinToString("，")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MessageDiscoveryScreen(state: MainUiState, viewModel: MainViewModel) {
    BackHandler(onBack = viewModel::closeMessageDiscovery)
    var filter by remember(state.session, state.messageDiscoveryView, state.messageDiscoveryConversationId) { mutableStateOf("ALL") }
    val scope = discoveryScopePresentation(
        state.messageDiscoveryConversationId,
        state.messageDiscoveryConversationGroup,
        state.messageDiscoveryScopeTitle,
    )
    Surface(Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                HaoChatDetailTopBar(
                    title = if (scope.scoped) "查找当前聊天" else "企业消息查找",
                    onBack = viewModel::closeMessageDiscovery,
                ) {
                    if (state.messageDiscoveryView == MessageDiscoveryView.FAVORITES) {
                        IconButton(viewModel::refreshDiscovery, enabled = !state.messageDiscoverySearching) {
                            Icon(Icons.Default.Refresh, "刷新收藏")
                        }
                    }
                }
            },
        ) { padding ->
            Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(padding)) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Column {
                        if (state.messageDiscoveryConversationId != null) {
                            ListItem(
                                headlineContent = { Text(scope.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
                        TabRow(
                            selectedTabIndex = state.messageDiscoveryView.ordinal,
                            containerColor = MaterialTheme.colorScheme.surface,
                        ) {
                            Tab(state.messageDiscoveryView == MessageDiscoveryView.SEARCH,
                                { viewModel.selectMessageDiscoveryView(MessageDiscoveryView.SEARCH) },
                                text = { Text("消息搜索") })
                            Tab(state.messageDiscoveryView == MessageDiscoveryView.FAVORITES,
                                { viewModel.selectMessageDiscoveryView(MessageDiscoveryView.FAVORITES) },
                                text = { Text("我的收藏") })
                        }
                    }
                }
                if (state.messageDiscoverySearching) LinearProgressIndicator(Modifier.fillMaxWidth())
                state.messageDiscoveryWarning?.let { warning ->
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text(warning, Modifier.weight(1f), color = MaterialTheme.colorScheme.error)
                        TextButton(viewModel::refreshDiscovery) { Text("重试") }
                    }
                }
                when (state.messageDiscoveryView) {
                    MessageDiscoveryView.SEARCH -> SearchMessages(state, viewModel, filter) { filter = it }
                    MessageDiscoveryView.FAVORITES -> {
                        if (state.messageDiscoverySearching ||
                            state.messageDiscoveryWarning != null && state.favoriteMessages.isEmpty()) return@Column
                        val scopedFavorites = remember(
                            state.favoriteMessages,
                            state.messageDiscoveryConversationId,
                            state.messageDiscoveryConversationGroup,
                        ) {
                            scopeDiscoveryItems(state.favoriteMessages, state.messageDiscoveryConversationId,
                                state.messageDiscoveryConversationGroup)
                        }
                        DiscoveryFilterBar(filter, { filter = it }, scopedFavorites, state.messageDiscoveryConversationGroup)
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
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column {
                HaoChatSearchBar(
                    value = state.messageDiscoveryQuery,
                    onValueChange = viewModel::searchMessages,
                    placeholder = "搜索消息（至少输入 2 个字符）",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
        val scopedResults = remember(
            state.messageSearchResults,
            state.messageDiscoveryConversationId,
            state.messageDiscoveryConversationGroup,
        ) {
            scopeDiscoveryItems(state.messageSearchResults, state.messageDiscoveryConversationId,
                state.messageDiscoveryConversationGroup)
        }
        if (state.messageDiscoverySearching) return@Column
        val results = state.unifiedSearchResults?.takeIf { state.messageDiscoveryConversationId == null }
        var kind by remember(results) { mutableStateOf<com.haochat.mobile.messaging.MatchKind?>(null) }
        if (results != null) {
            val user = state.session?.userId.orEmpty()
            val other = remember(results, user) { results.matches(user) }
            if (other.isNotEmpty()) {
                DiscoveryCategories(other, scopedResults.size, kind) { kind = it }
                if (kind != null) {
                    DiscoveryMatchList(other.filter { it.kind == kind }, Modifier.weight(1f),
                        { kind = null }, { viewModel.discoveryNavigation.open(results, it) })
                    return@Column
                }
            }
        }
        if (scopedResults.isNotEmpty()) DiscoveryFilterBar(filter, onFilter, scopedResults,
            state.messageDiscoveryConversationGroup, allowFiles = false)
        val visible = remember(scopedResults, filter) {
            filterDiscoveryItems(scopedResults, filter)
        }
        if (state.messageDiscoveryWarning != null && scopedResults.isEmpty()) return@Column
        val empty = if (state.messageDiscoveryConversationId != null && state.messageDiscoveryQuery.trim().length < 2)
            "搜索此聊天" to "输入至少 2 个字符，查找本会话中的文字"
        else if (visible.isEmpty() && scopedResults.isNotEmpty() && filter != "ALL")
            "此分类暂无消息" to "可切换其他分类查看搜索结果"
        else messageSearchEmptyState(state.messageDiscoveryQuery.trim(), visible)
        DiscoveryItems(visible, empty.first, empty.second, Modifier.weight(1f), viewModel::openDiscoveredMessage)
    }
}

@Composable
private fun DiscoveryFilterBar(
    selected: String,
    onSelect: (String) -> Unit,
    items: List<MessageDiscoveryItem>,
    group: Boolean?,
    allowFiles: Boolean = true,
) {
    if (group != null && !allowFiles) return
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        discoveryFilters().forEach { option ->
            if (option.first == "FILE" && !allowFiles || option.first == "DIRECT" && group == true ||
                option.first == "GROUP" && group == false) return@forEach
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
                HaoChatCard(
                    modifier = Modifier.semantics {
                        contentDescription = discoveryItemAccessibilityLabel(item)
                        role = Role.Button
                    },
                    onClick = { onOpen(item) },
                ) {
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                        headlineContent = {
                            Text(messageDiscoveryText(item), maxLines = 3, overflow = TextOverflow.Ellipsis)
                        },
                        supportingContent = {
                            Text("${if (item.group) "群聊" else "单聊"} · ${EventTime.SHORT.display(item.timestamp)}",
                                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        },
                        leadingContent = {
                            Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                                Icon(if (item.messageType == "FILE") Icons.Default.Description
                                    else if (item.group) Icons.Default.Groups else Icons.Default.Person, null,
                                    Modifier.padding(8.dp).size(20.dp), tint = MaterialTheme.colorScheme.primary)
                            }
                        },
                        trailingContent = { Icon(Icons.Default.ChevronRight, "打开原会话", tint = MaterialTheme.colorScheme.outline) },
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
    item.messageType == "VOICE" -> "语音消息"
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
