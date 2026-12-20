package com.haochat.mobile.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import com.haochat.mobile.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.haochat.mobile.MainUiState
import com.haochat.mobile.MainViewModel
import com.haochat.mobile.model.GroupAnnouncement

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AnnouncementCenter(state: MainUiState, viewModel: MainViewModel) {
    var query by remember(state.session) { mutableStateOf("") }
    var filter by remember(state.session) { mutableStateOf("ALL") }
    val target = state.announcementTarget
    val allowed = remember(state.groups, state.announcements) {
        val groups = state.groups.map { it.id }.toSet()
        state.announcements.filter { it.groupId in groups }
    }
    val visible = remember(allowed, query, filter, target) {
        if (target == null) filterAnnouncements(allowed, query, filter)
        else allowed.filter { it.key == target }
    }
    val summary = remember(allowed) { announcementSummary(allowed) }
    val sections = remember(visible) { announcementSections(visible) }
    val back: () -> Unit = {
        when {
            target != null -> viewModel.announcementCenter.showAll()
            query.isNotEmpty() -> query = ""
            filter != "ALL" -> filter = "ALL"
            else -> viewModel.closeAnnouncements()
        }
    }
    BackHandler(onBack = back)
    Surface(Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                HaoChatDetailTopBar(if (target == null) "群公告" else "公告详情", back,
                    subtitle = "每个群展示最新一条") {
                        IconButton(viewModel::loadAnnouncements, enabled = !state.announcementLoading && state.announcementSending == null) { Icon(Icons.Default.Refresh, "刷新公告") }
                }
            },
        ) { padding ->
            Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(padding)) {
                if (state.announcementLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (target == null) Surface(color = MaterialTheme.colorScheme.surface) {
                    Column {
                        HaoChatSearchBar(
                            value = query,
                            onValueChange = { query = it.take(100) },
                            placeholder = "搜索群名、公告或发布人",
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            announcementFilters().forEach { (value, title) ->
                                val count = when (value) {
                                    "PENDING" -> summary.pending
                                    "CONFIRMED" -> summary.confirmed
                                    else -> allowed.size
                                }
                                FilterChip(filter == value, { filter = value }, label = { Text("$title $count") })
                            }
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (target != null) item {
                        TextButton(viewModel.announcementCenter::showAll) { Text("返回全部公告") }
                    }
                    state.announcementIssue?.let { issue ->
                        item { TextButton(viewModel::loadAnnouncements, enabled = state.announcementSending == null) {
                            Text("$issue · 重试")
                        } }
                    }
                    if (visible.isEmpty() && !state.announcementLoading && state.announcementIssue == null) item {
                        Text(when {
                            target != null -> "公告暂不可见，请返回列表刷新"
                            allowed.isEmpty() -> "暂无可见的群公告"
                            else -> "没有匹配的公告，请调整关键词或确认状态"
                        }, Modifier.padding(vertical = 20.dp))
                    }
                    sections.forEach { section ->
                        if (target == null) item(key = "announcement-section-${section.title}") {
                            Text("${section.title} · ${section.items.size}", fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                        }
                        items(section.items, key = { "${it.groupId.length}:${it.groupId}${it.id}" }) { announcement ->
                            AnnouncementCard(announcement, target != null, state.announcementSending == null,
                                state.announcementSending == announcement.key) {
                                viewModel.confirmAnnouncement(announcement)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnnouncementCard(
    announcement: GroupAnnouncement, detail: Boolean, enabled: Boolean, sending: Boolean, onConfirm: () -> Unit,
) {
    var expanded by remember(announcement.key, detail) { mutableStateOf(detail) }
    var overflow by remember(announcement.key) { mutableStateOf(false) }
    val preview = announcementPreview(announcement.content, expanded)
    HaoChatCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                    Icon(Icons.Default.Campaign, null, Modifier.padding(8.dp).size(20.dp),
                        tint = MaterialTheme.colorScheme.primary)
                }
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(announcement.groupName, fontWeight = FontWeight.SemiBold)
                    Text("${announcement.publishedByDisplayName} · ${EventTime.SHORT.display(announcement.publishedAt)}",
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.outline)
                }
                if (announcement.confirmedByMe) HaoChatStatusBadge("已确认")
            }
            Text(preview, maxLines = if (expanded) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis,
                onTextLayout = { if (!expanded) overflow = it.hasVisualOverflow })
            if (!detail && (announcement.content.length > 120 || overflow || expanded)) {
                TextButton({ expanded = !expanded }, contentPadding = PaddingValues(0.dp)) {
                    Text(if (expanded) "收起" else "展开阅读全文")
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("${announcement.confirmedCount} 人已确认", fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                if (!announcement.confirmedByMe) {
                    Button(onConfirm, enabled = enabled) { Text(if (sending) "确认中" else "确认收到") }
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
