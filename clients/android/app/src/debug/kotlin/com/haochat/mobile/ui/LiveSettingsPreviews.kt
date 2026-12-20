package com.haochat.mobile.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.haochat.mobile.model.NotificationPreference

@Preview(name = "通知偏好 · 跨日与企业限制", widthDp = 340, heightDp = 650, fontScale = 1.3f)
@Composable
private fun LiveSettingsPreview() {
    HaoChatTheme {
        NotificationSettingsDialog(
            NotificationPreference(true, "22:00", "08:00", true, false, listOf("GROUP"), false, true, true),
            false, null, {}, {},
        )
    }
}
