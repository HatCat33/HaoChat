package com.haochat.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.ManageSearch
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Forward
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.Rule
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.ActivityResult
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.haochat.mobile.*
import com.haochat.mobile.model.*
import com.haochat.mobile.files.canReadVersions
import com.haochat.mobile.files.canPreviewInternally
import com.haochat.mobile.messaging.ForwardRecipient
import com.haochat.mobile.messaging.recipient
import com.haochat.mobile.files.canRestoreVersion
import com.haochat.mobile.files.canCopyBinary
import com.haochat.mobile.files.canUploadBinaryVersion
import com.haochat.mobile.files.isNativeDocument
import com.haochat.mobile.files.downloadFileName
import com.haochat.mobile.files.downloadMediaType
import com.haochat.mobile.files.canOpenExternalViewer
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.haochat.sync.StreamLimitExceededException
import com.haochat.sync.copyLimited
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlinx.coroutines.delay



@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FileLibraryCenter(state: MainUiState, viewModel: MainViewModel) {
    BackHandler(onBack = viewModel::closeFileLibrary)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingDownload by remember { mutableStateOf<PendingDownload?>(null) }
    var pendingDownloadGuard by remember { mutableStateOf<(() -> Boolean)?>(null) }
    val selectUpload = rememberFileSelection(state, viewModel)
    var preview by remember(state.session, state.selectedLibraryFile) { mutableStateOf<(() -> Boolean)?>(null) }
    var renameFile by remember(state.session, state.selectedLibraryFile) { mutableStateOf<SecureFile?>(null) }
    var deleteFile by remember(state.session, state.selectedLibraryFile) { mutableStateOf<SecureFile?>(null) }
    var moveFile by remember(state.session, state.selectedLibraryFile) { mutableStateOf<SecureFile?>(null) }
    var copyFile by remember(state.session, state.selectedLibraryFile) { mutableStateOf<SecureFile?>(null) }
    var sendFile by remember(state.session, state.selectedLibraryFile) { mutableStateOf<SecureFile?>(null) }
    var restoreVersion by remember(state.session, state.selectedLibraryFile) { mutableStateOf<FileVersion?>(null) }
    val downloadLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result: ActivityResult ->
        val pending = pendingDownload
        val guard = pendingDownloadGuard
        val uri = result.data?.data
        if (result.resultCode == android.app.Activity.RESULT_OK && pending != null && uri != null && guard != null) {
            scope.launch {
                saveControlledFile(context, viewModel, pending.fileId, uri, guard)
            }
        }
        pendingDownload = null
        pendingDownloadGuard = null
    }
    Surface(Modifier.fillMaxSize()) {
        val selected = state.selectedLibraryFile
        val current = preview
        if (selected != null && selected.canPreviewInternally() && current != null && current()) {
            ControlledPreview(selected, current, { viewModel.previewContent(selected) }, { preview = null })
        } else Box(Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                HaoChatDetailTopBar(
                    title = if (state.selectedLibraryFile == null) "安全文件" else "文件详情",
                    onBack = viewModel::closeFileLibrary,
                    subtitle = "细粒度权限与受控访问",
                ) {
                        if (state.selectedLibraryFile == null) {
                            if (state.fileLibraryStatus == "AVAILABLE") {
                                IconButton({
                                    selectUpload(null)
                                }, enabled = state.fileWorkspace.canWrite) {
                                    Icon(Icons.Default.UploadFile, "上传文件")
                                }
                            }
                            IconButton(viewModel::loadFileLibrary, enabled = !state.fileWorkspace.writing) { Icon(Icons.Default.Refresh, "刷新文件") }
                        }
                }
            },
        ) { padding ->
            Column(Modifier.padding(padding).fillMaxSize()) {
            FileWorkspaceFeedback(state, viewModel::loadFileLibrary)
            if (state.fileWorkspace.opening) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
            state.selectedLibraryFile?.let { file ->
                FileLibraryDetail(
                    file,
                    versions = state.fileVersions,
                    versionsLoading = state.fileVersionsLoading,
                    versionsError = state.fileWorkspace.versionsError,
                    enabled = state.fileWorkspace.canWrite,
                    onRetryVersions = viewModel.fileLibraryController::retryVersions,
                    onInternalPreview = {
                        if (file.canPreviewInternally()) preview = viewModel.fileLibraryController.transferGuard()
                    },
                    onPreview = {
                        val guard = viewModel.fileLibraryController.transferGuard()
                        scope.launch { previewFile(context, viewModel, file.id, guard) }
                    },
                    onDownload = {
                        pendingDownload = PendingDownload(file.id, file.downloadFileName(), file.downloadMediaType())
                        pendingDownloadGuard = viewModel.fileLibraryController.transferGuard()
                        downloadLauncher.launch(
                            Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                                .setType(file.downloadMediaType()).putExtra(Intent.EXTRA_TITLE, file.downloadFileName()),
                        )
                    },
                    onRename = { renameFile = file },
                    onDelete = { deleteFile = file },
                    onMove = { moveFile = file },
                    onCopy = { copyFile = file },
                    onSend = { sendFile = file },
                    onUploadVersion = {
                        selectUpload(file)
                    },
                    onRestoreVersion = { restoreVersion = it },
                    onOpenDocumentCenter = viewModel::openDocumentCenterFromFile,
                    modifier = Modifier.weight(1f),
                )
            } ?: FileLibraryList(state, viewModel, Modifier.weight(1f))
            }
            }
        }
        }
        if (state.selectedLibraryFile != null && state.notificationPreference?.dynamicWatermarkEnabled != false) {
            SensitiveWatermark(state, Modifier.fillMaxSize())
        }
    }
    renameFile?.let { file ->
        RenameFileDialog(file.displayName, { renameFile = null }) { name ->
            renameFile = null
            viewModel.renameLibraryFile(file.id, name)
        }
    }
    deleteFile?.let { file ->
        AlertDialog(
            onDismissRequest = { deleteFile = null },
            title = { Text("将文件移入回收站？") },
            text = { Text("“${file.displayName}”将不可继续预览或下载，但具备恢复权限时可从回收站恢复。") },
            confirmButton = {
                Button({ deleteFile = null; viewModel.deleteLibraryFile(file.id) },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) {
                    Text("确认删除")
                }
            },
            dismissButton = { TextButton({ deleteFile = null }) { Text("取消") } },
        )
    }
    moveFile?.let { file ->
        FileLocationDialog(
            title = "移动文件",
            currentName = null,
            currentLocation = file.locationCode,
            onDismiss = { moveFile = null },
        ) { _, location ->
            moveFile = null
            viewModel.moveLibraryFile(file.id, location)
        }
    }
    copyFile?.let { file ->
        FileLocationDialog(
            title = "创建文件副本",
            currentName = file.displayName,
            currentLocation = file.locationCode,
            onDismiss = { copyFile = null },
        ) { name, location ->
            copyFile = null
            viewModel.copyLibraryFile(file.id, name.orEmpty(), location)
        }
    }
    sendFile?.let { file ->
        FileConversationPicker(
            fileName = file.displayName,
            conversations = state.conversations,
            groups = state.groups,
            onDismiss = { sendFile = null },
        ) { target ->
            sendFile = null
            viewModel.fileLibraryController.send(file, target)
        }
    }
    restoreVersion?.let { version ->
        val file = state.selectedLibraryFile
        AlertDialog(
            onDismissRequest = { restoreVersion = null },
            title = { Text("恢复 v${version.versionNo}？") },
            text = { Text("「${file?.displayName.orEmpty()}」当前为 v${file?.currentVersion}。" +
                "将把 v${version.versionNo} 的内容创建为新版本，已有版本和审计记录不会被覆盖。") },
            confirmButton = {
                Button({
                    restoreVersion = null
                    if (file != null) viewModel.restoreLibraryFileVersion(file.id, version.versionNo)
                }, enabled = file?.canRestoreVersion() == true && version in state.fileVersions &&
                    state.fileWorkspace.canWrite && !state.fileVersionsLoading &&
                    state.fileWorkspace.versionsError == null) { Text("确认恢复") }
            },
            dismissButton = { TextButton({ restoreVersion = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun FileWorkspaceFeedback(state: MainUiState, onReload: () -> Unit) {
    val feedback = state.fileWorkspace
    if (feedback.writing) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        Text("正在提交，请稍候…", Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            style = MaterialTheme.typography.bodySmall)
    }
    feedback.receipt?.let {
        Text(it, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.bodyMedium)
    }
    (feedback.error ?: feedback.versionsError?.takeIf { state.selectedLibraryFile == null })?.let {
        Text(it, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium)
    }
    if (feedback.writeBlocked && state.selectedLibraryFile != null) {
        OutlinedButton(onReload, Modifier.padding(horizontal = 16.dp),
            enabled = !feedback.loading && !feedback.writing) { Text("刷新核对文件状态") }
    }
}

@Composable
private fun FileLibraryList(state: MainUiState, viewModel: MainViewModel, modifier: Modifier) {
    var sort by rememberSaveable(state.fileLibraryStatus) { mutableStateOf("NEWEST") }
    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column {
                TabRow(
                    selectedTabIndex = if (state.fileLibraryStatus == "AVAILABLE") 0 else 1,
                    containerColor = MaterialTheme.colorScheme.surface,
                ) {
                    Tab(state.fileLibraryStatus == "AVAILABLE", { viewModel.selectFileLibraryStatus("AVAILABLE") },
                        enabled = !state.fileWorkspace.writing,
                        text = { Text("可用文件") })
                    Tab(state.fileLibraryStatus == "DELETED", { viewModel.selectFileLibraryStatus("DELETED") },
                        enabled = !state.fileWorkspace.writing,
                        text = { Text("回收站") })
                }
                HaoChatSearchBar(
                    value = state.fileLibraryQuery,
                    onValueChange = viewModel::searchFileLibrary,
                    placeholder = if (state.fileLibraryStatus == "DELETED") "筛选我的回收站" else "搜索可访问文件（至少 2 字）",
                    enabled = !state.fileWorkspace.writing,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    trailing = if (state.fileLibrarySearching) ({
                        CircularProgressIndicator(Modifier.padding(end = 8.dp).size(18.dp), strokeWidth = 2.dp)
                    }) else null,
                )
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    fileLocationFilters().forEach { option ->
                        FilterChip(
                            selected = state.fileLibraryLocation == option.first,
                            onClick = { viewModel.selectFileLibraryLocation(option.first) },
                            label = { Text(option.second) },
                        )
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    fileSortOptions().forEach { option ->
                        FilterChip(sort == option.first, { sort = option.first }, label = { Text(option.second) })
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
        val visibleFiles = sortFiles(
            filterFilesByLocation(state.fileLibrary, state.fileLibraryLocation), sort,
        )
        val workspaceSummary = fileWorkspaceSummary(visibleFiles, state.fileLibraryLocation, sort)
        val guidance = fileSearchGuidance(state.fileLibraryQuery, visibleFiles, state.fileLibraryStatus,
            sourceHasFiles = state.fileLibrary.isNotEmpty(), location = state.fileLibraryLocation)
        if (state.fileWorkspace.loading) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Column
        }
        if (state.fileWorkspace.error != null || state.fileWorkspace.versionsError != null || state.fileWorkspace.writeBlocked) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                OutlinedButton(viewModel::loadFileLibrary, enabled = !state.fileWorkspace.writing) { Text("重新加载列表") }
            }
            return@Column
        }
        if (guidance != null) {
            EmptyState(guidance.first, guidance.second, Modifier.weight(1f))
            return@Column
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                HaoChatHeroCard(
                    eyebrow = if (state.fileLibraryStatus == "AVAILABLE") "受控文件" else "文件回收站",
                    title = "${workspaceSummary.visibleCount} 个文件",
                    supportingText = "${workspaceSummary.locationLabel} · ${workspaceSummary.sortLabel} · ${formatBytes(workspaceSummary.totalBytes)}",
                    icon = Icons.Default.Security,
                )
            }
            item {
                Text(if (state.fileLibraryStatus == "AVAILABLE") "仅显示当前账号有权查看的文件"
                    else "仅显示当前账号有恢复权限的已删除文件",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
            }
            items(visibleFiles, key = { it.id }) {
                file ->
                HaoChatCard(
                    onClick = if (state.fileLibraryStatus == "AVAILABLE" && !state.fileWorkspace.writing && !state.fileWorkspace.writeBlocked) ({
                        viewModel.openLibraryFile(file.id)
                    }) else null,
                ) {
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        headlineContent = { Text(file.displayName, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                        supportingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 3.dp)) {
                                Text("${formatBytes(file.sizeBytes)} · v${file.currentVersion}", fontSize = 12.sp)
                                HaoChatStatusBadge(fileLocationLabel(file.locationCode), modifier = Modifier.padding(start = 6.dp))
                            }
                        },
                        leadingContent = {
                            Surface(shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.primaryContainer) {
                                Icon(fileMediaIcon(file.mediaType), null, Modifier.padding(10.dp),
                                    tint = MaterialTheme.colorScheme.primary)
                            }
                        },
                        trailingContent = {
                            if (state.fileLibraryStatus == "DELETED" && file.canRestore) {
                                TextButton({ viewModel.restoreLibraryFile(file.id) }, enabled = state.fileWorkspace.canWrite) { Text("恢复") }
                            } else if (state.fileLibraryStatus == "AVAILABLE") {
                                Icon(Icons.Default.ChevronRight, "查看文件详情", tint = MaterialTheme.colorScheme.outline)
                            }
                        },
                    )
                }
            }
        }
    }
}


@Composable
internal fun FileLibraryDetail(
    file: SecureFile,
    versions: List<FileVersion>,
    versionsLoading: Boolean,
    versionsError: String?,
    enabled: Boolean,
    onRetryVersions: () -> Unit,
    onPreview: () -> Unit,
    onDownload: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onSend: () -> Unit,
    onUploadVersion: () -> Unit,
    onRestoreVersion: (FileVersion) -> Unit,
    onOpenDocumentCenter: () -> Unit,
    modifier: Modifier,
    onInternalPreview: (() -> Unit)? = null,
) {
    var versionFilter by remember(file.id) { mutableStateOf("ALL") }
    var comparing by remember(file.id, versions, versionsLoading, versionsError, file.permissions) { mutableStateOf(false) }
    val visibleVersions = remember(versions, versionFilter) { filterFileVersions(versions, versionFilter) }
    val versionSummary = remember(versions) { fileVersionSummary(versions) }
    LazyColumn(
        modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
        Card(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)) {
                    Icon(fileMediaIcon(file.mediaType), null, Modifier.padding(14.dp).size(34.dp),
                        tint = MaterialTheme.colorScheme.primary)
                }
                Column(Modifier.padding(start = 14.dp).weight(1f)) {
                    Text(file.displayName, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                        maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Text("${formatBytes(file.sizeBytes)} · ${file.mediaType}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                    if (file.locationCode.isNotBlank()) {
                        Text(fileLocationLabel(file.locationCode), color = MaterialTheme.colorScheme.primary,
                            fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp))
                    }
                }
            }
        }
        HaoChatSectionHeader("访问权限", subtitle = "每项操作均由服务端单独授权并记录")
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(file.permissions.sorted().joinToString(" · ") { filePermissionLabel(it) })
            }
        }
        if (file.isNativeDocument()) {
            HaoChatSectionHeader("在线文档", subtitle = "正文编辑和历史恢复请在文档中心操作")
            Button(onOpenDocumentCenter, Modifier.fillMaxWidth(), enabled = enabled) { Text("打开文档中心") }
            Text("进入后选择相应文档，按当前权限查看或编辑。此处仅展示版本元数据。",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (file.canPreviewInternally() && onInternalPreview != null) {
            Button(onInternalPreview, Modifier.fillMaxWidth(), enabled = enabled) {
                Text("应用内预览")
            }
        }
        if (file.canOpenExternalViewer() || "DOWNLOAD" in file.permissions) {
            HaoChatSectionHeader("主要操作", subtitle = "仅显示当前账号获准执行的动作")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (file.canOpenExternalViewer()) {
                    Button(onPreview, Modifier.weight(1f), enabled = enabled) { Text("外部预览") }
                }
                if ("DOWNLOAD" in file.permissions) {
                    OutlinedButton(onDownload, Modifier.weight(1f), enabled = enabled) {
                        Text(if (file.isNativeDocument()) "保存文档数据" else "另存为")
                    }
                }
            }
        }
        if (!file.isNativeDocument() && "PREVIEW" in file.permissions) {
            Text(if (file.canPreviewInternally() && onInternalPreview != null)
                "应用内查看使用独立预览权限。外部打开和另存为需另行授权。"
                else if (file.canOpenExternalViewer()) "外部预览会把获准副本交给所选应用，服务端仍检查外部打开策略。"
                else "当前仅允许应用内预览，不能交给外部应用。此页未提供该格式的内置预览器。",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (file.isNativeDocument() && "DOWNLOAD" in file.permissions) {
            Text("保存的是 JSON 文档数据，不是 Office 或 PDF 文件。",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (file.canUploadBinaryVersion()) {
            OutlinedButton(onUploadVersion, Modifier.fillMaxWidth(), enabled = enabled) {
                Icon(Icons.Default.UploadFile, null)
                Spacer(Modifier.width(8.dp))
                Text("上传新版本")
            }
            Text("新版本须与当前文件扩展名一致，单个文件不超过 10 MB。",
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (file.canCopyBinary() || setOf("RENAME", "MOVE", "FORWARD", "DELETE").any(file.permissions::contains)) {
            HaoChatSectionHeader("更多操作", subtitle = "变更与流转操作保留原有权限边界")
        }
        if ("RENAME" in file.permissions) {
            OutlinedButton(onRename, Modifier.fillMaxWidth(), enabled = enabled) { Text("重命名") }
        }
        if ("MOVE" in file.permissions) {
            OutlinedButton(onMove, Modifier.fillMaxWidth(), enabled = enabled) { Text("移动位置") }
        }
        if (file.canCopyBinary()) {
            OutlinedButton(onCopy, Modifier.fillMaxWidth(), enabled = enabled) { Text("创建副本") }
        }
        if ("FORWARD" in file.permissions) {
            OutlinedButton(onSend, Modifier.fillMaxWidth(), enabled = enabled) {
                Icon(Icons.AutoMirrored.Filled.Send, null)
                Spacer(Modifier.width(8.dp))
                Text("发送到会话")
            }
        }
        if ("DELETE" in file.permissions) {
            OutlinedButton(onDelete, Modifier.fillMaxWidth(), enabled = enabled,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                Text("移入回收站")
            }
        }
        Text("外部预览和另存为均由服务端动作权限、策略与短时票据控制。",
            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp))
        }
        if (file.canReadVersions()) {
            item {
                HorizontalDivider(Modifier.padding(vertical = 20.dp))
                HaoChatSectionHeader("版本历史", subtitle = "版本链不可变，恢复会创建一个新的最新版本")
                Card(Modifier.fillMaxWidth().padding(top = 10.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(Modifier.padding(14.dp)) {
                        Text("当前 v${file.currentVersion}",
                            fontWeight = FontWeight.SemiBold)
                        Text("可见 ${versionSummary.visibleVersions} 个 · ${if (file.isNativeDocument()) "直接保存" else "直接上传"} ${versionSummary.originalVersions} 个 · " +
                            "恢复生成 ${versionSummary.restoredVersions} 个",
                            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (!versionsLoading && versionsError == null && versions.none { it.versionNo == file.currentVersion }) {
                    Text("当前版本尚未包含在可见历史中，可刷新核对。", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (com.haochat.mobile.files.defaultVersionPair(file, versions) != null) {
                    OutlinedButton({ comparing = true }, enabled = enabled && !versionsLoading && versionsError == null) {
                        Text("比较版本信息")
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 10.dp).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    fileVersionFilters().forEach { option ->
                        FilterChip(versionFilter == option.first, { versionFilter = option.first },
                            label = { Text(option.second) })
                    }
                }
                if (versionsLoading) {
                    CircularProgressIndicator(Modifier.padding(24.dp))
                } else if (versionsError != null) {
                    Text(versionsError, color = MaterialTheme.colorScheme.error)
                    TextButton(onRetryVersions, enabled = enabled) { Text("重试版本历史") }
                } else if (versions.isEmpty()) {
                    Text("暂无可见版本", color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 18.dp))
                }
            }
            items(visibleVersions, key = { it.versionNo }) { version ->
                val current = version.versionNo == file.currentVersion
                Card(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                    ListItem(
                        headlineContent = { Text("v${version.versionNo}${if (current) " · 当前" else ""}") },
                        supportingContent = {
                            Column {
                                Text(fileVersionSourceLabel(version, file.isNativeDocument()))
                                Text(fileVersionDescription(version), fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        },
                        trailingContent = {
                            if (!current && file.canRestoreVersion()) {
                                TextButton({ onRestoreVersion(version) }, enabled = enabled) { Text("恢复") }
                            }
                        },
                    )
                }
            }
        }
    }
    if (comparing && file.canReadVersions() && !versionsLoading && versionsError == null) {
        FileVersionComparisonDialog(file, versions) { comparing = false }
    }
}

internal fun fileVersionDescription(version: FileVersion): String {
    val source = version.sourceVersion?.let { " · 恢复自 v$it" }.orEmpty()
    return "${formatBytes(version.sizeBytes)} · ${EventTime.SHORT.display(version.createdAt)}$source"
}

internal fun fileVersionSourceLabel(version: FileVersion, nativeDocument: Boolean = false): String =
    version.sourceVersion?.let { "由 v$it 恢复生成" } ?: if (nativeDocument) "直接保存版本" else "直接上传版本"

internal fun fileVersionSummary(versions: List<FileVersion>): FileVersionSummary = FileVersionSummary(
    currentVersion = versions.maxOfOrNull { it.versionNo },
    visibleVersions = versions.size,
    originalVersions = versions.count { it.sourceVersion == null },
    restoredVersions = versions.count { it.sourceVersion != null },
)

internal fun fileMessageAccessLabel(previewSupported: Boolean, permissions: Set<String>): String = when {
    previewSupported && "PREVIEW" in permissions && "DOWNLOAD" in permissions -> "可安全预览 · 可另存为"
    previewSupported && "PREVIEW" in permissions -> "仅可安全预览"
    "DOWNLOAD" in permissions -> "仅可另存为"
    else -> "当前无可执行的文件操作"
}

internal fun secureFileTypeLabel(mediaType: String): String = when {
    mediaType.equals("application/pdf", ignoreCase = true) -> "PDF"
    mediaType.startsWith("image/", ignoreCase = true) -> "图片"
    mediaType.startsWith("text/", ignoreCase = true) -> "文本"
    else -> "文件"
}

internal fun fileVersionFilters(): List<Pair<String, String>> = listOf(
    "ALL" to "全部版本", "RESTORED" to "恢复版本", "ORIGINAL" to "直接上传",
)

internal fun filterFileVersions(versions: List<FileVersion>, filter: String): List<FileVersion> = versions.filter {
    when (filter) {
        "RESTORED" -> it.sourceVersion != null
        "ORIGINAL" -> it.sourceVersion == null
        else -> true
    }
}

internal fun fileLibrarySubtitle(files: List<FileLibraryItem>): String =
    if (files.isEmpty()) "受控预览与下载" else "${files.size} 个可用文件"

internal fun fileSearchGuidance(
    query: String,
    files: List<FileLibraryItem>,
    status: String = "AVAILABLE",
    sourceHasFiles: Boolean = files.isNotEmpty(),
    location: String = "ALL",
): Pair<String, String>? = when {
    query.length == 1 -> "继续输入" to "至少输入 2 个字符后搜索"
    files.isEmpty() && sourceHasFiles && location != "ALL" ->
        "此位置暂无文件" to "可切换其他位置查看；这里是分类筛选，不是目录树"
    files.isEmpty() && query.isNotEmpty() -> "未找到文件" to "请尝试其他文件名或关键字"
    files.isEmpty() && status == "DELETED" -> "回收站为空" to "已删除且有恢复权限的文件会显示在这里"
    files.isEmpty() -> "暂无可用文件" to "你有权查看的企业文件会显示在这里"
    else -> null
}

internal fun fileLocationFilters(): List<Pair<String, String>> = listOf(
    "ALL" to "全部", "PERSONAL" to "个人", "TEAM" to "团队", "CHAT" to "会话",
)

internal fun filterFilesByLocation(files: List<FileLibraryItem>, location: String): List<FileLibraryItem> {
    if (location == "ALL") return files
    return files.filter { file ->
        when (location) {
            "PERSONAL" -> file.locationCode in setOf("PERSONAL", "MY_FILES")
            "CHAT" -> file.locationCode in setOf("CHAT", "CONVERSATION")
            else -> file.locationCode == location
        }
    }
}

internal fun fileSortOptions(): List<Pair<String, String>> = listOf(
    "NEWEST" to "最新", "NAME" to "名称", "SIZE" to "大小",
)

internal fun sortFiles(files: List<FileLibraryItem>, sort: String): List<FileLibraryItem> = when (sort) {
    "NAME" -> files.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.displayName })
    "SIZE" -> files.sortedByDescending { it.sizeBytes }
    else -> files.sortedByDescending { it.createdAt }
}

internal fun fileWorkspaceSummary(
    files: List<FileLibraryItem>,
    location: String,
    sort: String,
): FileWorkspaceSummary = FileWorkspaceSummary(
    visibleCount = files.size,
    totalBytes = files.sumOf { it.sizeBytes.coerceAtLeast(0) },
    locationLabel = when (location) {
        "ALL" -> "全部位置"
        "PERSONAL" -> "个人文件"
        "TEAM" -> "团队文件"
        "CHAT" -> "会话文件"
        else -> location
    },
    sortLabel = fileSortOptions().firstOrNull { it.first == sort }?.second ?: sort,
)

internal fun fileLocationLabel(location: String): String = when (location) {
    "MY_FILES", "PERSONAL" -> "个人文件"
    "CONVERSATION", "CHAT" -> "会话文件"
    "TEAM" -> "团队文件"
    "APPROVAL" -> "审批附件"
    else -> location
}


@Composable
private fun FileLocationDialog(
    title: String,
    currentName: String?,
    currentLocation: String,
    onDismiss: () -> Unit,
    onConfirm: (String?, String) -> Unit,
) {
    var name by remember(currentName) { mutableStateOf(currentName.orEmpty()) }
    var location by remember(currentLocation) {
        mutableStateOf(if (currentLocation in setOf("PERSONAL", "TEAM", "CHAT")) currentLocation else "PERSONAL")
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (currentName != null) {
                    OutlinedTextField(name, { name = it.take(255) }, Modifier.fillMaxWidth(),
                        label = { Text("副本名称") }, singleLine = true)
                }
                Text("目标位置", fontWeight = FontWeight.SemiBold)
                listOf("PERSONAL" to "个人文件", "TEAM" to "团队文件", "CHAT" to "会话文件").forEach { option ->
                    Row(
                        Modifier.fillMaxWidth().clickable { location = option.first }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(location == option.first, { location = option.first })
                        Text(option.second)
                    }
                }
                Text(if (currentName == null) "移动会改变文件分类，但不会改变版本或权限。"
                    else "副本会成为你拥有的独立文件，并保留来源版本的审计关系。",
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            Button({ onConfirm(currentName?.let { name.trim() }, location) },
                enabled = currentName == null || name.isNotBlank()) { Text("确认") }
        },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

@Composable
private fun FileConversationPicker(
    fileName: String,
    conversations: List<Conversation>,
    groups: List<GroupConversation>,
    onDismiss: () -> Unit,
    onSend: (ForwardRecipient) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var targetType by remember { mutableStateOf("ALL") }
    var pendingTarget by remember { mutableStateOf<ForwardRecipient?>(null) }
    val targets = remember(conversations, groups, query, targetType) {
        (conversations.map { it.recipient() } + groups.map { it.recipient() }).filter {
            (targetType == "ALL" || (targetType == "GROUP") == it.key.group) &&
                (it.title.contains(query.trim(), true) || it.organization?.contains(query.trim(), true) == true)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("发送文件") },
        text = {
            Column {
                Text(fileName, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.primary)
                OutlinedTextField(query, { query = it.take(80) }, Modifier.fillMaxWidth().padding(vertical = 10.dp),
                    placeholder = { Text("搜索会话") }, leadingIcon = { Icon(Icons.Default.Search, null) },
                    singleLine = true)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    conversationTargetFilters().forEach { option ->
                        FilterChip(targetType == option.first, { targetType = option.first },
                            label = { Text(option.second) })
                    }
                }
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(targets, key = { it.key.slot }) { target ->
                        ListItem(
                            headlineContent = { Text(target.title) },
                            supportingContent = {
                                Text(target.destinationLabel(), color = if (target.external || !target.available)
                                    MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                            },
                            leadingContent = { Icon(if (target.key.group) Icons.Default.Group else Icons.Default.Person, null) },
                            modifier = Modifier.clickable(enabled = target.available) { pendingTarget = target },
                        )
                    }
                    if (targets.isEmpty()) item { Text("没有匹配的可见会话", Modifier.padding(16.dp)) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
    pendingTarget?.let { target ->
        val valid = target.available && target in targets
        AlertDialog(
            onDismissRequest = { pendingTarget = null },
            title = { Text("确认发送文件？") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("将「$fileName」发送到「${target.title}」")
                    Text(target.destinationLabel(), fontWeight = FontWeight.SemiBold)
                    if (target.external) Text("对方是外部联系人或访客，请确认允许对外发送此文件。",
                        color = MaterialTheme.colorScheme.error)
                    Text("服务端将核对成员资格和转发权限，并向会话成员授予受控访问。")
                    if (!valid) Text("目标已变化，请重新选择", color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                Button({ pendingTarget = null; onSend(target) }, enabled = valid) {
                    Text(if (target.external) "确认对外发送" else "确认发送")
                }
            },
            dismissButton = { TextButton({ pendingTarget = null }) { Text("返回") } },
        )
    }
}

internal data class ConversationTarget(
    val id: String,
    val group: Boolean,
    val title: String,
    val memberCount: Int? = null,
)

internal fun conversationTargetFilters(): List<Pair<String, String>> = listOf(
    "ALL" to "全部", "DIRECT" to "单聊", "GROUP" to "群聊",
)

internal fun conversationTargets(
    conversations: List<Conversation>,
    groups: List<GroupConversation>,
    query: String,
    filter: String,
): List<ConversationTarget> {
    val keyword = query.trim()
    return (conversations.map { ConversationTarget(it.id, false, it.title) } +
        groups.map { ConversationTarget(it.id, true, it.title, it.memberCount) })
        .filter { target ->
            (filter == "ALL" || filter == "GROUP" && target.group || filter == "DIRECT" && !target.group) &&
                (keyword.isEmpty() || target.title.contains(keyword, ignoreCase = true))
        }
}

internal fun filePermissionLabel(permission: String): String = when (permission) {
    "VIEW", "VIEW_METADATA" -> "查看元数据"
    "PREVIEW" -> "预览"
    "DOWNLOAD" -> "下载"
    "EDIT", "EDIT_CONTENT" -> "编辑内容"
    "CREATE_VERSION" -> "上传版本"
    "VERSION_READ" -> "查看历史版本"
    "VERSION_RESTORE" -> "恢复历史版本"
    "RENAME" -> "重命名"
    "MOVE" -> "移动"
    "COPY" -> "复制"
    "FORWARD" -> "转发"
    "SHARE" -> "分享"
    "DELETE" -> "删除"
    "RESTORE" -> "恢复"
    "MANAGE_PERMISSIONS" -> "管理权限"
    "PURGE" -> "彻底删除"
    else -> permission
}

@Composable
private fun RenameFileDialog(currentName: String, onDismiss: () -> Unit, onRename: (String) -> Unit) {
    var name by remember(currentName) { mutableStateOf(currentName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("重命名文件") },
        text = {
            OutlinedTextField(name, { name = it.take(255) }, Modifier.fillMaxWidth(),
                label = { Text("文件名") }, singleLine = true, supportingText = { Text("${name.length}/255") })
        },
        confirmButton = {
            Button({ onRename(name) }, enabled = name.isNotBlank() && name.trim() != currentName) { Text("保存") }
        },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}

internal fun fileMediaIcon(mediaType: String): ImageVector = when {
    mediaType.startsWith("image/") -> Icons.Default.Image
    mediaType == "application/pdf" -> Icons.Default.PictureAsPdf
    else -> Icons.Default.Description
}
