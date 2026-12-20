package com.haochat.mobile.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.haochat.mobile.ConversationFilter
import com.haochat.mobile.HomeSection

@Preview(name = "消息 · 大字号", widthDp = 320, fontScale = 1.35f)
@Preview(name = "消息 · 夜间", widthDp = 412, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun LiveInboxPreview() {
    val partner = ConversationListItem(
        "p", "合作方项目协调人", "草稿：周五前确认交付时间", "2026-12-19T03:00:00Z",
        150, 120, true, false, false, memberType = "EXTERNAL", blocked = true,
    )
    val group = partner.copy(id = "g", title = "研发小组", preview = "已同步进度", pinned = false,
        muted = true, group = true, blocked = false)
    val items = listOf(partner, group)
    HaoChatTheme {
        Column {
            ConversationFilterBar(ConversationFilter.ALL, ConversationFilter.entries.associateWith { filter ->
                items.count { it.belongsTo(filter) }
            }) {}
            items.forEach { ConversationRow(it, {}, {}) }
            FloatingHomeNavigation(HomeSection.MESSAGES, mapOf(
                HomeSection.MESSAGES to HomeNavigationBadgeState(240, "99+"),
                HomeSection.WORKBENCH to HomeNavigationBadgeState(5, "5"),
            ), {})
        }
    }
}
