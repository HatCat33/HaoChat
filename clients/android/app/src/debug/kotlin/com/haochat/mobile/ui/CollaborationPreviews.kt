package com.haochat.mobile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import com.haochat.mobile.model.DocumentFolder
import com.haochat.mobile.model.DocumentTemplate
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Preview(name = "11 通知中心", group = "协作", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun NotificationCenterPreview() {
    PreviewTheme {
        PreviewDetailPage(title = "通知中心", primaryAction = "全部已读") {
            PreviewSegment("全部", "未读", "系统")
            PreviewSection("今天") {
                PreviewList(
                    listOf(
                        PreviewListEntry("审批结果通知", "你的外出申请已通过", "10:20", "1", "审批"),
                        PreviewListEntry("群公告提醒", "产品研发群发布了新公告", "09:40", "1", "公告"),
                        PreviewListEntry("安全提醒", "账号在新设备登录", "08:15", avatar = "安全"),
                    ),
                )
            }
            PreviewSection("更早") {
                PreviewList(
                    listOf(
                        PreviewListEntry("文件更新", "移动端验收清单已有新版本", "昨天", avatar = "文件"),
                        PreviewListEntry("考勤提醒", "请补充昨日外勤说明", "周一", avatar = "考勤"),
                    ),
                )
            }
        }
    }
}

@Preview(name = "26 文档中心", group = "协作", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun DocumentCenterPreview() {
    PreviewTheme {
        DocumentCenterScreen(
            view = DocumentCenterView.SEARCH,
            items = listOf(DocumentCenterItemUi(
                "doc-1", "信息安全管理制度", "HAOCHAT_RICH_TEXT", 3, "INTERNAL", "PERSONAL",
                favorite = true, deleted = false, canPreview = true, canEdit = true,
                canDownload = false, canRestore = false,
            )),
            catalog = com.haochat.mobile.document.DocumentCatalog(
                folders = listOf(DocumentFolder("folder-1", null, "PERSONAL", null, "制度", "ACTIVE")),
                templates = listOf(DocumentTemplate("template-1", "周报", "HAOCHAT_RICH_TEXT",
                    mapOf("blocks" to listOf("本周完成")), true))),
            canCreateTemplate = true, writing = false, onRetryResources = {}, onRetryList = {},
            selectedScopeId = null, selectedFolderId = null, query = "安全制度",
            loading = false, resourcesLoading = false, error = null, notice = "搜索结果已按权限裁剪",
            onViewChange = {}, onScopeChange = {}, onFolderChange = {}, onQueryChange = {}, onOpen = {},
            onCreate = { _, _, _ -> }, onCreateFolder = {}, onCreateTemplate = { _, _ -> },
            onAction = { _, _ -> }, onBack = {},
        )
    }
}

@Preview(name = "12 审批中心", group = "协作", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun ApprovalCenterPreview() {
    PreviewTheme {
        PreviewDetailPage(title = "审批") {
            PreviewHero("待处理", "2 项审批等待你处理", "高风险操作需核验申请范围和审批链。")
            PreviewActionGrid(
                listOf(
                    PreviewAction("请假", Icons.Default.EventAvailable),
                    PreviewAction("外出", Icons.Default.Schedule),
                    PreviewAction("报销", Icons.Default.Description),
                    PreviewAction("更多", Icons.Default.TaskAlt),
                ),
            )
            PreviewSegment("待审批 2", "已处理", "我发起的")
            PreviewSection("待审批") {
                PreviewList(
                    listOf(
                        PreviewListEntry("采购申请 · 显示器", "王一 · ¥3,680 · 研发中心", "剩余 4h", avatar = "采购"),
                        PreviewListEntry("文件外发申请", "林晓 · 交互设计稿.pdf", "剩余 1d", avatar = "外发"),
                    ),
                )
            }
        }
    }
}

@Preview(name = "13 考勤中心", group = "协作", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun AttendanceCenterPreview() {
    PreviewTheme {
        PreviewDetailPage(title = "考勤") {
            PreviewHero("12 月 13 日 · 星期日", "08:56 已签到", "当前位于上海办公室，工作时长 3 小时 24 分。", "下班打卡")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) {
                    PreviewMetric("本月出勤", "9 天", "正常 8 · 异常 1")
                }
                Column(Modifier.weight(1f)) {
                    PreviewMetric("本月工时", "71.5h", "平均 7.9h / 天")
                }
            }
            PreviewSection("今日记录") {
                PreviewList(
                    listOf(
                        PreviewListEntry("上班打卡", "上海办公室 · Wi-Fi", "08:56", avatar = "上班"),
                        PreviewListEntry("下班打卡", "尚未打卡", "--:--", avatar = "下班"),
                    ),
                )
            }
            PreviewSection("考勤工具") {
                PreviewActionGrid(
                    listOf(
                        PreviewAction("月度统计", Icons.Default.AccessTime),
                        PreviewAction("补卡申请", Icons.Default.CheckCircle),
                        PreviewAction("外勤打卡", Icons.Default.EventAvailable),
                        PreviewAction("考勤规则", Icons.Default.Schedule),
                    ),
                )
            }
        }
    }
}

@Preview(name = "14 安全文件", group = "协作", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun FileLibraryPreview() {
    PreviewTheme {
        PreviewDetailPage(title = "安全文件", primaryAction = "上传") {
            PreviewSearchField("搜索文件、文件夹或创建者")
            PreviewHero("企业文件空间", "已使用 1.2 GB / 10 GB", "文件访问遵循查看、下载、分享和外发权限。")
            PreviewSection("快捷访问") {
                PreviewActionGrid(
                    listOf(
                        PreviewAction("最近", Icons.Default.AccessTime),
                        PreviewAction("收藏", Icons.Default.CheckCircle),
                        PreviewAction("共享给我", Icons.Default.CloudDownload),
                        PreviewAction("离线", Icons.Default.AttachFile),
                    ),
                )
            }
            PreviewSegment("全部文件", "我创建的", "群文件")
            PreviewSection("文件") {
                PreviewList(
                    listOf(
                        PreviewListEntry("移动端项目", "文件夹 · 12 项", "刚刚", avatar = "目录"),
                        PreviewListEntry("版本验收清单.xlsx", "2.4 MB · 周航更新", "10:12", avatar = "表格"),
                        PreviewListEntry("移动端交互稿.pdf", "8.7 MB · 林晓更新", "昨天", avatar = "PDF"),
                    ),
                )
            }
        }
    }
}

@Preview(name = "15 企业公告", group = "协作", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun AnnouncementCenterPreview() {
    PreviewTheme {
        PreviewDetailPage(title = "企业公告", primaryAction = "发布") {
            PreviewHero("置顶公告", "移动端上线前检查事项", "请所有项目成员于今天 17:00 前完成确认。", "查看并确认")
            PreviewSegment("全部", "未确认 1", "我发布的")
            PreviewSection("最新公告") {
                PreviewList(
                    listOf(
                        PreviewListEntry("本周五消防演练安排", "行政中心 · 全员可见", "今天", "未读", "演练"),
                        PreviewListEntry("研发环境安全规范更新", "信息安全部 · 研发中心", "昨天", avatar = "安全"),
                        PreviewListEntry("十二月员工活动报名", "企业文化组 · 全员可见", "12-10", avatar = "活动"),
                    ),
                )
            }
        }
    }
}

@Preview(name = "16 企业信息查找", group = "协作", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun MessageDiscoveryPreview() {
    PreviewTheme {
        PreviewDetailPage(title = "企业信息查找") {
            PreviewSearchField("搜索消息、文件、成员与群聊")
            PreviewActionGrid(
                listOf(
                    PreviewAction("消息", Icons.Default.Notifications),
                    PreviewAction("文件", Icons.Default.Folder),
                    PreviewAction("联系人", Icons.Default.PersonSearch),
                    PreviewAction("公告", Icons.Default.Campaign),
                ),
            )
            PreviewSegment("综合", "消息", "文件", selected = 0)
            PreviewSection("最近搜索", action = "清空") {
                PreviewList(
                    listOf(
                        PreviewListEntry("移动端验收", "消息 · 文件 · 公告", "刚刚", avatar = "搜索"),
                        PreviewListEntry("陈曦", "产品中心 · 产品经理", "昨天", avatar = "陈曦"),
                    ),
                )
            }
            Text("建议搜索", fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PreviewTag("群公告")
                PreviewTag("审批记录")
                PreviewTag("安全文件", Color(0xFF7A55C5))
            }
        }
    }
}
