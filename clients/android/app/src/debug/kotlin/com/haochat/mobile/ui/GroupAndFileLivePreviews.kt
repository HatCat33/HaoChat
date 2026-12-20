package com.haochat.mobile.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.haochat.mobile.group.GroupWorkspaceState
import com.haochat.mobile.model.CollectionField
import com.haochat.mobile.model.CollectionFieldDefinition
import com.haochat.mobile.model.CollectionSubmission
import com.haochat.mobile.model.CollectionTask
import com.haochat.mobile.model.FileVersion
import com.haochat.mobile.model.GroupCheckIn
import com.haochat.mobile.model.GroupPoll
import com.haochat.mobile.model.GroupPollOption
import com.haochat.mobile.model.SecureFile

/** These previews render production components with synthetic inputs and no ViewModel or I/O. */
@Preview(name = "群投票 · 真实组件", group = "当前协作组件", widthDp = 393, heightDp = 852, showBackground = true)
@Preview(name = "群投票 · 窄屏大字", group = "当前协作组件", widthDp = 320, heightDp = 700, fontScale = 1.5f, showBackground = true)
@Composable
private fun LivePollPreview() = PreviewTheme {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        GroupPollCard(GroupPoll("poll", "group", "creator", "示例管理员", "下周产品讨论会安排在哪一天？",
            "选择你方便参加的时间。", "SINGLE", 1, true, "OPEN", "2027-01-08T10:00:00Z", null, 12, true,
            listOf(GroupPollOption("a", "周二下午，讨论本周产品体验反馈", 0, 8, true),
                GroupPollOption("b", "周四上午，集中确认下阶段计划", 1, 4, false))), true, {}, {})
    }
}

@Preview(name = "资料收集 · 真实暗色组件", group = "当前协作组件", widthDp = 393, heightDp = 852, showBackground = true)
@Composable
private fun LiveCollectionPreview() = PreviewTheme(dark = true) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        CollectionTaskCard(CollectionTask("task", "group", "creator", "示例管理员", "本周项目进度收集",
            "请补充当前进度和需要协助的问题。", "OPEN", "2027-01-08T10:00:00Z", null, 6, 10, true,
            CollectionSubmission("submission", "me", "示例成员", emptyMap(), "now", "now"),
            listOf(CollectionField("f", "progress", "项目进度", "LONG_TEXT", true, 0)), emptyList()), true, {}, {})
    }
}

@Preview(name = "群签到 · 用途告知与确认", group = "当前协作组件", widthDp = 393, heightDp = 852, showBackground = true)
@Composable
private fun LiveCheckInPreview() = PreviewTheme {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        GroupCheckInCard(GroupCheckIn("check", "group", "creator", "示例管理员", "项目现场签到",
            "仅核验本次现场到达情况，不在后台持续获取位置。", null, null, 200, "OPEN",
            "2027-01-08T01:00:00Z", "2027-01-08T10:00:00Z", null, 8, 12, false, null, null, null,
            true, emptyList(), emptyList()), GroupWorkspaceState(), {}, {}, {}, {}, {})
    }
}

@Preview(name = "安全文件 · 版本权限", group = "当前协作组件", widthDp = 393, heightDp = 852, showBackground = true)
@Composable
private fun LiveFileDetailPreview() = PreviewTheme {
    FileLibraryDetail(
        file = SecureFile("file", "项目启动说明.pdf", "application/pdf", 204800, true,
            setOf("VIEW_METADATA", "PREVIEW", "VERSION_READ", "VERSION_RESTORE", "CREATE_VERSION"), 3, "TEAM"),
        versions = listOf(FileVersion(3, "application/pdf", 204800, "example", "author", 1, "2027-01-08T01:00:00Z"),
            FileVersion(2, "application/pdf", 180000, "example", "author", null, "2027-01-07T01:00:00Z")),
        versionsLoading = false, versionsError = null, enabled = true, onRetryVersions = {},
        onPreview = {}, onDownload = {}, onRename = {}, onDelete = {}, onMove = {}, onCopy = {}, onSend = {},
        onUploadVersion = {}, onRestoreVersion = {}, onOpenDocumentCenter = {}, modifier = Modifier.fillMaxSize(),
    )
}

