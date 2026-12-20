package com.haochat.mobile.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.compose.ui.platform.LocalContext
import com.haochat.mobile.MainViewModel
import com.haochat.mobile.files.FileTransferVisit
import java.io.File
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.Dispatchers

internal class ChatMediaPicker(
    val busy: Boolean,
    val cancelRead: (() -> Unit)?,
    val record: () -> Unit,
    val photograph: () -> Unit,
    val select: (Boolean) -> Unit,
)

internal fun supportedSelection(image: Boolean, type: String): Boolean =
    if (image) type.startsWith("image/") else type in setOf("application/pdf", "text/plain", "text/csv")

@Composable
internal fun rememberChatMediaPicker(
    viewModel: MainViewModel,
    visit: FileTransferVisit,
    onResult: (PendingMedia) -> Unit,
): ChatMediaPicker {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val preferences = remember(context) {
        context.getSharedPreferences("haochat-permission-state", Context.MODE_PRIVATE)
    }
    var recordingRequested by remember { mutableStateOf(false) }
    var cameraRequested by remember { mutableStateOf(false) }
    var selection by remember { mutableStateOf<Boolean?>(null) }
    var capture by remember { mutableStateOf<File?>(null) }
    var reading by remember { mutableStateOf(false) }
    fun busy() = recordingRequested || cameraRequested || selection != null || capture != null || reading
    fun current() = visit.isCurrent() && viewModel.state.value.selectedChat?.peerBlocked == false
    fun granted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    val latestResult by rememberUpdatedState(onResult)
    val reader = remember(visit) {
        ChatMediaRead(scope, ::current, { reading = it }, { latestResult(it) }) {
            viewModel.showError("无法读取，请检查文件格式、访问权限和大小（非空且不超过 10 MB）")
        }
    }
    DisposableEffect(visit) { onDispose { reader.cancel(); capture?.delete() } }

    fun read(cleanup: () -> Unit = {}, source: () -> PendingMedia) {
        reader.start(cleanup) { runInterruptible(Dispatchers.IO) { source() } }
    }

    val microphone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (!recordingRequested) return@rememberLauncherForActivityResult
        recordingRequested = false
        if (!current()) return@rememberLauncherForActivityResult
        if (allowed) viewModel.startVoiceRecording()
        else {
            val again = (context as? Activity)?.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)
            val first = !preferences.getBoolean("microphone-requested", false)
            viewModel.showError(voicePermissionFeedback(false, first || again == true) ?: "需要麦克风权限才能录制语音")
        }
        preferences.edit { putBoolean("microphone-requested", true) }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { captured ->
        val file = capture ?: return@rememberLauncherForActivityResult
        if (captured && current()) {
            read(cleanup = { file.delete() }) { readCapturedImage(file) }
        } else file.delete()
        capture = null
    }
    fun takePhoto() {
        try {
            val file = createCaptureFile(context)
            capture = file
            camera.launch(captureUri(context, file))
        } catch (_: Exception) {
            capture?.delete()
            capture = null
            viewModel.showError("相机不可用，可改从相册选择图片")
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (!cameraRequested) return@rememberLauncherForActivityResult
        cameraRequested = false
        if (current()) {
            if (allowed) takePhoto() else viewModel.showError("未开启相机权限，仍可选择图片或发送文字")
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val image = selection ?: return@rememberLauncherForActivityResult
        selection = null
        if (uri != null && current()) read {
            val resolver = context.contentResolver
            val type = resolver.getType(uri)?.substringBefore(';')?.trim()?.lowercase().orEmpty()
            require(supportedSelection(image, type))
            val name = queryDisplayName(context, uri)
            PendingMedia(name, type, requireNotNull(resolver.openInputStream(uri)).use(::readLimited))
        }
    }
    return ChatMediaPicker(
        busy = busy(),
        cancelRead = if (reading) reader::cancel else null,
        record = {
            if (!busy() && current()) {
                if (granted(Manifest.permission.RECORD_AUDIO)) viewModel.startVoiceRecording()
                else try {
                    recordingRequested = true
                    microphone.launch(Manifest.permission.RECORD_AUDIO)
                } catch (_: Exception) {
                    recordingRequested = false
                    viewModel.showError("暂时无法请求麦克风权限")
                }
            }
        },
        photograph = {
            if (!busy() && current()) {
                if (granted(Manifest.permission.CAMERA)) takePhoto()
                else try {
                    cameraRequested = true
                    permission.launch(Manifest.permission.CAMERA)
                } catch (_: Exception) {
                    cameraRequested = false
                    viewModel.showError("暂时无法请求相机权限")
                }
            }
        },
        select = { image ->
            if (!busy() && current()) try {
                selection = image
                picker.launch(if (image) arrayOf("image/*") else arrayOf("application/pdf", "text/plain", "text/csv"))
            } catch (_: Exception) {
                selection = null
                viewModel.showError("无法启动系统文件选择器")
            }
        },
    )
}
