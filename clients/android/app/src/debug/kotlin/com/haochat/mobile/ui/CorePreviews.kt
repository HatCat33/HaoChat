package com.haochat.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.haochat.mobile.ConversationFilter

private fun previewInbox(): List<ConversationListItem> {
    val now = java.time.Instant.now()
    return listOf(
        ConversationListItem("g1", "产品研发群", "林晓：交互稿已更新，请大家确认", now.toString(), 12, 6, true, false, true),
        ConversationListItem("u1", "陈曦", "收到，下午评审时一起看", now.minusSeconds(600).toString(), 8, 2, true, false, false),
        ConversationListItem("g2", "HaoChat 项目组", "[文件] 移动端验收清单.xlsx", now.minusSeconds(86400).toString(), 3, 0, false, false, true),
        ConversationListItem("g3", "行政通知", "本周五消防演练安排", now.minusSeconds(98000).toString(), 2, 1, false, true, true),
    )
}

@Preview(name = "04 消息首页", group = "核心", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun ConversationPreview() {
    PreviewTheme {
        ConversationContent()
    }
}

@Preview(name = "24 消息首页·暗色", group = "暗色", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun ConversationDarkPreview() {
    PreviewTheme(dark = true) {
        ConversationContent()
    }
}

@Composable
private fun ConversationContent() {
    val entries = previewInbox()
    PreviewHomePage(title = "消息", selectedIndex = 0) {
        PreviewSearchField("搜索会话或最近消息")
        ConversationFilterBar(ConversationFilter.ALL, mapOf(ConversationFilter.ALL to 4, ConversationFilter.UNREAD to 3,
            ConversationFilter.GROUP to 3, ConversationFilter.DIRECT to 1, ConversationFilter.PINNED to 2)) {}
        entries.forEachIndexed { index, entry ->
            if (index == 0) ConversationSectionLabel("置顶会话", 2)
            if (index == 2) ConversationSectionLabel("其他会话", 2)
            ConversationRow(entry, {}, {})
        }
    }
}

@Preview(name = "05 单聊", group = "核心", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun DirectChatPreview() {
    PreviewTheme {
        PreviewDetailPage(title = "陈曦", subtitle = "在线") {
            Text("今天 09:30", Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center, fontSize = 11.sp)
            PreviewChatBubble("陈曦", "移动端的新导航我看过了，信息层级清楚很多。", "09:31", mine = false)
            PreviewChatBubble("我", "好的，我再把暗色主题和小屏适配一起补齐。", "09:35", mine = true)
            PreviewChatBubble("陈曦", "辛苦了，完成后把验收截图发到项目群。", "09:42", mine = false)
            Box(Modifier.weight(1f, fill = true))
            PreviewInputBar()
        }
    }
}

@Preview(name = "06 群聊", group = "核心", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun GroupChatPreview() {
    PreviewTheme {
        GroupChatContent()
    }
}

@Preview(name = "25 群聊·暗色", group = "暗色", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun GroupChatDarkPreview() {
    PreviewTheme(dark = true) {
        GroupChatContent()
    }
}

@Composable
private fun GroupChatContent() {
    PreviewDetailPage(title = "产品研发群 (18)", subtitle = "全员群") {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
        ) {
            Text(
                "公告：今天 15:00 进行版本评审，请提前更新验收清单。",
                Modifier.padding(12.dp),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                fontSize = 12.sp,
            )
        }
        PreviewChatBubble("林晓", "交互稿已更新，主要调整了群协作入口。", "10:18", mine = false)
        PreviewChatBubble("周航", "我补充了权限边界说明，大家可以一起看。", "10:21", mine = false)
        PreviewChatBubble("我", "收到，我会同步调整 Android 页面。", "10:28", mine = true)
        PreviewInputBar()
    }
}

@Preview(name = "07 工作台", group = "核心", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun WorkbenchPreview() {
    PreviewTheme {
        PreviewHomePage(title = "工作台", selectedIndex = 1) {
            PreviewHero("今日概览", "上午好，管理员", "2 项审批待处理，1 条公告待确认。", "查看待办")
            PreviewSection("常用应用", action = "管理") {
                PreviewActionGrid(
                    listOf(
                        PreviewAction("审批", Icons.Default.TaskAlt),
                        PreviewAction("考勤", Icons.Default.CalendarMonth),
                        PreviewAction("文件", Icons.Default.Cloud),
                        PreviewAction("公告", Icons.Default.Campaign),
                        PreviewAction("通知", Icons.Default.Notifications),
                        PreviewAction("业务空间", Icons.Default.Description),
                        PreviewAction("设备安全", Icons.Default.VerifiedUser),
                        PreviewAction("全部", Icons.Default.Groups),
                    ),
                )
            }
            PreviewSection("我的待办") {
                PreviewList(
                    listOf(
                        PreviewListEntry("采购申请待审批", "申请人：王一 · ¥3,680", "今天"),
                        PreviewListEntry("研发群公告待确认", "移动端上线检查事项", "昨天"),
                    ),
                )
            }
        }
    }
}

@Preview(name = "08 通讯录", group = "核心", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun DirectoryPreview() {
    PreviewTheme {
        PreviewHomePage(title = "通讯录", selectedIndex = 2) {
            PreviewSearchField("搜索姓名、部门或手机号")
            PreviewSection("快捷入口") {
                PreviewActionGrid(
                    listOf(
                        PreviewAction("组织架构", Icons.Default.Groups),
                        PreviewAction("新的联系人", Icons.Default.Badge),
                        PreviewAction("外部联系人", Icons.Default.VerifiedUser),
                        PreviewAction("群聊", Icons.Default.Groups),
                    ),
                )
            }
            PreviewSection("常用联系人") {
                PreviewList(
                    listOf(
                        PreviewListEntry("陈曦", "产品中心 · 产品经理", avatar = "陈曦"),
                        PreviewListEntry("林晓", "设计中心 · UI 设计师", avatar = "林晓"),
                        PreviewListEntry("周航", "研发中心 · 后端工程师", avatar = "周航"),
                    ),
                )
            }
        }
    }
}

@Preview(name = "09 成员资料", group = "核心", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun MemberProfilePreview() {
    PreviewTheme {
        PreviewDetailPage(title = "成员资料") {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                PreviewAvatar("陈曦", 72)
                Text("陈曦", Modifier.padding(top = 12.dp), fontWeight = FontWeight.Bold, fontSize = 21.sp)
                Text("产品中心 · 产品经理", color = MaterialTheme.colorScheme.onSurfaceVariant)
                PreviewTag("企业认证成员")
            }
            PreviewPrimaryActions(primary = "发消息", secondary = "语音通话")
            PreviewSection("联系信息") {
                PreviewKeyValue("工作邮箱", "chenxi@example.com")
                PreviewKeyValue("手机号码", "138 **** 8821")
                PreviewKeyValue("办公地点", "上海 · 8F")
            }
            PreviewSection("企业信息") {
                PreviewKeyValue("直属主管", "苏晴")
                PreviewKeyValue("员工编号", "HC-00128")
            }
        }
    }
}

@Preview(name = "10 我的", group = "核心", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun ProfilePreview() {
    PreviewTheme {
        PreviewHomePage(title = "我的", selectedIndex = 3) {
            Surface(
                Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    PreviewAvatar("管理员", 64)
                    Column(Modifier.padding(start = 14.dp).weight(1f)) {
                        Text("管理员", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        Text("HaoChat 演示企业", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("admin-x", color = MaterialTheme.colorScheme.outline, fontSize = 12.sp)
                    }
                    PreviewTag("在线", Color(0xFF1C9B66))
                }
            }
            PreviewSection("账号与安全") {
                PreviewList(
                    listOf(
                        PreviewListEntry("设备安全", "管理登录设备与会话", avatar = "安全"),
                        PreviewListEntry("隐私设置", "屏幕保护、水印与消息权限", avatar = "隐私"),
                    ),
                )
            }
            PreviewSection("通用") {
                PreviewList(
                    listOf(
                        PreviewListEntry("通知设置", "消息与协作提醒", avatar = "通知"),
                        PreviewListEntry("外观", "跟随系统 · 浅色 · 深色", avatar = "外观"),
                        PreviewListEntry("设置", "存储、帮助与关于", avatar = "设置"),
                    ),
                )
            }
        }
    }
}