@Preview(name = "原生文档 · 文件库边界", group = "当前协作组件", widthDp = 320, heightDp = 852, fontScale = 1.5f, showBackground = true)
@Composable
private fun LiveNativeFileDetailPreview() = PreviewTheme {
    FileLibraryDetail(
        file = SecureFile("native", "项目方案.txt", "application/vnd.haochat.richtext+json", 2048, false,
            setOf("VIEW_METADATA", "DOWNLOAD", "COPY", "EDIT_CONTENT", "VERSION_READ", "VERSION_RESTORE", "CREATE_VERSION"),
            2, "PERSONAL"),
        versions = emptyList(), versionsLoading = false, versionsError = null, enabled = true,
        onRetryVersions = {}, onPreview = {}, onDownload = {}, onRename = {}, onDelete = {}, onMove = {},
        onCopy = {}, onSend = {}, onUploadVersion = {}, onRestoreVersion = {}, onOpenDocumentCenter = {},
        modifier = Modifier.fillMaxSize(),
    )
}

@Preview(name = "聊天原生附件 · 大字", group = "当前协作组件", widthDp = 320, heightDp = 320, fontScale = 1.5f, showBackground = true)
@Composable
private fun LiveNativeAttachmentPreview() = PreviewTheme {
    Column(Modifier.padding(16.dp)) {
        FileMessageCard(SecureFile("native", "项目方案", "application/vnd.haochat.richtext+json", 2048, true,
            setOf("VIEW_METADATA", "PREVIEW", "DOWNLOAD"), 2), null, {}, {}, {})
    }
}

@Preview(name = "群协作 · 加载失败", group = "当前协作组件", widthDp = 393, heightDp = 852, showBackground = true)
@Composable
private fun LiveGroupFailurePreview() = PreviewTheme {
    GroupWorkspaceScaffold("群投票", "结果按发起人设置的规则展示",
        GroupWorkspaceState(error = "暂时无法加载，请重试。", blocked = true), 0, false,
        "暂无群投票", {}, {}, {}, {}) {}
}

@Preview(name = "资料字段 · 类型与必填", group = "当前协作组件", widthDp = 320, heightDp = 700, fontScale = 1.5f, showBackground = true)
@Composable
private fun LiveCollectionFieldPreview() = PreviewTheme {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        CollectionFieldEditor(CollectionFieldDefinition("field", "预计完成日期", "DATE", false), 1, 3, true, {}, {}, {})
        CollectionValueField(CollectionField("count", "count", "本期完成数量", "NUMBER", true, 0), "120.5", true, {})
        CollectionValueField(CollectionField("date", "date", "预计完成日期", "DATE", false, 1), "2027-01-08", true, {})
    }
}

@Preview(name = "资料结果 · 本人只读", group = "当前协作组件", widthDp = 393, heightDp = 852, showBackground = true)
@Preview(name = "资料结果 · 本人暗色大字", group = "当前协作组件", widthDp = 320, heightDp = 700, fontScale = 1.5f, showBackground = true)
@Composable
private fun LiveCollectionResultPreview() = PreviewTheme(dark = true) {
    val submission = CollectionSubmission("submission", "me", "示例成员", mapOf("progress" to "本周已完成主要流程，下一步核对异常反馈。"),
        "2027-01-08T01:00:00Z", "2027-01-08T02:30:00Z")
    CollectionResultsContent(CollectionTask("task", "group", "creator", "示例管理员", "本周项目进度收集",
        "请补充当前进度。", "CLOSED", "2027-01-08T10:00:00Z", "2027-01-08T03:00:00Z", 6, 10, false,
        submission, listOf(CollectionField("f", "progress", "项目进度", "LONG_TEXT", true, 0)), emptyList()),
        "me", true, GroupWorkspaceState(), {}, Modifier.fillMaxSize())
}

