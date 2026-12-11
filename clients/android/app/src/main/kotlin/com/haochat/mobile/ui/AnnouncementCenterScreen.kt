package com.haochat.mobile.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.haochat.mobile.MainUiState
import com.haochat.mobile.MainViewModel
import com.haochat.mobile.model.GroupAnnouncement
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AnnouncementCenter(state: MainUiState, viewModel: MainViewModel) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("ALL") }
    val visible = remember(state.announcements, query, filter) {
        filterAnnouncements(state.announcements, query, filter)
    }
    val summary = remember(state.announcements) { announcementSummary(state.announcements) }
    val sections = remember(visible) { announcementSections(visible) }
    BackHandler(onBack = viewModel::closeAnnouncements)
    Surface(Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                HaoChatDetailTopBar("群公告", viewModel::closeAnnouncements, subtitle = "重要信息确认") {
                        IconButton(viewModel::loadAnnouncements) { Icon(Icons.Default.Refresh, "刷新公告") }
                }
            },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                HaoChatHeroCard(
                    eyebrow = "群协作",
                    title = if (summary.pending == 0) "公告已全部确认" else "${summary.pending} 条公告待确认",
                    supportingText = "已确认 ${summary.confirmed} 条 · 每个群展示最新一条",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    icon = Icons.Default.Campaign,
                )
                OutlinedTextField(
                    query, { query = it.take(100) }, Modifier.fillMaxWidth().padding(16.dp),
                    placeholder = { Text("搜索群名、公告或发布人") }, leadingIcon = { Icon(Icons.Default.Search, null) },
                    singleLine = true,
                )
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    announcementFilters().forEach { option ->
                        FilterChip(filter == option.first, { filter = option.first }, label = { Text(option.second) })
                    }
                }
                if (visible.isEmpty()) {
                    EmptyState(if (state.announcements.isEmpty()) "暂无群公告" else "未找到公告",
                        if (state.announcements.isEmpty()) "你所在群聊的最新公告会显示在这里" else "请调整关键词或确认状态",
                        Modifier.weight(1f))
                } else LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    sections.forEach { section ->
                        item(key = "announcement-section-${section.title}") {
                            Text("${section.title} · ${section.items.size}", fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                        }
                        items(section.items, key = { it.id }) { announcement ->
                            AnnouncementCard(announcement) { viewModel.confirmAnnouncement(announcement) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnnouncementCard(announcement: GroupAnnouncement, onConfirm: () -> Unit) {
    var expanded by rememberSaveable(announcement.id) { mutableStateOf(false) }
    val preview = announcementPreview(announcement.content, expanded)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Campaign, null, tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(announcement.groupName, fontWeight = FontWeight.SemiBold)
                    Text("${announcement.publishedByDisplayName} · ${formatAnnouncementTime(announcement.publishedAt)}",
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.outline)
                }
                if (announcement.confirmedByMe) AssistChip(onClick = {}, enabled = false,
                    label = { Text("已确认") })
            }
            Text(preview, maxLines = if (expanded) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis)
            if (announcement.content.length > 120) {
                TextButton({ expanded = !expanded }, contentPadding = PaddingValues(0.dp)) {
                    Text(if (expanded) "收起" else "展开阅读全文")
                }
            }
            HorizontalDivider()
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("${announcement.confirmedCount} 人已确认", fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                if (!announcement.confirmedByMe) {
                    Button(onConfirm) { Text("确认收到") }
                }
            }
        }
    }
}

internal fun announcementWorkbenchSubtitle(announcements: List<GroupAnnouncement>): String = when {
    announcements.isEmpty() -> "我的群公告"
    announcements.any { !it.confirmedByMe } -> "${announcements.count { !it.confirmedByMe }} 条待确认"
    else -> "${announcements.size} 条最新公告"
}

internal fun announcementFilters(): List<Pair<String, String>> = listOf(
    "ALL" to "全部", "PENDING" to "待确认", "CONFIRMED" to "已确认",
)

internal fun filterAnnouncements(
    announcements: List<GroupAnnouncement>,
    query: String,
    filter: String,
): List<GroupAnnouncement> {
    val keyword = query.trim()
    return announcements.filter { announcement ->
        (filter == "ALL" || filter == "PENDING" && !announcement.confirmedByMe ||
            filter == "CONFIRMED" && announcement.confirmedByMe) &&
            (keyword.isEmpty() || listOf(announcement.groupName, announcement.content,
                announcement.publishedByDisplayName).any { it.contains(keyword, ignoreCase = true) })
    }.sortedWith(compareBy<GroupAnnouncement> { it.confirmedByMe }.thenByDescending { it.publishedAt })
}

internal fun announcementSummary(announcements: List<GroupAnnouncement>): AnnouncementSummary = AnnouncementSummary(
    pending = announcements.count { !it.confirmedByMe },
    confirmed = announcements.count { it.confirmedByMe },
)

internal fun announcementSections(announcements: List<GroupAnnouncement>): List<AnnouncementSection> = listOfNotNull(
    announcements.filter { !it.confirmedByMe }.takeIf { it.isNotEmpty() }
        ?.let { AnnouncementSection("待确认", it.sortedByDescending(GroupAnnouncement::publishedAt)) },
    announcements.filter { it.confirmedByMe }.takeIf { it.isNotEmpty() }
        ?.let { AnnouncementSection("已确认", it.sortedByDescending(GroupAnnouncement::publishedAt)) },
)

internal fun announcementPreview(content: String, expanded: Boolean): String =
    if (expanded || content.length <= 120) content else content.take(120).trimEnd() + "…"

private fun formatAnnouncementTime(raw: String): String = runCatching {
    DateTimeFormatter.ofPattern("M月d日 HH:mm").format(Instant.parse(raw).atZone(ZoneId.systemDefault()))
}.getOrDefault(raw)
