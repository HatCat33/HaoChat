package com.haochat.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.haochat.mobile.HomeSection

internal data class PreviewListEntry(
    val title: String,
    val subtitle: String,
    val trailing: String = "",
    val badge: String? = null,
    val avatar: String = title,
)

internal data class PreviewAction(val label: String, val icon: ImageVector)

@Composable
internal fun PreviewTheme(dark: Boolean = false, content: @Composable () -> Unit) {
    HaoChatTheme(if (dark) ThemePreference.DARK else ThemePreference.LIGHT) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, content = content)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PreviewDetailPage(
    title: String,
    subtitle: String? = null,
    primaryAction: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        subtitle?.let {
                            Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = {}) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    if (primaryAction == null) {
                        IconButton(onClick = {}) { Icon(Icons.Default.MoreHoriz, contentDescription = "更多") }
                    } else {
                        Text(
                            primaryAction,
                            modifier = Modifier.padding(horizontal = 14.dp),
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
internal fun PreviewHomePage(
    title: String,
    selectedIndex: Int,
    content: @Composable ColumnScope.() -> Unit,
) {
    Scaffold(
        topBar = {
            Row(
                Modifier.fillMaxWidth().padding(start = 18.dp, end = 10.dp, top = 18.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                IconButton(onClick = {}) { Icon(Icons.Default.Search, "搜索") }
                FilledIconButton(onClick = {}) { Icon(Icons.Default.Add, "新建") }
            }
        },
        bottomBar = { PreviewBottomNavigation(selectedIndex) },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
private fun PreviewBottomNavigation(selectedIndex: Int) {
    val sections = HomeSection.entries
    FloatingHomeNavigation(
        selected = sections.getOrElse(selectedIndex) { HomeSection.MESSAGES },
        badges = emptyMap(),
        onSelect = {},
    )
}

@Composable
internal fun PreviewSearchField(placeholder: String = "搜索") {
    OutlinedTextField(
        value = "",
        onValueChange = {},
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text(placeholder) },
        leadingIcon = { Icon(Icons.Default.Search, null) },
        shape = RoundedCornerShape(14.dp),
        singleLine = true,
    )
}

@Composable
internal fun PreviewHero(eyebrow: String, title: String, subtitle: String, action: String? = null) {
    HaoChatHeroCard(eyebrow, title, subtitle) {
        action?.let { Button(onClick = {}, modifier = Modifier.padding(top = 5.dp)) { Text(it) } }
    }
}

@Composable
internal fun PreviewSection(title: String, action: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 17.sp)
            action?.let { Text(it, color = MaterialTheme.colorScheme.primary, fontSize = 13.sp) }
        }
        Card(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) { Column(content = content) }
    }
}

@Composable
internal fun PreviewList(entries: List<PreviewListEntry>) {
    entries.forEachIndexed { index, entry ->
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PreviewAvatar(entry.avatar)
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(entry.title, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(
                    entry.subtitle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(entry.trailing, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                entry.badge?.let { Badge(Modifier.padding(top = 4.dp)) { Text(it) } }
            }
        }
        if (index != entries.lastIndex) {
            Spacer(
                Modifier.padding(start = 70.dp).fillMaxWidth().height(1.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant),
            )
        }
    }
}

@Composable
internal fun PreviewAvatar(name: String, size: Int = 44) {
    val palette = listOf(0xFF3370FF, 0xFF7356BF, 0xFF23976C, 0xFFD26A45, 0xFF347E9D)
    val color = Color(palette[(name.hashCode() and Int.MAX_VALUE) % palette.size])
    Box(
        Modifier.size(size.dp).clip(RoundedCornerShape((size / 3).dp)).background(color),
        contentAlignment = Alignment.Center,
    ) {
        Text(name.trim().takeLast(2).ifEmpty { "?" }, color = Color.White, fontWeight = FontWeight.Bold)
    }
}

@Composable
internal fun PreviewActionGrid(actions: List<PreviewAction>, columns: Int = 4) {
    actions.chunked(columns).forEach { rowItems ->
        Row(Modifier.fillMaxWidth()) {
            rowItems.forEach { action ->
                Column(
                    Modifier.weight(1f).padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                        Icon(action.icon, null, Modifier.padding(11.dp).size(24.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                    Text(action.label, fontSize = 12.sp, maxLines = 1)
                }
            }
            repeat(columns - rowItems.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
internal fun PreviewMetric(label: String, value: String, supporting: String) {
    HaoChatMetricCard(label, value, supporting, Modifier.fillMaxWidth())
}

@Composable
internal fun PreviewSegment(vararg labels: String, selected: Int = 0) {
    HaoChatSegmentedControl(
        options = labels.mapIndexed { index, label -> HaoChatSegmentOption(index.toString(), label) },
        selectedKey = selected.toString(),
        onSelect = {},
    )
}

@Composable
internal fun PreviewTag(text: String, color: Color = MaterialTheme.colorScheme.primary) {
    Surface(shape = CircleShape, color = color.copy(alpha = 0.12f)) {
        Text(text, Modifier.padding(horizontal = 9.dp, vertical = 4.dp), color = color, fontSize = 11.sp)
    }
}

@Composable
internal fun PreviewPrimaryActions(primary: String, secondary: String? = null) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        secondary?.let { OutlinedButton(onClick = {}, modifier = Modifier.weight(1f)) { Text(it) } }
        Button(onClick = {}, modifier = Modifier.weight(1f)) { Text(primary) }
    }
}

@Composable
internal fun PreviewChatBubble(sender: String, message: String, time: String, mine: Boolean) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
        if (!mine) {
            Avatar(sender, size = 38)
            Spacer(Modifier.width(8.dp))
        }
        Column(
            modifier = Modifier.fillMaxWidth(0.78f),
            horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
        ) {
            if (!mine) Text(sender, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Surface(
                modifier = Modifier.padding(top = 3.dp),
                shape = chatBubbleShape(mine, continuation = false),
                color = if (mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
            ) {
                Text(
                    message,
                    Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
                    color = if (mine) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(time, fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
        }
    }
}

@Composable
internal fun PreviewInputBar() {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surface).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(Modifier.weight(1f), shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
            Text("输入消息…", Modifier.padding(12.dp), color = MaterialTheme.colorScheme.outline)
        }
        IconButton(onClick = {}) { Icon(Icons.Default.Add, "添加附件") }
    }
}

@Composable
internal fun PreviewKeyValue(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f))
        Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
    }
}
