package com.haochat.mobile.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.haochat.mobile.document.DocumentReview
import com.haochat.mobile.model.DocumentVersion

private val sampleText = NativeDocumentEditorState(
    "preview", "产品周会记录", NativeDocumentKind.HAOCHAT_RICH_TEXT, 3,
    blocks = listOf("本周重点", "复核聊天记录、群消息和文档预览。", "下周继续跟进审批和考勤反馈。"),
    canRename = true, canRestoreVersion = true,
)

@Composable
private fun PreviewEditor(editor: NativeDocumentEditorState) {
    NativeDocumentEditor(
        state = editor, versions = listOf(DocumentVersion(2, 1, "MANUAL_SAVE", 420, "2026-12-16")),
        onBack = {}, onTitleChange = {}, onBlocksChange = {}, onTableChange = { _, _ -> }, onBatch = { false }, onSave = {},
        onRecoverDraft = {}, onRestoreVersion = {}, onUndo = {}, review = null, onReview = {},
        onDismissReview = {}, onResolve = {}, onKeepAndLeave = {}, onStartFresh = {},
    )
}

@Preview(name = "段落编辑 · 小屏", group = "文档", showBackground = true, widthDp = 320, heightDp = 640)
@Composable
private fun ParagraphEditorPreview() {
    PreviewTheme { PreviewEditor(sampleText.copy(bodyChanged = true, saveState = DocumentSaveState.CLOUD_DRAFT, canUndo = true)) }
}

@Preview(name = "结构化表格 · 暗色", group = "文档", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun StructuredTablePreview() {
    PreviewTheme(dark = true) {
        PreviewEditor(NativeDocumentEditorState("preview", "迭代清单", NativeDocumentKind.HAOCHAT_TABLE, 4,
            columns = listOf("事项", "负责人", "备注"), rows = listOf(listOf("群消息", "林晓", "已核对"),
                listOf("文档预览", "陈曦", "待评审")), canRename = true))
    }
}

@Preview(name = "冲突对比", group = "文档", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun ConflictPreview() {
    PreviewTheme {
        val latest = sampleText.copy(baseVersion = 4, blocks = listOf("本周重点", "补充暗色验收。"))
        DocumentReviewScreen(sampleText.copy(saveState = DocumentSaveState.CONFLICT, bodyChanged = true),
            DocumentReview(true, null, latest, cloud = sampleText.copy(blocks = listOf("另一台设备的修改"))),
            {}, {}, {}, {})
    }
}

@Preview(name = "历史版本 · 只读", group = "文档", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun VersionPreview() {
    PreviewTheme {
        val past = sampleText.copy(baseVersion = 1, blocks = listOf("原定评审内容"))
        DocumentReviewScreen(sampleText, DocumentReview(false, 1, past), {}, {}, {}, {})
    }
}
