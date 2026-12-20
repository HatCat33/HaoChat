package com.haochat.mobile.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview

@Preview(name = "表格定位 · 窄屏", widthDp = 320, fontScale = 1.35f)
@Composable
private fun DocumentNavigationPreview() {
    HaoChatTheme {
        DocumentPositionDialog(NativeDocumentEditorState("d", "进度表", NativeDocumentKind.HAOCHAT_TABLE, 1,
            columns = listOf("项目", "进展"), rows = listOf(listOf("一", "待完成"))), {}, {})
    }
}
