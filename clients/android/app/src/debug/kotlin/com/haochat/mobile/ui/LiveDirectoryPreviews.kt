package com.haochat.mobile.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.haochat.mobile.model.DirectoryMember

@Preview(name = "通讯录 · 窄屏", widthDp = 320, fontScale = 1.45f)
@Composable
private fun LiveDirectoryPreview() {
    val user = DirectoryMember("a", "partner", "外部项目协调负责人", null, "ACTIVE",
        memberType = "EXTERNAL", externalOrganization = "北区合作单位")
    HaoChatTheme {
        Column {
            DirectoryPersonRow(user, "me", emptyList(), true) {}
            DirectoryPersonRow(user.copy(memberType = "VISITOR", blocked = true), "me", emptyList(), true) {}
            DirectoryPersonRow(user.copy(memberType = "INTERNAL", status = "DISABLED"), "me", emptyList(), true) {}
        }
    }
}