@Preview(name = "文件版本 · 元数据比较", group = "当前协作组件", widthDp = 320, heightDp = 852, fontScale = 1.5f, showBackground = true)
@Composable
private fun LiveVersionComparisonPreview() = PreviewTheme {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        VersionComparisonContent(com.haochat.mobile.files.VersionComparison(
            FileVersion(1, "application/pdf", 204800, "a".repeat(64), "author", null, "2027-01-07T01:00:00Z"),
            FileVersion(3, "application/pdf", 204800, "a".repeat(64), "author", 1, "2027-01-08T01:00:00Z")), 3)
    }
}

@Preview(name = "签到管理 · 真实记录", group = "当前协作组件", widthDp = 393, heightDp = 852, showBackground = true)
@Preview(name = "签到管理 · 窄屏大字", group = "当前协作组件", widthDp = 320, heightDp = 700, fontScale = 1.5f, showBackground = true)
@Composable
private fun LiveCheckInManagementPreview() = PreviewTheme {
    val check = GroupCheckIn("check", "group", "creator", "示例管理员", "项目现场签到", "本次项目到场核验", null, null,
        200, "CLOSED", "2027-01-08T01:00:00Z", "2027-01-08T10:00:00Z", "2027-01-08T10:00:00Z", 2, 10,
        true, "LOCATION", "2027-01-08T01:10:00Z", null, true,
        listOf(com.haochat.mobile.model.GroupCheckInRecord("a", "示例成员 A", "LOCATION", "2027-01-08T01:10:00Z", 12.0),
            com.haochat.mobile.model.GroupCheckInRecord("b", "示例成员 B", "MAKEUP", "2027-01-08T10:10:00Z", null)), emptyList())
    CheckInManagementContent(check, GroupWorkspaceState(), {}, { _, _, _ -> }, Modifier.fillMaxSize())
}

@Preview(name = "群聊协作 · 轻量入口", group = "当前协作组件", widthDp = 320, heightDp = 160, fontScale = 1.5f, showBackground = true)
@Composable
private fun LiveGroupQuickBarPreview() = PreviewTheme {
    GroupWorkspaceQuickBar(com.haochat.mobile.group.GroupSummaryState(groupId = "group", summary =
        com.haochat.mobile.group.GroupWorkspaceSummary("group", com.haochat.mobile.group.GroupTaskSummary(3, 2,
            com.haochat.mobile.group.GroupTaskLink("sample", "选择项目评审时间", "2099-01-02T09:00:00Z")),
            com.haochat.mobile.group.GroupTaskSummary(1, 0, null), com.haochat.mobile.group.GroupTaskSummary(2, 1, null))),
        {}, {}, {}, {}, { _, _ -> })
}

@Preview(name = "群任务 · 检索与无匹配", group = "当前协作组件", widthDp = 320, heightDp = 700, fontScale = 1.5f, showBackground = true)
@Composable
private fun LiveGroupTaskFiltersPreview() = PreviewTheme {
    Column(Modifier.fillMaxSize()) {
        GroupTaskFilters(listOf(com.haochat.mobile.group.GroupTaskView("task", "现场签到", "本次到场核验",
            com.haochat.mobile.group.GroupTaskPhase.UPCOMING, false)), com.haochat.mobile.group.GroupTaskFilter.MINE,
            "项目", true, true, {}, {})
        GroupTaskNoMatches {}
    }
}

@Preview(name = "群管理 · 写入成功刷新失败", group = "当前协作组件", widthDp = 320, heightDp = 280, fontScale = 1.5f, showBackground = true)
@Composable
private fun LiveGroupManagementFeedbackPreview() = PreviewTheme {
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        GroupManagementFeedback(com.haochat.mobile.group.GroupManagementState(blocked = true,
            receipt = "群资料已更新", error = "操作已成功，但最新群状态暂未读到；请刷新，勿重复提交。"), {})
    }
}
