package com.haochat.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.haochat.mobile.HomeSection
import com.haochat.mobile.model.ApprovalTask
import com.haochat.mobile.model.Conversation
import com.haochat.mobile.model.GroupAnnouncement
import com.haochat.mobile.model.GroupConversation
import androidx.compose.material.icons.automirrored.filled.ArrowBack

internal object HaoChatDimensions {
    val pagePadding = 16.dp
    val sectionSpacing = 14.dp
    val cardRadius = 20.dp
    val controlRadius = 14.dp
    val floatingNavigationRadius = 26.dp
}

@Composable
internal fun currentContainerWidthDp(): Int {
    val containerWidthPx = LocalWindowInfo.current.containerSize.width
    return with(LocalDensity.current) { containerWidthPx.toDp().value.toInt() }
}

internal data class HomeNavigationDestination(
    val section: HomeSection,
    val label: String,
    val icon: ImageVector,
)

internal val homeNavigationDestinations = listOf(
    HomeNavigationDestination(HomeSection.MESSAGES, "消息", Icons.Default.ChatBubble),
    HomeNavigationDestination(HomeSection.WORKBENCH, "工作台", Icons.Default.GridView),
    HomeNavigationDestination(HomeSection.DIRECTORY, "通讯录", Icons.Default.Contacts),
    HomeNavigationDestination(HomeSection.PROFILE, "我的", Icons.Default.AccountCircle),
)

internal data class HomeNavigationBadgeState(val count: Long, val label: String?)

internal fun homeNavigationBadges(
    conversations: List<Conversation>,
    groups: List<GroupConversation>,
    approvalTasks: List<ApprovalTask>,
    announcements: List<GroupAnnouncement>,
): Map<HomeSection, HomeNavigationBadgeState> {
    val unread = conversations.sumOf { it.unreadCount.coerceAtLeast(0).toLong() } +
        groups.sumOf { it.unreadCount.coerceAtLeast(0).toLong() }
    val pendingWork = approvalTasks.count { it.status == "PENDING" }.toLong() +
        announcements.count { !it.confirmedByMe }.toLong()
    return mapOf(
        HomeSection.MESSAGES to HomeNavigationBadgeState(unread, navigationBadgeLabel(unread)),
        HomeSection.WORKBENCH to HomeNavigationBadgeState(pendingWork, navigationBadgeLabel(pendingWork)),
        HomeSection.DIRECTORY to HomeNavigationBadgeState(0, null),
        HomeSection.PROFILE to HomeNavigationBadgeState(0, null),
    )
}

internal fun navigationBadgeLabel(count: Long): String? = when {
    count <= 0 -> null
    count > 99 -> "99+"
    else -> count.toString()
}

@Composable
internal fun HaoChatStatusDot(connected: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(7.dp)
            .clip(CircleShape)
            .background(if (connected) Color(0xFF24A56A) else Color(0xFFE49A34)),
    )
}

internal fun avatarInitials(name: String): String {
    val normalized = name.trim().replace(Regex("\\s+"), " ")
    if (normalized.isEmpty()) return "?"
    val words = normalized.split(' ')
    val latinOnly = normalized.all { it.isWhitespace() || it.code < 128 && it.isLetterOrDigit() }
    if (latinOnly && words.size > 1 && words.all { it.firstOrNull()?.isLetterOrDigit() == true }) {
        return words.take(2).mapNotNull { it.firstOrNull() }.joinToString("").uppercase()
    }
    return if (latinOnly) normalized.filter(Char::isLetterOrDigit).take(2).uppercase().ifEmpty { "?" }
    else normalized.filterNot(Char::isWhitespace).takeLast(2).ifEmpty { "?" }
}

internal fun avatarPaletteIndex(name: String, paletteSize: Int = avatarPalette.size): Int {
    if (paletteSize <= 0) return 0
    val hash = name.trim().fold(17) { result, char -> result * 31 + char.code }
    return (hash and Int.MAX_VALUE) % paletteSize
}

private data class AvatarPalette(val background: Color, val foreground: Color)

private val avatarPalette = listOf(
    AvatarPalette(Color(0xFF315D8A), Color.White),
    AvatarPalette(Color(0xFF5C4D91), Color.White),
    AvatarPalette(Color(0xFF2F6B55), Color.White),
    AvatarPalette(Color(0xFF8A4F61), Color.White),
    AvatarPalette(Color(0xFF765328), Color.White),
    AvatarPalette(Color(0xFF396A78), Color.White),
)

