package com.haochat.mobile.ui

import com.haochat.mobile.model.SecureFile
import com.haochat.mobile.files.isNativeDocument
import com.haochat.mobile.files.canOpenExternalViewer

internal data class FileMessagePresentation(
    val typeLabel: String,
    val metadata: String,
    val accessLabel: String,
    val actions: List<String>,
    val accessibilityLabel: String,
)

internal fun fileMessagePresentation(file: SecureFile): FileMessagePresentation {
    val native = file.isNativeDocument()
    val type = if (native) "在线文档" else secureFileTypeLabel(file.mediaType)
    val size = formatBytes(file.sizeBytes.coerceAtLeast(0))
    val version = file.currentVersion.coerceAtLeast(1)
    val actions = buildList {
        if (native && "VIEW_METADATA" in file.permissions) add("DOCUMENT")
        if (file.canOpenExternalViewer()) add("PREVIEW")
        if ("DOWNLOAD" in file.permissions) add("DOWNLOAD")
    }
    val access = if (native) actions.joinToString(" · ") { fileMessageActionLabel(file, it) }
        .ifEmpty { "当前无可执行的文档操作" } else when {
            "PREVIEW" in actions -> "可外部预览 · 可另存为"
            "DOWNLOAD" in actions -> "仅可另存为"
            "PREVIEW" in file.permissions -> "仅限应用内预览，不能交给外部应用"
            else -> "当前无可执行的文件操作"
        }
    return FileMessagePresentation(
        typeLabel = type,
        metadata = "$type · $size · v$version · 受控访问",
        accessLabel = access,
        actions = actions,
        accessibilityLabel = listOf(file.displayName, type, size, "第$version 版", access).joinToString("，"),
    )
}

internal fun fileMessageActionLabel(file: SecureFile, action: String): String = when (action) {
    "DOCUMENT" -> "查看文档详情"
    "PREVIEW" -> "外部预览"
    "DOWNLOAD" -> if (file.isNativeDocument()) "保存 JSON 数据" else "另存为"
    else -> "查看"
}
