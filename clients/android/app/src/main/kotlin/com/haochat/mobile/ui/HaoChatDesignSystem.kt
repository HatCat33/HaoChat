package com.haochat.mobile.ui

import androidx.compose.foundation.layout.widthIn

import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBarDefaults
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
    val sectionSpacing = 16.dp
    val cardRadius = 14.dp
    val controlRadius = 12.dp
    val floatingNavigationRadius = 28.dp
}

@Composable
internal fun HaoChatSearchBar(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        TextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
            placeholder = {
                Text(
                    placeholder,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            leadingIcon = { Icon(Icons.Default.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    trailing?.invoke()
                    if (value.isNotEmpty()) {
                        IconButton({ onValueChange("") }, enabled = enabled) {
                            Icon(Icons.Default.Close, "清除搜索", Modifier.size(18.dp))
                        }
                    }
                }
            },
            singleLine = true,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                disabledContainerColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
            ),
        )
    }
}

@Composable
internal fun HaoChatStatusBadge(
    text: String,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.primary,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = containerColor,
    ) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = contentColor,
            maxLines = 1,
        )
    }
}

@Composable
internal fun HaoChatCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    content: @Composable ColumnScope.() -> Unit,
) {
    val interaction = if (onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick)
    Surface(
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(HaoChatDimensions.cardRadius)).then(interaction),
        shape = RoundedCornerShape(HaoChatDimensions.cardRadius),
        color = containerColor,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
    ) {
        Column(content = content)
    }
}

internal enum class HaoChatStateTone { NEUTRAL, INFO, WARNING, ERROR, RESTRICTED }

internal data class HaoChatSegmentOption(val key: String, val label: String, val count: Int? = null)

internal data class HaoChatStatePresentation(
    val title: String,
    val supportingText: String,
    val tone: HaoChatStateTone = HaoChatStateTone.NEUTRAL,
    val actionLabel: String? = null,
)

internal fun statePanelContentDescription(presentation: HaoChatStatePresentation): String = buildString {
    append(presentation.title)
    append("，")
    append(presentation.supportingText)
    presentation.actionLabel?.let { append("，可操作：").append(it) }
}

@Composable
internal fun HaoChatPageHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    eyebrow: String? = null,
    action: (@Composable () -> Unit)? = null,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            if (!eyebrow.isNullOrBlank()) {
                Text(
                    eyebrow,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Text(title, style = MaterialTheme.typography.headlineSmall)
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    modifier = Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        action?.invoke()
    }
}

