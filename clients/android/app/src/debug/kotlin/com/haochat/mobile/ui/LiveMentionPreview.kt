package com.haochat.mobile.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.haochat.mobile.group.MentionSelection
import com.haochat.mobile.model.GroupMember

@Preview(name = "提及成员 · 大字号", widthDp = 360, fontScale = 1.35f)
@Composable
private fun LiveMentionPreview() {
    HaoChatTheme {
        MentionPickerDialog(
            listOf(GroupMember("a", "lin", "林若", "ADMIN"), GroupMember("b", "liu", "刘云", "MEMBER")),
            "me", MentionSelection(setOf("b")), true, {}, {},
        )
    }
}
