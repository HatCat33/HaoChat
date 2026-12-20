package com.haochat.mobile.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Approval
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview

@Preview(name = "工作台 · 待办", widthDp = 320, fontScale = 1.4f)
@Composable
private fun LiveAgendaPreview() {
    HaoChatTheme {
        Column {
            WorkbenchQueue("待我审批", 8, Icons.Default.Approval, true) {}
            AgendaItem("外勤打卡补正申请", "李青 · 部门负责人审批", "2026-12-19T02:15:00Z") {}
            WorkbenchQueue("群公告", 1, Icons.Default.Campaign, true) {}
            AgendaItem("工程部项目组", "陈乔 · 待确认", "2026-12-18T14:00:00Z") {}
        }
    }
}
