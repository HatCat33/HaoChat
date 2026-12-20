package com.haochat.mobile.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.haochat.mobile.MainUiState
import com.haochat.mobile.MainViewModel
import com.haochat.mobile.files.validUploadTarget
import com.haochat.mobile.model.SecureFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class UploadVisit(val file: SecureFile?, val active: () -> Boolean)

@Composable
internal fun rememberFileSelection(state: MainUiState, viewModel: MainViewModel): (SecureFile?) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var request by remember(state.session, state.selectedLibraryFile) { mutableStateOf<UploadVisit?>(null) }
    var selection by remember(request) { mutableStateOf<PendingMedia?>(null) }
    var reading by remember(request) { mutableStateOf(false) }
    fun valid(visit: UploadVisit) = request === visit && visit.active() &&
        viewModel.state.value.validUploadTarget(visit.file)

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val visit = request ?: return@rememberLauncherForActivityResult
        if (uri == null || !valid(visit)) {
            request = null
            return@rememberLauncherForActivityResult
        }
        reading = true
        scope.launch {
            try {
                val media = withContext(Dispatchers.IO) {
                    val type = context.contentResolver.getType(uri) ?: "application/octet-stream"
                    val name = queryDisplayName(context, uri)
                    val bytes = requireNotNull(context.contentResolver.openInputStream(uri)).use(::readLimited)
                    PendingMedia(name, type, bytes)
                }
                if (valid(visit)) selection = media else if (request === visit) request = null
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (valid(visit)) viewModel.showError("无法读取，请检查文件权限和大小（非空且不超过 10 MB）")
                if (request === visit) request = null
            } finally {
                if (request === visit) reading = false
            }
        }
    }

    val visit = request
    val media = selection
    if (visit != null && (reading || media != null)) {
        val target = visit.file
        AlertDialog(
            onDismissRequest = { request = null },
            title = { Text(if (target == null) "确认上传文件？" else "确认上传新版本？") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (media == null) {
                        Text("正在读取文件…")
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    } else {
                        Text(media.name, style = MaterialTheme.typography.titleMedium)
                        Text("${formatBytes(media.bytes.size.toLong())} · ${media.type}")
                        if (target != null) Text("将为「${target.displayName}」创建新版本，当前为 v${target.currentVersion}。")
                        else Text("将上传到当前企业的安全文件库。")
                        if (!valid(visit)) Text("文件或访问范围已变化，请重新选择", color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                Button({
                    if (media != null && valid(visit)) {
                        request = null
                        if (target == null) viewModel.uploadLibraryFile(media.name, media.type, media.bytes)
                        else viewModel.uploadLibraryFileVersion(target.id, media.name, media.type, media.bytes)
                    }
                }, enabled = media != null && valid(visit)) { Text("确认上传") }
            },
            dismissButton = { TextButton({ request = null }) { Text("取消") } },
        )
    }
    return { target ->
        if (request == null && viewModel.state.value.validUploadTarget(target)) {
            request = UploadVisit(target, viewModel.fileLibraryController.transferGuard())
            try {
                launcher.launch(arrayOf("*/*"))
            } catch (_: Exception) {
                request = null
                viewModel.showError("无法启动系统文件选择器")
            }
        }
    }
}
