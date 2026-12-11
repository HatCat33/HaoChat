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
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.haochat.sync.StreamLimitExceededException
import com.haochat.sync.copyLimited
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter



@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FileLibraryCenter(state: MainUiState, viewModel: MainViewModel) {
    BackHandler(onBack = viewModel::closeFileLibrary)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingDownload by remember { mutableStateOf<PendingDownload?>(null) }
    var renameFile by remember { mutableStateOf<SecureFile?>(null) }
    var deleteFile by remember { mutableStateOf<SecureFile?>(null) }
    var moveFile by remember { mutableStateOf<SecureFile?>(null) }
    var copyFile by remember { mutableStateOf<SecureFile?>(null) }
    var sendFile by remember { mutableStateOf<SecureFile?>(null) }
    var restoreVersion by remember { mutableStateOf<FileVersion?>(null) }
    val uploadLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        val type = context.contentResolver.getType(uri) ?: "application/octet-stream"
                        val name = queryDisplayName(context, uri)
                        val bytes = context.contentResolver.openInputStream(uri)?.use(::readLimited)
                            ?: error("无法读取所选文件")
                        Triple(name, type, bytes)
                    }
                }.onSuccess { (name, type, bytes) -> viewModel.uploadLibraryFile(name, type, bytes) }
                    .onFailure { viewModel.showError(it.message ?: "无法读取所选文件") }
            }
        }
    }
    val versionUploadLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val file = state.selectedLibraryFile
        if (uri != null && file != null) {
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        val type = context.contentResolver.getType(uri) ?: "application/octet-stream"
                        val name = queryDisplayName(context, uri)
                        val bytes = context.contentResolver.openInputStream(uri)?.use(::readLimited)
                            ?: error("无法读取所选文件")
                        Triple(name, type, bytes)
                    }
                }.onSuccess { (name, type, bytes) ->
                    viewModel.uploadLibraryFileVersion(file.id, name, type, bytes)
                }.onFailure { viewModel.showError(it.message ?: "无法读取所选文件") }
            }
        }
    }
    val downloadLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result: ActivityResult ->
        val pending = pendingDownload
        val uri = result.data?.data
        if (result.resultCode == android.app.Activity.RESULT_OK && pending != null && uri != null) {
            scope.launch {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use {
                        viewModel.writeFileContent(pending.fileId, "DOWNLOAD", it, MAX_DOWNLOAD_BYTES)
                    } ?: error("无法写入所选位置")
                }.onFailure {
                    runCatching { context.contentResolver.delete(uri, null, null) }
                    viewModel.showError(it.message ?: "文件保存失败")
                }
            }
        }
        pendingDownload = null
    }
    Surface(Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                HaoChatDetailTopBar(
                    title = if (state.selectedLibraryFile == null) "安全文件" else "文件详情",
                    onBack = viewModel::closeFileLibrary,
                    subtitle = "细粒度权限与受控访问",
                ) {
                        if (state.selectedLibraryFile == null) {
                            if (state.fileLibraryStatus == "AVAILABLE") {
                                IconButton({ uploadLauncher.launch(arrayOf("*/*")) }) {
                                    Icon(Icons.Default.UploadFile, "上传文件")
                                }
                            }
                            IconButton(viewModel::loadFileLibrary) { Icon(Icons.Default.Refresh, "刷新文件") }
                        }
                }
            },
        ) { padding ->
            state.selectedLibraryFile?.let { file ->
                FileLibraryDetail(
                    file,
                    versions = state.fileVersions,
                    versionsLoading = state.fileVersionsLoading,
                    onPreview = { scope.launch { previewFile(context, viewModel, file.id) } },
                    onDownload = {
                        pendingDownload = PendingDownload(file.id, file.displayName, file.mediaType)
                        downloadLauncher.launch(
                            Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                                .setType(file.mediaType).putExtra(Intent.EXTRA_TITLE, file.displayName),
                        )
                    },
                    onRename = { renameFile = file },
                    onDelete = { deleteFile = file },
                    onMove = { moveFile = file },
                    onCopy = { copyFile = file },
                    onSend = { sendFile = file },
                    onUploadVersion = { versionUploadLauncher.launch(arrayOf("*/*")) },
                    onRestoreVersion = { restoreVersion = it },
                    modifier = Modifier.padding(padding),
                )
            } ?: FileLibraryList(state, viewModel, Modifier.padding(padding))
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
        ) { targetId, group ->
            sendFile = null
            viewModel.sendLibraryFile(file.id, targetId, group)
        }
    }
    restoreVersion?.let { version ->
        val file = state.selectedLibraryFile
        AlertDialog(
            onDismissRequest = { restoreVersion = null },
            title = { Text("恢复 v${version.versionNo}？") },
            text = { Text("系统会把该历史内容创建为新的最新版本，已有版本和审计记录不会被覆盖。") },
            confirmButton = {
                Button({
                    restoreVersion = null
                    if (file != null) viewModel.restoreLibraryFileVersion(file.id, version.versionNo)
                }) { Text("确认恢复") }
            },
            dismissButton = { TextButton({ restoreVersion = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun FileLibraryList(state: MainUiState, viewModel: MainViewModel, modifier: Modifier) {
    var sort by rememberSaveable(state.fileLibraryStatus) { mutableStateOf("NEWEST") }
    Column(modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = if (state.fileLibraryStatus == "AVAILABLE") 0 else 1) {
            Tab(state.fileLibraryStatus == "AVAILABLE", { viewModel.selectFileLibraryStatus("AVAILABLE") },
                text = { Text("可用文件") })
            Tab(state.fileLibraryStatus == "DELETED", { viewModel.selectFileLibraryStatus("DELETED") },
                text = { Text("回收站") })
        }
        OutlinedTextField(
            value = state.fileLibraryQuery,
            onValueChange = viewModel::searchFileLibrary,
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            label = { Text("搜索文件") },
            placeholder = { Text("至少输入 2 个字符") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = {
                if (state.fileLibrarySearching) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            },
            singleLine = true,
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
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            fileSortOptions().forEach { option ->
                FilterChip(sort == option.first, { sort = option.first }, label = { Text(option.second) })
            }
        }
        val visibleFiles = sortFiles(
            filterFilesByLocation(state.fileLibrary, state.fileLibraryLocation), sort,
        )
        val workspaceSummary = fileWorkspaceSummary(visibleFiles, state.fileLibraryLocation, sort)
        val guidance = fileSearchGuidance(state.fileLibraryQuery, visibleFiles, state.fileLibraryStatus,
            sourceHasFiles = state.fileLibrary.isNotEmpty(), location = state.fileLibraryLocation)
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
            items(visibleFiles, key = { it.id }) { file ->
            Card(
                Modifier.fillMaxWidth().then(if (state.fileLibraryStatus == "AVAILABLE")
                    Modifier.clickable { viewModel.openLibraryFile(file.id) } else Modifier),
                shape = RoundedCornerShape(HaoChatDimensions.cardRadius),
            ) {
                ListItem(
                    headlineContent = { Text(file.displayName, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    supportingContent = {
                        Column {
                            Text("${formatBytes(file.sizeBytes)} · v${file.currentVersion}")
                            Text(fileLocationLabel(file.locationCode), fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.primary)
                        }
                    },
                    leadingContent = {
                        Surface(shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)) {
                            Icon(fileMediaIcon(file.mediaType), null, Modifier.padding(10.dp),
                                tint = MaterialTheme.colorScheme.primary)
                        }
                    },
                    trailingContent = {
                        if (state.fileLibraryStatus == "DELETED" && file.canRestore) {
                            TextButton({ viewModel.restoreLibraryFile(file.id) }) { Text("恢复") }
                        } else if (state.fileLibraryStatus == "AVAILABLE") {
                            Icon(Icons.Default.ChevronRight, "查看文件详情")
                        }
                    },
                )
            }
        }
        }
    }
}


@Composable
private fun FileLibraryDetail(
    file: SecureFile,
    versions: List<FileVersion>,
    versionsLoading: Boolean,
    onPreview: () -> Unit,
    onDownload: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onSend: () -> Unit,
    onUploadVersion: () -> Unit,
    onRestoreVersion: (FileVersion) -> Unit,
    modifier: Modifier,
) {
    var versionFilter by remember(file.id) { mutableStateOf("ALL") }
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
        if (file.previewSupported && "PREVIEW" in file.permissions || "DOWNLOAD" in file.permissions) {
            HaoChatSectionHeader("主要操作", subtitle = "仅显示当前账号获准执行的动作")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (file.previewSupported && "PREVIEW" in file.permissions) {
                    Button(onPreview, Modifier.weight(1f)) { Text("安全预览") }
                }
                if ("DOWNLOAD" in file.permissions) {
                    OutlinedButton(onDownload, Modifier.weight(1f)) { Text("另存为") }
                }
            }
        }
        if ("EDIT_CONTENT" in file.permissions && "CREATE_VERSION" in file.permissions) {
            OutlinedButton(onUploadVersion, Modifier.fillMaxWidth()) {
                Icon(Icons.Default.UploadFile, null)
                Spacer(Modifier.width(8.dp))
                Text("上传新版本")
            }
            Text("新版本须与当前文件扩展名一致，单个文件不超过 10 MB。",
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (setOf("RENAME", "MOVE", "COPY", "FORWARD", "DELETE").any(file.permissions::contains)) {
            HaoChatSectionHeader("更多操作", subtitle = "变更与流转操作保留原有权限边界")
        }
        if ("RENAME" in file.permissions) {
            OutlinedButton(onRename, Modifier.fillMaxWidth()) { Text("重命名") }
        }
        if ("MOVE" in file.permissions) {
            OutlinedButton(onMove, Modifier.fillMaxWidth()) { Text("移动位置") }
        }
        if ("COPY" in file.permissions) {
            OutlinedButton(onCopy, Modifier.fillMaxWidth()) { Text("创建副本") }
        }
        if ("FORWARD" in file.permissions) {
            OutlinedButton(onSend, Modifier.fillMaxWidth()) {
                Icon(Icons.AutoMirrored.Filled.Send, null)
                Spacer(Modifier.width(8.dp))
                Text("发送到会话")
            }
        }
        if ("DELETE" in file.permissions) {
            OutlinedButton(onDelete, Modifier.fillMaxWidth(),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                Text("移入回收站")
            }
        }
        Text("预览和另存为均由服务端动作权限与短时票据控制。",
            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp))
        }
        if ("VIEW_METADATA" in file.permissions || "VIEW" in file.permissions) {
            item {
                HorizontalDivider(Modifier.padding(vertical = 20.dp))
                HaoChatSectionHeader("版本历史", subtitle = "版本链不可变，恢复会创建一个新的最新版本")
                Card(Modifier.fillMaxWidth().padding(top = 10.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(Modifier.padding(14.dp)) {
                        Text(versionSummary.currentVersion?.let { "当前 v$it" } ?: "当前版本待读取",
                            fontWeight = FontWeight.SemiBold)
                        Text("可见 ${versionSummary.visibleVersions} 个 · 直接上传 ${versionSummary.originalVersions} 个 · " +
                            "恢复生成 ${versionSummary.restoredVersions} 个",
                            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    fileVersionFilters().forEach { option ->
                        FilterChip(versionFilter == option.first, { versionFilter = option.first },
                            label = { Text(option.second) })
                    }
                }
                if (versionsLoading) {
                    CircularProgressIndicator(Modifier.padding(24.dp))
                } else if (versions.isEmpty()) {
                    Text("暂无可见版本", color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 18.dp))
                }
            }
            items(visibleVersions, key = { it.versionNo }) { version ->
                val current = version.versionNo == versions.maxOfOrNull { it.versionNo }
                Card(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                    ListItem(
                        headlineContent = { Text("v${version.versionNo}${if (current) " · 当前" else ""}") },
                        supportingContent = {
                            Column {
                                Text(fileVersionSourceLabel(version))
                                Text(fileVersionDescription(version), fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        },
                        trailingContent = {
                            if (!current && "CREATE_VERSION" in file.permissions) {
                                TextButton({ onRestoreVersion(version) }) { Text("恢复") }
                            }
                        },
                    )
                }
            }
        }
    }
}

internal fun fileVersionDescription(version: FileVersion): String {
    val source = version.sourceVersion?.let { " · 恢复自 v$it" }.orEmpty()
    return "${formatBytes(version.sizeBytes)} · ${formatFileTime(version.createdAt)}$source"
}

internal fun fileVersionSourceLabel(version: FileVersion): String =
    version.sourceVersion?.let { "由 v$it 恢复生成" } ?: "直接上传版本"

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

private fun formatFileTime(raw: String): String = runCatching {
    DateTimeFormatter.ofPattern("M月d日 HH:mm").format(Instant.parse(raw).atZone(ZoneId.systemDefault()))
}.getOrDefault(raw)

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
    onSend: (String, Boolean) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var targetType by remember { mutableStateOf("ALL") }
    var pendingTarget by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val targets = remember(conversations, groups, query, targetType) {
        conversationTargets(conversations, groups, query, targetType)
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
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    conversationTargetFilters().forEach { option ->
                        FilterChip(targetType == option.first, { targetType = option.first },
                            label = { Text(option.second) })
                    }
                }
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(targets, key = { "${it.group}:${it.id}" }) { target ->
                        ListItem(
                            headlineContent = { Text(target.title) },
                            supportingContent = { Text(if (target.group) "内部群 · ${target.memberCount ?: 0} 人" else "单聊") },
                            leadingContent = { Icon(if (target.group) Icons.Default.Group else Icons.Default.Person, null) },
                            modifier = Modifier.clickable { pendingTarget = target.id to target.group },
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
        val title = (conversations.firstOrNull { !target.second && it.id == target.first }?.title
            ?: groups.firstOrNull { target.second && it.id == target.first }?.title).orEmpty()
        AlertDialog(
            onDismissRequest = { pendingTarget = null },
            title = { Text("确认发送文件？") },
            text = { Text("将“$fileName”发送到“$title”。服务端会重新校验成员资格与转发权限，并向会话成员授予受控访问。") },
            confirmButton = { Button({ pendingTarget = null; onSend(target.first, target.second) }) { Text("确认发送") } },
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
