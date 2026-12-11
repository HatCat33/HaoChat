package com.haochat.mobile.ui

import com.haochat.mobile.model.SecureFile

internal data class FileMessagePresentation(
    val typeLabel: String,
    val metadata: String,
    val accessLabel: String,
    val actions: List<String>,
    val accessibilityLabel: String,
)

internal fun fileMessagePresentation(file: SecureFile): FileMessagePresentation {
    val type = secureFileTypeLabel(file.mediaType)
    val size = formatBytes(file.sizeBytes.coerceAtLeast(0))
    val version = file.currentVersion.coerceAtLeast(1)
    val actions = buildList {
        if (file.previewSupported && "PREVIEW" in file.permissions) add("PREVIEW")
        if ("DOWNLOAD" in file.permissions) add("DOWNLOAD")
    }
    val access = fileMessageAccessLabel(file.previewSupported, file.permissions)
    return FileMessagePresentation(
        typeLabel = type,
        metadata = "$type · $size · v$version · 受控访问",
        accessLabel = access,
        actions = actions,
        accessibilityLabel = listOf(file.displayName, type, size, "第$version 版", access).joinToString("，"),
    )
}
