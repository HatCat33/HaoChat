package com.haochat.mobile.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.haochat.mobile.MainViewModel
import com.haochat.mobile.files.FileTransferDiagnostics
import com.haochat.mobile.files.FileTransferFailure
import com.haochat.mobile.files.runOwnedFileTransfer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.haochat.sync.StreamLimitExceededException
import com.haochat.sync.copyLimited
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.UUID

internal const val MAX_UPLOAD_BYTES = 10_000_000L
internal const val MAX_PREVIEW_BYTES = 10_000_000L
internal const val MAX_DOWNLOAD_BYTES = 100_000_000L

internal data class PendingDownload(val fileId: String, val displayName: String, val mediaType: String)
internal data class PendingMedia(val name: String, val type: String, val bytes: ByteArray) {
    val image: Boolean get() = type.startsWith("image/")
}

internal fun createCaptureFile(context: Context): java.io.File {
    val directory = java.io.File(context.cacheDir, "captures").apply { mkdirs() }
    directory.listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() > 3_600_000) it.delete() }
    return java.io.File.createTempFile("IMG-", ".jpg", directory)
}

internal fun captureUri(context: Context, file: java.io.File): Uri =
    FileProvider.getUriForFile(context, "${context.packageName}.files", file)

internal fun readCapturedImage(file: java.io.File): PendingMedia {
    require(file.exists() && file.length() > 0) { "未拍摄到图片" }
    return PendingMedia(file.name, "image/jpeg", file.inputStream().use(::readLimited))
}

internal fun queryDisplayName(context: Context, uri: Uri): String {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) return it.getString(0).take(255)
    }
    return "mobile-upload"
}

internal suspend fun previewFile(context: Context, viewModel: MainViewModel, fileId: String, isCurrent: () -> Boolean) {
    val directory = java.io.File(context.cacheDir, "controlled-files")
    val file = java.io.File(directory, "preview-${UUID.randomUUID()}.bin")
    runOwnedFileTransfer(
        isCurrent = isCurrent,
        transfer = {
            withContext(Dispatchers.IO) {
                check(directory.isDirectory || directory.mkdirs()) { "Preview storage unavailable" }
                directory.listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() > 3_600_000) it.delete() }
                file.outputStream().use { viewModel.writeExternalFileContent(fileId, it, MAX_PREVIEW_BYTES) }
            }
        },
        publish = { transfer ->
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, transfer.mediaType)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        },
        cleanup = { withContext(Dispatchers.IO) { !file.exists() || file.delete() } },
        onFailure = { failure -> viewModel.showError(if (failure == FileTransferFailure.CLEANUP_FAILED)
            "文件预览未完成，临时副本未能清理，请联系管理员核对。"
            else "外部预览未完成，请核对下载与外部打开权限、网络和查看应用。") },
        onCleanupFailure = FileTransferDiagnostics.process::recordCleanupFailure,
    )
}

internal suspend fun saveControlledFile(context: Context, viewModel: MainViewModel, fileId: String,
    destination: Uri, isCurrent: () -> Boolean) {
    runOwnedFileTransfer(
        isCurrent = isCurrent,
        transfer = {
            withContext(Dispatchers.IO) {
                context.contentResolver.openOutputStream(destination)?.use {
                    viewModel.writeFileContent(fileId, "DOWNLOAD", it, MAX_DOWNLOAD_BYTES)
                } ?: error("Destination unavailable")
            }
        },
        publish = {},
        cleanup = { withContext(Dispatchers.IO) { context.contentResolver.delete(destination, null, null) > 0 } },
        onFailure = { failure -> viewModel.showError(if (failure == FileTransferFailure.CLEANUP_FAILED)
            "文件保存未完成，目标文件可能不完整，请检查后删除。"
            else "文件保存未完成，请检查网络和保存位置后重试。") },
        onCleanupFailure = FileTransferDiagnostics.process::recordCleanupFailure,
    )
}

internal fun readLimited(stream: InputStream): ByteArray {
    val output = ByteArrayOutputStream()
    try {
        copyLimited(stream, output, MAX_UPLOAD_BYTES)
    } catch (_: StreamLimitExceededException) {
        throw IllegalArgumentException("文件必须小于 10 MB")
    }
    require(output.size() > 0) { "文件不能为空" }
    return output.toByteArray()
}

internal fun formatBytes(bytes: Long): String = when {
    bytes >= 1_048_576 -> "%.1f MB".format(bytes / 1_048_576.0)
    bytes >= 1_024 -> "%.1f KB".format(bytes / 1_024.0)
    else -> "$bytes B"
}
