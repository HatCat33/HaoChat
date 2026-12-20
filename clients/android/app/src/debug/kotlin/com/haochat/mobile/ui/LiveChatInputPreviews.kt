package com.haochat.mobile.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.*
import androidx.compose.ui.tooling.preview.Preview

@Preview(name = "回复 · 普通宽度", group = "聊天输入", widthDp = 393, showBackground = true)
@Preview(name = "回复 · 大字窄屏", group = "聊天输入", widthDp = 320, fontScale = 1.5f, showBackground = true)
@Composable
private fun LiveInputPreview() = PreviewTheme {
    var draft by remember { mutableStateOf("已收到，今天下午一起核对版本。") }
    Column {
        ChatComposer(draft, true, false, draft.isNotBlank(), true, true, { draft = it }, {}, {}, {}) {}
        ComposerEmojiPanel(true, {}, {}, {})
    }
}
