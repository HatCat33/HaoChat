package com.haochat.mobile.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.haochat.mobile.model.LifecycleUser
import com.haochat.mobile.office.MemberReview
import com.haochat.mobile.office.RoleScopeSummary

@Preview(name = "移动管理 · 成员核对", widthDp = 330, fontScale = 1.35f)
@Composable
private fun LiveMemberReviewPreview() {
    HaoChatTheme {
        MemberReviewDialog(MemberReview(
            LifecycleUser("p", "zhou", "周明", "ACTIVE", "MEMBER", "2026-12-18T10:00:00Z"),
            listOf(RoleScopeSummary("巡检员", "部门 · 工程部")), false, true,
        ), {}, {})
    }
}
