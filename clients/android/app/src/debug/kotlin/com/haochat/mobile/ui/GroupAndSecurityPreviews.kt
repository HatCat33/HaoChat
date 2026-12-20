package com.haochat.mobile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.filled.AddBusiness
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.HowToVote
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Preview(name = "17 群聊详情", group = "群协作", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun GroupCenterPreview() {
    PreviewTheme {
        PreviewDetailPage(title = "群聊详情") {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                PreviewAvatar("产品研发群", 72)
                Text("产品研发群", Modifier.padding(top = 10.dp), fontWeight = FontWeight.Bold, fontSize = 20.sp)
                Text("18 位成员 · 内部群", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            PreviewActionGrid(
                listOf(
                    PreviewAction("群成员", Icons.Default.Groups),
                    PreviewAction("群文件", Icons.Default.CollectionsBookmark),
                    PreviewAction("群公告", Icons.AutoMirrored.Filled.Assignment),
                    PreviewAction("群协作", Icons.Default.TaskAlt),
                ),
            )
            PreviewSection("群成员", action = "查看全部") {
                PreviewList(
                    listOf(
                        PreviewListEntry("管理员", "群主", avatar = "管理员"),
                        PreviewListEntry("陈曦", "产品经理", avatar = "陈曦"),
                        PreviewListEntry("林晓", "UI 设计师", avatar = "林晓"),
                    ),
                )
            }
            PreviewSection("群设置") {
                PreviewKeyValue("消息免打扰", "关闭")
                PreviewKeyValue("置顶聊天", "已开启")
                PreviewKeyValue("群聊水印", "企业统一策略")
            }
        }
    }
}

@Preview(name = "18 新建群聊", group = "群协作", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun CreateGroupPreview() {
    PreviewTheme {
        PreviewDetailPage(title = "新建群聊", primaryAction = "完成") {
            PreviewSearchField("搜索并选择联系人")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PreviewTag("陈曦 ×")
                PreviewTag("林晓 ×", Color(0xFF7A55C5))
                PreviewTag("周航 ×", Color(0xFF1A9264))
            }
            PreviewSection("组织架构") {
                PreviewList(
                    listOf(
                        PreviewListEntry("产品中心", "12 人", avatar = "产品"),
                        PreviewListEntry("研发中心", "36 人", avatar = "研发"),
                        PreviewListEntry("设计中心", "8 人", avatar = "设计"),
                    ),
                )
            }
            PreviewSection("最近联系人") {
                PreviewList(
                    listOf(
                        PreviewListEntry("王一", "研发中心 · Android", avatar = "王一"),
                        PreviewListEntry("苏晴", "产品中心 · 负责人", avatar = "苏晴"),
                    ),
                )
            }
            PreviewPrimaryActions(primary = "创建群聊（已选 3 人）")
        }
    }
}

@Preview(name = "19 设备安全", group = "安全", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun DeviceSecurityPreview() {
    PreviewTheme {
        PreviewDetailPage(title = "设备安全") {
            PreviewHero("安全状态良好", "账号受到保护", "最近 30 天未发现异常登录或高风险操作。")
            PreviewSection("当前设备") {
                PreviewList(
                    listOf(
                        PreviewListEntry("Pixel 8 Pro", "Android 16 · 上海 · 当前设备", "在线", avatar = "手机"),
                    ),
                )
            }
            PreviewSection("其他设备") {
                PreviewList(
                    listOf(
                        PreviewListEntry("Chrome on Windows", "Windows 11 · 上海", "2 小时前", avatar = "网页"),
                        PreviewListEntry("Android 模拟器", "Android 15 · 本地开发环境", "昨天", avatar = "模拟"),
                    ),
                )
            }
            PreviewSection("安全设置") {
                PreviewKeyValue("登录保护", "已开启")
                PreviewKeyValue("敏感操作验证", "验证码")
                PreviewKeyValue("屏幕隐私保护", "已开启")
            }
        }
    }
}

@Preview(name = "20 业务空间", group = "群协作", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun BusinessSpacePreview() {
    PreviewTheme {
        PreviewDetailPage(title = "业务空间", primaryAction = "新建") {
            PreviewHero("跨团队协作", "3 个活跃业务空间", "成员、资料和协作工具按业务范围隔离。")
            PreviewSegment("我参与的", "我管理的", "已归档")
            PreviewSection("活跃空间") {
                PreviewList(
                    listOf(
                        PreviewListEntry("移动端重构", "18 位成员 · 24 项任务", "更新于刚刚", "6", "移动端"),
                        PreviewListEntry("客户成功计划", "12 位成员 · 外部协作关闭", "更新于昨天", avatar = "客户"),
                        PreviewListEntry("安全治理 Q4", "8 位成员 · 9 项风险", "更新于周一", "2", "安全"),
                    ),
                )
            }
            PreviewSection("空间能力") {
                PreviewActionGrid(
                    listOf(
                        PreviewAction("成员", Icons.Default.Groups),
                        PreviewAction("任务", Icons.Default.TaskAlt),
                        PreviewAction("资料", Icons.Default.CollectionsBookmark),
                        PreviewAction("权限", Icons.Default.Security),
                    ),
                )
            }
        }
    }
}

@Preview(name = "21 群投票", group = "群协作", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun GroupPollPreview() {
    PreviewTheme {
        PreviewDetailPage(title = "群投票", primaryAction = "创建") {
            PreviewHero("进行中", "移动端新首页方案选择", "投票截止：今天 18:00 · 已参与 12 / 18 人")
            PreviewSection("请选择一个方案") {
                listOf(
                    "方案 A · 高信息密度" to 0.58f,
                    "方案 B · 轻量卡片布局" to 0.33f,
                    "方案 C · 保持当前设计" to 0.09f,
                ).forEachIndexed { index, (label, progress) ->
                    Column(Modifier.fillMaxWidth().padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = index == 0, onCheckedChange = {})
                            Text(label, Modifier.weight(1f), fontWeight = FontWeight.Medium)
                            Text("${(progress * 100).toInt()}%", color = MaterialTheme.colorScheme.primary)
                        }
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
            PreviewPrimaryActions(primary = "提交投票")
            PreviewSection("最近投票") {
                PreviewList(listOf(PreviewListEntry("版本评审时间", "已结束 · 16 人参与", "昨天", avatar = "投票")))
            }
        }
    }
}

@Preview(name = "22 群签到", group = "群协作", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun GroupCheckInPreview() {
    PreviewTheme {
        PreviewDetailPage(title = "群签到", primaryAction = "发起") {
            PreviewHero("今日签到", "研发周会签到", "签到范围：上海办公室 300 米内 · 11:00 截止", "立即签到")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) { PreviewMetric("已签到", "14", "共 18 人") }
                Column(Modifier.weight(1f)) { PreviewMetric("未签到", "4", "剩余 32 分钟") }
            }
            PreviewSection("签到成员", action = "查看全部") {
                PreviewList(
                    listOf(
                        PreviewListEntry("陈曦", "上海办公室 · 正常", "10:02", avatar = "陈曦"),
                        PreviewListEntry("林晓", "上海办公室 · 正常", "10:04", avatar = "林晓"),
                        PreviewListEntry("周航", "外勤 · 已提交说明", "10:08", avatar = "周航"),
                    ),
                )
            }
            PreviewSection("签到规则") {
                PreviewKeyValue("位置校验", "300 米")
                PreviewKeyValue("补签", "需管理员审核")
            }
        }
    }
}

@Preview(name = "23 资料收集", group = "群协作", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun GroupCollectionPreview() {
    PreviewTheme {
        PreviewDetailPage(title = "资料收集", primaryAction = "新建") {
            PreviewHero("收集中", "移动端兼容性测试结果", "请上传测试截图和设备信息 · 今天 20:00 截止")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) { PreviewMetric("已提交", "9", "完成率 75%") }
                Column(Modifier.weight(1f)) { PreviewMetric("待提交", "3", "自动提醒已开启") }
            }
            PreviewPrimaryActions(primary = "提交资料", secondary = "查看要求")
            PreviewSegment("提交记录", "未提交", "设置")
            PreviewSection("最近提交") {
                PreviewList(
                    listOf(
                        PreviewListEntry("陈曦", "3 个文件 · Pixel 8 Pro", "10:18", avatar = "陈曦"),
                        PreviewListEntry("林晓", "2 个文件 · Xiaomi 15", "10:02", avatar = "林晓"),
                        PreviewListEntry("周航", "4 个文件 · 模拟器", "09:55", avatar = "周航"),
                    ),
                )
            }
            PreviewSection("收集设置") {
                Row(
                    Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("允许提交后修改", Modifier.weight(1f))
                    Switch(checked = true, onCheckedChange = {})
                }
                PreviewKeyValue("文件可见范围", "仅发起人")
            }
        }
    }
}