@Composable
internal fun Avatar(name: String, icon: ImageVector? = null, size: Int = 46) {
    val palette = avatarPalette[avatarPaletteIndex(name)]
    Box(
        Modifier
            .size(size.dp)
            .clip(RoundedCornerShape((size / 3).dp))
            .background(palette.background),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) Icon(icon, null, tint = palette.foreground)
        else Text(
            avatarInitials(name),
            fontWeight = FontWeight.Bold,
            color = palette.foreground,
            fontSize = if (size <= 40) 11.sp else 13.sp,
        )
    }
}

@Composable
internal fun EmptyState(title: String, subtitle: String, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Default.Forum, null, Modifier.size(52.dp), tint = MaterialTheme.colorScheme.outline)
        Text(title, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 14.dp))
        Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HaoChatDetailTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    CenterAlignedTopAppBar(
        modifier = modifier,
        title = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(title, fontWeight = FontWeight.Bold)
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        subtitle,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        navigationIcon = {
            IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
        },
        actions = actions,
    )
}

@Composable
internal fun HaoChatSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    action: (@Composable () -> Unit)? = null,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    modifier = Modifier.padding(top = 3.dp),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        action?.invoke()
    }
}

@Composable
internal fun ProfileValue(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(label, modifier = Modifier.width(92.dp), fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, modifier = Modifier.weight(1f), fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun HaoChatHeroCard(
    eyebrow: String,
    title: String,
    supportingText: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    onClick: (() -> Unit)? = null,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val interaction = if (onClick == null) Modifier else Modifier.clickable(
        role = Role.Button,
        onClick = onClick,
    )
    Card(
        modifier = modifier.fillMaxWidth().then(interaction),
        shape = RoundedCornerShape(HaoChatDimensions.cardRadius),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(eyebrow, fontSize = 11.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text(
                    title,
                    modifier = Modifier.padding(top = 4.dp),
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    supportingText,
                    modifier = Modifier.padding(top = 6.dp),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                content?.invoke(this)
            }
            if (icon != null) {
                Spacer(Modifier.width(12.dp))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                ) {
                    Icon(
                        icon,
                        null,
                        modifier = Modifier.padding(12.dp).size(24.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
internal fun FloatingHomeNavigation(
    selected: HomeSection,
    badges: Map<HomeSection, HomeNavigationBadgeState>,
    onSelect: (HomeSection) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 7.dp),
        shape = RoundedCornerShape(HaoChatDimensions.floatingNavigationRadius),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 5.dp,
        shadowElevation = 10.dp,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 7.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceAround,
        ) {
            homeNavigationDestinations.forEach { destination ->
                FloatingHomeNavigationItem(
                    destination = destination,
                    selected = destination.section == selected,
                    badge = badges[destination.section],
                    onClick = { onSelect(destination.section) },
                )
            }
        }
    }
}

@Composable
private fun RowScope.FloatingHomeNavigationItem(
    destination: HomeNavigationDestination,
    selected: Boolean,
    badge: HomeNavigationBadgeState?,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(18.dp))
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics {
                this.selected = selected
                role = Role.Tab
                contentDescription = buildString {
                    append(destination.label)
                    if (selected) append("，已选中")
                    badge?.count?.takeIf { it > 0 }?.let { append("，$it 项待处理") }
                }
            }
            .padding(vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        ) {
            BadgedBox(badge = {
                badge?.label?.let { Badge { Text(it, fontSize = 8.sp) } }
            }) {
                Icon(
                    destination.icon,
                    null,
                    modifier = Modifier.padding(horizontal = 17.dp, vertical = 4.dp).size(21.dp),
                    tint = if (selected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            destination.label,
            modifier = Modifier.padding(top = 1.dp),
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun HaoChatHomeNavigationRail(
    selected: HomeSection,
    badges: Map<HomeSection, HomeNavigationBadgeState>,
    onSelect: (HomeSection) -> Unit,
    modifier: Modifier = Modifier,
) {
    NavigationRail(modifier = modifier) {
        Spacer(Modifier.weight(1f))
        homeNavigationDestinations.forEach { destination ->
            NavigationRailItem(
                selected = destination.section == selected,
                onClick = { onSelect(destination.section) },
                icon = {
                    BadgedBox(badge = {
                        badges[destination.section]?.label?.let { Badge { Text(it, fontSize = 8.sp) } }
                    }) { Icon(destination.icon, destination.label) }
                },
                label = { Text(destination.label) },
            )
        }
        Spacer(Modifier.weight(1f))
    }
}
