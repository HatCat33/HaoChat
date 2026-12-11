package com.haochat.mobile.ui

import com.haochat.mobile.HomeSection
import com.haochat.mobile.model.AccountIdentity
import com.haochat.mobile.model.Session

internal data class HomeHeaderPresentation(
    val title: String,
    val subtitle: String,
    val avatarLabel: String,
)

internal fun homeHeaderPresentation(
    section: HomeSection,
    session: Session?,
    identity: AccountIdentity?,
    realtimeConnected: Boolean,
): HomeHeaderPresentation {
    if (section != HomeSection.MESSAGES) {
        val title = when (section) {
            HomeSection.WORKBENCH -> "工作台"
            HomeSection.DIRECTORY -> "通讯录"
            HomeSection.PROFILE -> "我的"
            HomeSection.MESSAGES -> "消息"
        }
        return HomeHeaderPresentation(
            title = title,
            subtitle = if (realtimeConnected) "实时在线" else "正在恢复连接",
            avatarLabel = title.take(1),
        )
    }

    val enterpriseName = identity?.tenantName?.trim().takeUnless(String?::isNullOrEmpty) ?: "企业消息"
    val displayName = identity?.displayName?.trim().takeUnless(String?::isNullOrEmpty)
        ?: session?.displayName?.trim().takeUnless(String?::isNullOrEmpty)
        ?: "当前用户"
    val connection = if (realtimeConnected) "实时在线" else "正在恢复连接"
    return HomeHeaderPresentation(
        title = enterpriseName,
        subtitle = "$displayName · $connection",
        avatarLabel = enterpriseName.take(1).ifBlank { "企" },
    )
}

internal fun homeTopBarActions(section: HomeSection): List<String> = buildList {
    add("NOTIFICATIONS")
    if (section == HomeSection.MESSAGES) {
        add("CREATE_GROUP")
    }
    add("MORE")
}