@Composable
internal fun HaoChatSegmentedControl(
    options: List<HaoChatSegmentOption>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(HaoChatDimensions.controlRadius))
            .background(MaterialTheme.colorScheme.surfaceVariant).padding(3.dp),
    ) {
        options.forEach { option ->
            val active = option.key == selectedKey
            Surface(
                modifier = Modifier.weight(1f).clickable(role = Role.Tab) { onSelect(option.key) }
                    .semantics {
                        selected = active
                        contentDescription = buildString {
                            append(option.label)
                            option.count?.let { append("，$it 项") }
                            if (active) append("，已选中")
                        }
                    },
                shape = RoundedCornerShape(10.dp),
                color = if (active) MaterialTheme.colorScheme.surface else Color.Transparent,
                tonalElevation = if (active) 1.dp else 0.dp,
            ) {
                Text(
                    buildString {
                        append(option.label)
                        option.count?.let { append(" ").append(it) }
                    },
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 9.dp),
                    fontSize = 12.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (active) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
internal fun HaoChatMetricCard(
    label: String,
    value: String,
    supportingText: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    emphasized: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val interaction = if (onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick)
    Card(
        modifier = modifier.then(interaction),
        shape = RoundedCornerShape(HaoChatDimensions.cardRadius),
        colors = CardDefaults.cardColors(
            containerColor = if (emphasized) MaterialTheme.colorScheme.secondaryContainer
            else MaterialTheme.colorScheme.surface,
        ),
    ) {
        Column(Modifier.padding(16.dp)) {
            if (icon != null) Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Text(label, modifier = Modifier.padding(top = if (icon == null) 0.dp else 8.dp),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, modifier = Modifier.padding(top = 2.dp), style = MaterialTheme.typography.titleLarge)
            Text(supportingText, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun HaoChatStatePanel(
    presentation: HaoChatStatePresentation,
    modifier: Modifier = Modifier,
    onAction: (() -> Unit)? = null,
) {
    val container = when (presentation.tone) {
        HaoChatStateTone.ERROR -> MaterialTheme.colorScheme.errorContainer
        HaoChatStateTone.WARNING -> MaterialTheme.colorScheme.tertiaryContainer
        HaoChatStateTone.INFO -> MaterialTheme.colorScheme.primaryContainer
        HaoChatStateTone.RESTRICTED -> MaterialTheme.colorScheme.secondaryContainer
        HaoChatStateTone.NEUTRAL -> MaterialTheme.colorScheme.surface
    }
    Card(
        modifier = modifier.fillMaxWidth().semantics {
            contentDescription = statePanelContentDescription(presentation)
        },
        colors = CardDefaults.cardColors(containerColor = container),
        shape = RoundedCornerShape(HaoChatDimensions.cardRadius),
    ) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (presentation.tone == HaoChatStateTone.RESTRICTED) Icons.Default.Lock else Icons.Default.Info,
                null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(presentation.title, fontWeight = FontWeight.SemiBold)
                Text(presentation.supportingText, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (onAction != null && presentation.actionLabel != null) {
                TextButton(onAction) { Text(presentation.actionLabel) }
            }
        }
    }
}

@Composable
internal fun HaoChatPermissionNotice(
    text: String,
    modifier: Modifier = Modifier,
    title: String = "权限说明",
) {
    HaoChatStatePanel(
        HaoChatStatePresentation(title, text, HaoChatStateTone.RESTRICTED),
        modifier,
    )
}

@Composable
internal fun currentContainerWidthDp(): Int {
    val containerWidthPx = LocalWindowInfo.current.containerSize.width
    return with(LocalDensity.current) { containerWidthPx.toDp().value.toInt() }
}

internal fun chatBubbleShape(mine: Boolean, continuation: Boolean): RoundedCornerShape {
    val leading = if (continuation) 14.dp else 4.dp
    return if (mine) RoundedCornerShape(14.dp, leading, 14.dp, 14.dp)
        else RoundedCornerShape(leading, 14.dp, 14.dp, 14.dp)
}

internal data class HomeNavigationDestination(
    val section: HomeSection,
    val label: String,
    val icon: ImageVector,
)

internal val homeNavigationDestinations = listOf(
    HomeNavigationDestination(HomeSection.MESSAGES, "消息", Icons.Default.ChatBubbleOutline),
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
internal fun EmptyState(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Default.Forum, null, Modifier.size(52.dp), tint = MaterialTheme.colorScheme.outline)
        Text(title, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 14.dp))
        Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (actionLabel != null && onAction != null) {
            TextButton(onAction, modifier = Modifier.padding(top = 8.dp)) { Text(actionLabel) }
        }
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
    Column(modifier) {
        CenterAlignedTopAppBar(
            colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface,
            ),
            title = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(title, fontWeight = FontWeight.Bold, fontSize = 17.sp)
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
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
    }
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

internal fun navigationAnnouncement(
    destination: HomeNavigationDestination, active: Boolean, count: Long,
): String = buildString {
    append(destination.label)
    if (count > 0) append(if (destination.section == HomeSection.MESSAGES) "，$count 条未读" else "，$count 项待处理")
    if (active && destination.section == HomeSection.MESSAGES) append("，再次点按定位下一条未读，无未读时回到顶部")
    else if (active) append("，再次点按回到顶部")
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
            .padding(horizontal = if (currentContainerWidthDp() < 360) 6.dp else 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(HaoChatDimensions.floatingNavigationRadius),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .75f)),
        shadowElevation = 9.dp,
    ) {
        Row(
            Modifier.fillMaxWidth().selectableGroup().padding(horizontal = 5.dp, vertical = 5.dp),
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
    val highlight = animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        label = "navigationBackground",
    )
    Column(
        modifier = Modifier
            .weight(1f)
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(highlight.value)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics {
                this.selected = selected
                role = Role.Tab
                contentDescription = navigationAnnouncement(destination, selected, badge?.count ?: 0)
            }
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        BadgedBox(badge = {
            badge?.label?.let {
                Badge(modifier = Modifier.widthIn(max = 36.dp)) {
                    Text(it, fontSize = 10.sp, maxLines = 1, softWrap = false,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
        }) {
            val icon = if (selected && destination.section == HomeSection.MESSAGES) Icons.Default.ChatBubble
                else destination.icon
            Icon(icon, null, modifier = Modifier.padding(top = 3.dp).size(23.dp),
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            destination.label,
            modifier = Modifier.padding(top = 1.dp),
            fontSize = 11.sp, lineHeight = 15.sp, maxLines = 1, softWrap = false,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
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
    NavigationRail(modifier = modifier.verticalScroll(rememberScrollState())) {
        Spacer(Modifier.weight(1f))
        homeNavigationDestinations.forEach { destination ->
            NavigationRailItem(
                selected = destination.section == selected,
                modifier = Modifier.semantics {
                    contentDescription = navigationAnnouncement(
                        destination, destination.section == selected, badges[destination.section]?.count ?: 0,
                    )
                },
                onClick = { onSelect(destination.section) },
                icon = {
                    BadgedBox(badge = {
                        badges[destination.section]?.label?.let { Badge { Text(it, fontSize = 8.sp) } }
                    }) { Icon(destination.icon, null) }
                },
                label = { Text(destination.label) },
            )
        }
        Spacer(Modifier.weight(1f))
    }
}
