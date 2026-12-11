package com.haochat.mobile.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.haochat.mobile.MainViewModel
import com.haochat.sync.StreamLimitExceededException
import com.haochat.sync.copyLimited
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.UUID

internal const val MAX_UPLOAD_BYTES = 10_000_000L
internal const val MAX_PREVIEW_BYTES = 10_000_000L
internal const val MAX_DOWNLOAD_BYTES = 100_000_000L

internal data class PendingDownload(val fileId: String, val displayName: String, val mediaType: String)

internal fun queryDisplayName(context: Context, uri: Uri): String {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) return it.getString(0).take(255)
    }
    return "mobile-upload"
}

internal suspend fun previewFile(context: Context, viewModel: MainViewModel, fileId: String) {
    val directory = java.io.File(context.cacheDir, "controlled-files").apply { mkdirs() }
    directory.listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() > 3_600_000) it.delete() }
    val file = java.io.File(directory, "preview-${UUID.randomUUID()}.bin")
    runCatching {
        val transfer = file.outputStream().use {
            viewModel.writeFileContent(fileId, "PREVIEW", it, MAX_PREVIEW_BYTES)
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, transfer.mediaType)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }.onFailure {
        file.delete()
        viewModel.showError(it.message ?: "文件预览失败")
    }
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
