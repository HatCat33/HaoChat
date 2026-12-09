package com.haochat.mobile.ui

import com.haochat.mobile.model.FileLibraryItem
import com.haochat.mobile.model.FileVersion
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FileLibraryPresentationTest {
    @Test
    fun `library summary reflects available files`() {
        assertEquals("受控预览与下载", fileLibrarySubtitle(emptyList()))
        val file = FileLibraryItem("file-1", "文档.pdf", "application/pdf", 10, "AVAILABLE", 1,
            "MY_FILES", "2026-12-05T08:00:00Z", false)
        assertEquals("1 个可用文件", fileLibrarySubtitle(listOf(file)))
    }

    @Test
    fun `restored version explains immutable lineage`() {
        val version = FileVersion(
            versionNo = 4,
            mediaType = "application/pdf",
            sizeBytes = 2048,
            sha256 = "hash",
            createdBy = "user-1",
            sourceVersion = 2,
            createdAt = "2026-12-05T15:00:00Z",
        )

        val description = fileVersionDescription(version)

        assertTrue(description.startsWith("2.0 KB · "))
        assertTrue(description.endsWith("恢复自 v2"))
        assertEquals("由 v2 恢复生成", fileVersionSourceLabel(version))
    }

    @Test
    fun `version summary keeps direct uploads and restored lineage separate`() {
        val direct = FileVersion(1, "text/plain", 1, "one", "user", null, "2026-12-05T00:00:00Z")
        val restored = direct.copy(versionNo = 3, sourceVersion = 1)
        val summary = fileVersionSummary(listOf(restored, direct))

        assertEquals(3, summary.currentVersion)
        assertEquals(2, summary.visibleVersions)
        assertEquals(1, summary.originalVersions)
        assertEquals(1, summary.restoredVersions)
        assertEquals("直接上传版本", fileVersionSourceLabel(direct))
        assertEquals(null, fileVersionSummary(emptyList()).currentVersion)
    }

    @Test
    fun `known file labels are localized and unknown values stay auditable`() {
        assertEquals("个人文件", fileLocationLabel("MY_FILES"))
        assertEquals("审批附件", fileLocationLabel("APPROVAL"))
        assertEquals("个人文件", fileLocationLabel("PERSONAL"))
        assertEquals("团队文件", fileLocationLabel("TEAM"))
        assertEquals("会话文件", fileLocationLabel("CHAT"))
        assertEquals("ARCHIVE", fileLocationLabel("ARCHIVE"))
        assertEquals("预览", filePermissionLabel("PREVIEW"))
        assertEquals("编辑内容", filePermissionLabel("EDIT_CONTENT"))
        assertEquals("上传版本", filePermissionLabel("CREATE_VERSION"))
        assertEquals("彻底删除", filePermissionLabel("PURGE"))
        assertEquals("管理权限", filePermissionLabel("MANAGE_PERMISSIONS"))
        assertEquals("LEGAL_HOLD", filePermissionLabel("LEGAL_HOLD"))
    }

    @Test
    fun `search guidance distinguishes short query empty result and library empty`() {
        assertEquals("继续输入" to "至少输入 2 个字符后搜索", fileSearchGuidance("项", emptyList()))
        assertEquals("未找到文件" to "请尝试其他文件名或关键字", fileSearchGuidance("项目", emptyList()))
        assertEquals("暂无可用文件" to "你有权查看的企业文件会显示在这里", fileSearchGuidance("", emptyList()))
        assertEquals("回收站为空" to "已删除且有恢复权限的文件会显示在这里",
            fileSearchGuidance("", emptyList(), "DELETED"))
    }

    @Test
    fun `location filter supports canonical and compatible location codes without inventing folders`() {
        val personal = FileLibraryItem("1", "个人.txt", "text/plain", 1, "AVAILABLE", 1,
            "MY_FILES", "2026-12-05T08:00:00Z", false)
        val team = personal.copy(id = "2", displayName = "团队.txt", locationCode = "TEAM")
        val chat = personal.copy(id = "3", displayName = "会话.txt", locationCode = "CONVERSATION")
        val files = listOf(personal, team, chat)

        assertEquals(listOf("1"), filterFilesByLocation(files, "PERSONAL").map { it.id })
        assertEquals(listOf("2"), filterFilesByLocation(files, "TEAM").map { it.id })
        assertEquals(listOf("3"), filterFilesByLocation(files, "CHAT").map { it.id })
        assertEquals(files, filterFilesByLocation(files, "ALL"))
        assertEquals("此位置暂无文件" to "可切换其他位置查看；这里是分类筛选，不是目录树",
            fileSearchGuidance("", emptyList(), sourceHasFiles = true, location = "TEAM"))
    }

    @Test
    fun `version lineage filters distinguish direct uploads and restored versions`() {
        val direct = FileVersion(1, "text/plain", 1, "one", "user", null, "2026-12-05T00:00:00Z")
        val restored = direct.copy(versionNo = 2, sourceVersion = 1)
        val versions = listOf(restored, direct)

        assertEquals(listOf(2), filterFileVersions(versions, "RESTORED").map { it.versionNo })
        assertEquals(listOf(1), filterFileVersions(versions, "ORIGINAL").map { it.versionNo })
        assertEquals(versions, filterFileVersions(versions, "ALL"))
    }

    @Test
    fun `file sorting supports newest name and size without mutating source`() {
        val first = FileLibraryItem("1", "Zeta.txt", "text/plain", 10, "AVAILABLE", 1,
            "PERSONAL", "2026-12-01T00:00:00Z", false)
        val second = first.copy(id = "2", displayName = "alpha.txt", sizeBytes = 20,
            createdAt = "2026-12-02T00:00:00Z")
        val files = listOf(first, second)
        assertEquals(listOf("2", "1"), sortFiles(files, "NEWEST").map { it.id })
        assertEquals(listOf("2", "1"), sortFiles(files, "NAME").map { it.id })
        assertEquals(listOf("2", "1"), sortFiles(files, "SIZE").map { it.id })
        assertEquals(listOf("1", "2"), files.map { it.id })
    }

    @Test
    fun `workspace summary reflects only visible filtered files`() {
        val first = FileLibraryItem("1", "a.txt", "text/plain", 1024, "AVAILABLE", 1,
            "PERSONAL", "2026-12-01T00:00:00Z", false)
        val second = first.copy(id = "2", sizeBytes = 2048)

        val summary = fileWorkspaceSummary(listOf(first, second), "PERSONAL", "SIZE")

        assertEquals(2, summary.visibleCount)
        assertEquals(3072L, summary.totalBytes)
        assertEquals("个人文件", summary.locationLabel)
        assertEquals("大小", summary.sortLabel)
        assertEquals(0L, fileWorkspaceSummary(emptyList(), "ALL", "NEWEST").totalBytes)
    }
}
