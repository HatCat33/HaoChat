package com.haochat.mobile.files

import com.haochat.mobile.model.SecureFile

/** Independent read and write feedback; refreshing a list cannot change a command receipt. */
data class FileWorkspaceState(
    val loading: Boolean = false,
    val opening: Boolean = false,
    val writing: Boolean = false,
    val writeBlocked: Boolean = false,
    val error: String? = null,
    val versionsError: String? = null,
    val receipt: String? = null,
) {
    val canWrite: Boolean get() = !loading && !opening && !writing && !writeBlocked
}

internal fun SecureFile.canReadVersions() = "VERSION_READ" in permissions
internal fun SecureFile.isNativeDocument(): Boolean = mediaType.substringBefore(';').trim().lowercase() in setOf(
    "application/vnd.haochat.richtext+json", "application/vnd.haochat.table+json",
)
internal fun SecureFile.canUploadBinaryVersion() = !isNativeDocument() &&
    "EDIT_CONTENT" in permissions && "CREATE_VERSION" in permissions
internal fun SecureFile.canCopyBinary() = !isNativeDocument() && "COPY" in permissions
internal fun SecureFile.canOpenExternalViewer() = !isNativeDocument() && previewSupported &&
    setOf("VIEW_METADATA", "PREVIEW", "DOWNLOAD").all(permissions::contains)
internal fun SecureFile.downloadFileName(): String = if (isNativeDocument()) {
    if (displayName.endsWith(".json", ignoreCase = true)) displayName else "$displayName.json"
} else displayName
internal fun SecureFile.downloadMediaType() = if (isNativeDocument()) "application/json" else mediaType
internal fun SecureFile.canRestoreVersion() =
    !isNativeDocument() && canReadVersions() && "VERSION_RESTORE" in permissions && "CREATE_VERSION" in permissions
