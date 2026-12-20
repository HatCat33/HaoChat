package com.haochat.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.Redo
import com.haochat.mobile.document.DocumentReview
import com.haochat.mobile.document.Resolution
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.automirrored.filled.ViewQuilt
import com.haochat.mobile.model.DocumentVersion
import com.haochat.mobile.document.DocumentCatalog
import com.haochat.mobile.document.validCatalogName
import com.haochat.mobile.model.DocumentTemplate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

enum class DocumentCenterView { RECENT, MINE, GROUP, BUSINESS_SPACE, FAVORITES, TRASH, SEARCH }
enum class NativeDocumentKind { HAOCHAT_RICH_TEXT, HAOCHAT_TABLE }
enum class DocumentAction(val success: String) {
    DELETE("已移至回收站"), RESTORE("已恢复文档"), FAVORITE("已更新收藏")
}
enum class DocumentSaveState { CLEAN, DIRTY, AUTO_SAVING, CLOUD_DRAFT, SAVED, CONFLICT, OFFLINE_DRAFT, FAILED }

data class DocumentCenterItemUi(
    val id: String, val name: String, val kind: String, val version: Int, val sensitivity: String,
    val spaceLabel: String, val favorite: Boolean, val deleted: Boolean, val canPreview: Boolean,
    val canEdit: Boolean, val canDownload: Boolean, val canRestore: Boolean,
    val permissions: Set<String> = emptySet(),
)

data class NativeDocumentEditorState(
    val fileId: String?, val title: String, val kind: NativeDocumentKind, val baseVersion: Int,
    val blocks: List<String> = emptyList(), val columns: List<String> = emptyList(),
    val rows: List<List<String>> = emptyList(), val saveState: DocumentSaveState = DocumentSaveState.CLEAN,
    val draftRecovered: Boolean = false, val conflictMessage: String? = null,
    val originalTitle: String = title, val editable: Boolean = true, val canRename: Boolean = false,
    val canRestoreVersion: Boolean = false, val revision: Long = 0, val savingVersion: Boolean = false,
    val bodyChanged: Boolean = false, val commandId: String = java.util.UUID.randomUUID().toString(),
    val canUndo: Boolean = false, val canRedo: Boolean = false,
)

data class DocumentScopeUi(val id: String, val label: String)

fun documentCenterGuidance(view: DocumentCenterView, scopeId: String?, query: String): String? = when {
    (view == DocumentCenterView.GROUP || view == DocumentCenterView.BUSINESS_SPACE) && scopeId == null ->
        "请先选择一个服务端授权范围"
    view == DocumentCenterView.SEARCH && query.trim().length < 2 -> "请输入至少 2 个字符进行服务端授权搜索"
    else -> null
}

fun documentCenterEmptyMessage(view: DocumentCenterView): String = when (view) {
    DocumentCenterView.SEARCH -> "没有找到你有权访问的文档"
    DocumentCenterView.TRASH -> "回收站暂无可恢复文档"
    else -> "暂无授权文档"
}

fun documentPrimaryAction(item: DocumentCenterItemUi): String = when {
    item.deleted && item.canRestore -> "恢复"
    item.deleted -> "查看信息"
    item.canEdit -> "编辑"
    item.canPreview -> "预览"
    item.canDownload -> "文件详情"
    else -> "查看信息"
}

fun validateNativeDocument(state: NativeDocumentEditorState): String? = when (state.kind) {
    NativeDocumentKind.HAOCHAT_RICH_TEXT -> when {
        state.blocks.size > 500 -> "富文本段落不能超过 500 个"
        state.blocks.any { it.length > 10_000 } -> "单个段落内容过长"
        else -> null
    }
    NativeDocumentKind.HAOCHAT_TABLE -> when {
        state.columns.isEmpty() -> "表格至少需要一列"
        state.columns.size > 50 -> "表格列数不能超过 50"
        state.columns.any { it.isBlank() || it.length > 200 } -> "列名不能为空且不能超过 200 个字符"
        state.rows.size > 5_000 -> "表格行数不能超过 5000"
        state.rows.any { it.size != state.columns.size } -> "表格行列结构不一致"
        state.rows.any { row -> row.any { it.length > 10_000 } } -> "单元格内容不能超过 10000 个字符"
        else -> null
    }
}

fun tableEditorText(columns: List<String>, rows: List<List<String>>): String =
    (listOf(columns) + rows).joinToString("\n") { row -> row.joinToString("\t") }

fun parseTableEditorText(value: String): Pair<List<String>, List<List<String>>> {
    val lines = value.replace("\r\n", "\n").replace('\r', '\n').split("\n")
    val columns = lines.firstOrNull()?.split("\t") ?: emptyList()
    val rows = lines.drop(1).map { it.split("\t") }
    return columns to rows
}

private data class NewDocument(val table: Boolean, val template: DocumentTemplate? = null)

@Composable
internal fun DocumentCenterScreen(
    view: DocumentCenterView,
    items: List<DocumentCenterItemUi>,
    catalog: DocumentCatalog,
    canCreateTemplate: Boolean,
    writing: Boolean,
    onRetryResources: () -> Unit,
    onRetryList: () -> Unit,
    selectedScopeId: String?,
    selectedFolderId: String?,
    query: String,
    loading: Boolean,
    resourcesLoading: Boolean,
    error: String?,
    notice: String?,
    onViewChange: (DocumentCenterView) -> Unit,
    onScopeChange: (String) -> Unit,
    onFolderChange: (String?) -> Unit,
    onQueryChange: (String) -> Unit,
    onOpen: (DocumentCenterItemUi) -> Unit,
    onCreate: (String, Boolean, DocumentTemplate?) -> Unit,
    onCreateFolder: (String) -> Unit,
    onCreateTemplate: (String, Boolean) -> Unit,
    onAction: (DocumentCenterItemUi, DocumentAction) -> Unit,
    onBack: () -> Unit,
    writeBlocked: Boolean = false,
) {
    BackHandler(onBack = onBack)
    val folders = catalog.folders
    val scopes = catalog.scopes(view)
    val templates = catalog.templates
    val target = catalog.destination(view, selectedScopeId, selectedFolderId)
    val ready = !loading && !resourcesLoading && !writing && !writeBlocked
    var selection by remember(view, items) { mutableStateOf<DocumentCenterItemUi?>(null) }
    var confirm by remember(view, items) { mutableStateOf<DocumentAction?>(null) }
    selection?.takeIf { it in items && ready }?.let { file ->
        val action = confirm
        val dismiss = { selection = null; confirm = null }
        AlertDialog(onDismissRequest = dismiss, title = { Text(file.name) }, text = {
            Column {
                when (action) {
                    DocumentAction.DELETE -> Text("移至回收站后，协作者将无法继续使用这份文档。")
                    DocumentAction.RESTORE -> Text("将文档恢复到原位置，访问权限由企业当前策略决定。")
                    else -> {
                        Text("${file.spaceLabel} · v${file.version} · ${file.sensitivity}")
                        if (file.deleted && file.canRestore) TextButton({ confirm = DocumentAction.RESTORE }) { Text("恢复") }
                        if (!file.deleted) {
                            if ("VIEW_METADATA" in file.permissions) TextButton({ onAction(file, DocumentAction.FAVORITE); dismiss() }) {
                                Text(if (file.favorite) "取消收藏" else "添加收藏")
                            }
                            if ("DELETE" in file.permissions) TextButton({ confirm = DocumentAction.DELETE }) { Text("移至回收站") }
                        }
                    }
                }
            }
        }, confirmButton = {
            if (action != null) Button({ onAction(file, action); dismiss() }, enabled = !loading) {
                Text(if (action == DocumentAction.DELETE) "确认移至回收站" else "确认恢复")
            }
        }, dismissButton = { TextButton(dismiss) { Text("关闭") } })
    }
    var createMenu by remember(view, target) { mutableStateOf(false) }
    var create by remember(view, target) { mutableStateOf<NewDocument?>(null) }
    var folderDialog by remember { mutableStateOf(false) }
    var folderName by remember { mutableStateOf("") }
    var templateDialog by remember { mutableStateOf(false) }
    var templateName by remember { mutableStateOf("") }
    var templateIsTable by remember { mutableStateOf(false) }
    val guidance = documentCenterGuidance(view, selectedScopeId, query)
    create?.let { draft ->
        var title by remember(draft) { mutableStateOf(draft.template?.let { "${it.name} 副本" }.orEmpty()) }
        AlertDialog(onDismissRequest = { create = null }, title = { Text(if (draft.table) "新建表格" else "新建文档") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("保存位置：${target?.label ?: "目标不可用"}")
                draft.template?.let { Text("使用模板：${it.name}", style = MaterialTheme.typography.bodySmall) }
                OutlinedTextField(title, { title = it.take(255) }, singleLine = true, label = { Text("标题") },
                    supportingText = { Text("最多 255 字，不能包含路径分隔符") })
            } },
            confirmButton = { Button({ create = null; onCreate(title.trim(), draft.table, draft.template) },
                enabled = ready && target != null && validCatalogName(title, 255)) { Text("创建并打开") } },
            dismissButton = { TextButton({ create = null }) { Text("取消") } })
    }
    if (folderDialog) AlertDialog(
        onDismissRequest = { folderDialog = false },
        title = { Text("新建个人文件夹") },
        text = { OutlinedTextField(folderName, { folderName = it }, label = { Text("文件夹名称") },
            singleLine = true, supportingText = { Text("最多 160 字，不能包含 / 或 \\") }) },
        confirmButton = { TextButton({ onCreateFolder(folderName); folderName = ""; folderDialog = false },
            enabled = ready && validCatalogName(folderName)) { Text("创建") } },
        dismissButton = { TextButton({ folderDialog = false }) { Text("取消") } },
    )
    if (templateDialog && canCreateTemplate) AlertDialog(
        onDismissRequest = { templateDialog = false },
        title = { Text("创建原生模板") },
        text = { Column {
            OutlinedTextField(templateName, { templateName = it }, label = { Text("模板名称") }, singleLine = true)
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(!templateIsTable, { templateIsTable = false }); Text("富文本")
                Spacer(Modifier.width(12.dp))
                RadioButton(templateIsTable, { templateIsTable = true }); Text("基础表格")
            }
            Text("创建权限由服务端企业角色策略决定。", style = MaterialTheme.typography.bodySmall)
        } },
        confirmButton = { TextButton({ onCreateTemplate(templateName, templateIsTable); templateName = "";
            templateDialog = false }, enabled = ready && validCatalogName(templateName)) { Text("创建") } },
        dismissButton = { TextButton({ templateDialog = false }) { Text("取消") } },
    )
    Scaffold(floatingActionButton = { Box {
        if (target != null && guidance == null && ready) {
            FloatingActionButton(onClick = { createMenu = true }) { Icon(Icons.Default.Add, "新建文档") }
        }
        DropdownMenu(expanded = createMenu, onDismissRequest = { createMenu = false }) {
            DropdownMenuItem(text = { Text("富文本文档") }, onClick = { createMenu = false; create = NewDocument(false) })
            DropdownMenuItem(text = { Text("基础表格") }, onClick = { createMenu = false; create = NewDocument(true) })
            if (templates.isNotEmpty()) HorizontalDivider()
            templates.forEach { template -> DropdownMenuItem(
                text = { Text("从模板：${template.name}") },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.ViewQuilt, null) },
                onClick = { createMenu = false; create = NewDocument(template.kind == "HAOCHAT_TABLE", template) },
            ) }
        }
    } }) { padding ->
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(padding)) {
            HaoChatDetailTopBar("文档", onBack)
            Surface(color = MaterialTheme.colorScheme.surface) {
                Column {
                    ScrollableTabRow(
                        selectedTabIndex = view.ordinal,
                        containerColor = MaterialTheme.colorScheme.surface,
                        edgePadding = 12.dp,
                    ) { DocumentCenterView.entries.forEach { tab ->
                        Tab(selected = tab == view, enabled = !writing, onClick = { onViewChange(tab) }, text = { Text(when(tab){
                            DocumentCenterView.RECENT->"最近";DocumentCenterView.MINE->"我的";DocumentCenterView.GROUP->"群文件";
                            DocumentCenterView.BUSINESS_SPACE->"业务空间";DocumentCenterView.FAVORITES->"收藏";
                            DocumentCenterView.TRASH->"回收站";DocumentCenterView.SEARCH->"搜索"}) })
                    } }
                    if (view == DocumentCenterView.MINE || view == DocumentCenterView.RECENT) {
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton({ folderDialog = true }, enabled = ready) {
                                Icon(Icons.Default.FolderOpen, "创建个人文件夹")
                                Spacer(Modifier.width(6.dp))
                                Text("文件夹")
                            }
                            if (canCreateTemplate) OutlinedButton({ templateDialog = true }, enabled = ready) {
                                Icon(Icons.AutoMirrored.Filled.ViewQuilt, "创建文档模板")
                                Spacer(Modifier.width(6.dp))
                                Text("模板")
                            }
                        }
                    }
                    if (view == DocumentCenterView.SEARCH) HaoChatSearchBar(
                        value = query,
                        onValueChange = onQueryChange,
                        placeholder = "搜索文档名称（至少 2 个字符）",
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                    if (view == DocumentCenterView.GROUP || view == DocumentCenterView.BUSINESS_SPACE) {
                        Text("授权范围", Modifier.padding(horizontal = 16.dp, vertical = 4.dp), fontWeight = FontWeight.SemiBold)
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            scopes.forEach { scope -> FilterChip(selectedScopeId == scope.id,
                                { onScopeChange(scope.id) }, label = { Text(scope.label) }) }
                        }
                    }
                    if (view == DocumentCenterView.MINE || view == DocumentCenterView.RECENT) {
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selectedFolderId == null, { onFolderChange(null) }, label = { Text("全部文件夹") })
                            folders.forEach { folder -> FilterChip(selectedFolderId == folder.id,
                                { onFolderChange(folder.id) }, label = { Text(folder.name) },
                                leadingIcon = { Icon(Icons.Default.Folder, null) }) }
                        }
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
            if (loading || resourcesLoading || writing) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (catalog.unavailable.isNotEmpty()) Row(Modifier.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("${catalog.unavailable.joinToString("、")} 暂不可用", Modifier.weight(1f))
                TextButton(onRetryResources, enabled = !resourcesLoading && !writing) { Text("重试") }
            }
            notice?.let { Text(it, Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                color = MaterialTheme.colorScheme.primary) }
            error?.let {
                HaoChatPermissionNotice(it, Modifier.padding(horizontal = 16.dp), title = "文档操作未完成")
                TextButton(onRetryList, enabled = !loading && !writing) { Text("刷新列表") }
            }
            if (error == null) guidance?.let { HaoChatPermissionNotice(it, Modifier.padding(16.dp), title = "需要选择") }
            if (ready && error == null && guidance == null && items.isEmpty()) EmptyState(
                documentCenterEmptyMessage(view),
                if (view == DocumentCenterView.SEARCH) "请调整关键词；权限不足的文档不会显示。"
                else "创建原生 HaoChat 文档，或切换其他空间与筛选。",
            ) else if (guidance == null) LazyColumn(contentPadding = PaddingValues(start = 14.dp, top = 12.dp,
                end = 14.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(items,key={it.id}) { item -> HaoChatCard(onClick = if (ready) ({
                    if (item.deleted || (!item.canPreview && !item.canDownload)) {
                        selection = item
                        if (item.deleted && item.canRestore) confirm = DocumentAction.RESTORE
                    } else onOpen(item)
                }) else null) {
                    Row(Modifier.fillMaxWidth().padding(14.dp),verticalAlignment=Alignment.CenterVertically) {
                        Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                            Icon(if(item.kind=="FOLDER") Icons.Default.Folder else if(item.deleted) Icons.Default.Restore else Icons.Default.Description, null,
                                Modifier.padding(9.dp), tint = MaterialTheme.colorScheme.primary)
                        }
                        Column(Modifier.weight(1f).padding(horizontal=12.dp)) {
                            Text(item.name,fontWeight=FontWeight.SemiBold)
                            Text("${item.spaceLabel} · v${item.version} · ${item.sensitivity}",style=MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        HaoChatStatusBadge(documentPrimaryAction(item))
                        IconButton({ selection = item }, enabled = ready) { Icon(Icons.Default.MoreVert, "${item.name} 的更多操作") }
                    }
                } }
            }
        }
    }
}

@Composable
internal fun NativeDocumentEditor(
    state: NativeDocumentEditorState, versions: List<DocumentVersion>, onBack: () -> Unit,
    onTitleChange: (String) -> Unit, onBlocksChange: (List<String>) -> Unit,
    onBatch: (com.haochat.mobile.document.TablePlan) -> Boolean,
    onTableChange: (List<String>, List<List<String>>) -> Unit, onSave: () -> Unit,
    onRecoverDraft: () -> Unit, onRestoreVersion: (Int) -> Unit,
    onUndo: (Boolean) -> Unit, review: DocumentReview?, onReview: (Int?) -> Unit,
    onDismissReview: () -> Unit, onResolve: (Resolution) -> Unit,
    onKeepAndLeave: () -> Unit, onStartFresh: () -> Unit,
    notice: String? = null,
) {
    if (review != null) {
        DocumentReviewScreen(state, review, onDismissReview, { onReview(review.version) }, onResolve) { version ->
            onDismissReview()
            onRestoreVersion(version)
        }
        return
    }
    var leave by remember(state.fileId) { mutableStateOf(false) }
    val changed = state.bodyChanged || state.title != state.originalTitle
    var ignoreDraft by remember(state.fileId) { mutableStateOf(false) }
    val back = { if (changed || state.savingVersion) leave = true else onBack() }
    BackHandler(onBack = back)
    if (leave) AlertDialog(onDismissRequest = { leave = false }, title = { Text("离开编辑器？") },
        text = { Text(if (state.savingVersion) "正在保存，请稍候。" else "修改尚未发布为正式版本，离开可能丢失未保存的内容。") },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                if (changed) TextButton({ leave = false; onKeepAndLeave() }, enabled = !state.savingVersion) {
                    Text("保存到本机并离开 · 24 小时")
                }
                TextButton(onBack, enabled = !state.savingVersion) { Text(if (changed) "不再保存，直接离开" else "离开") }
                TextButton({ leave = false }) { Text("继续编辑") }
            }
        })
    if (ignoreDraft) AlertDialog(onDismissRequest = { ignoreDraft = false }, title = { Text("从正式版本开始编辑？") },
        text = { Text("后续修改可能替换本机与本人云端草稿，未合并的内容将丢失。") },
        confirmButton = { TextButton({ ignoreDraft = false; onStartFresh() }) { Text("从正式版开始") } },
        dismissButton = { TextButton({ ignoreDraft = false }) { Text("返回") } })
    val canEdit = state.editable && !state.savingVersion && !state.draftRecovered && state.saveState != DocumentSaveState.CONFLICT
    Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 16.dp)) {
        HaoChatDetailTopBar(if (state.editable) "编辑文档" else "只读预览", back)
        notice?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        if (state.canRename) OutlinedTextField(state.title, { onTitleChange(it.take(255)) },
            Modifier.fillMaxWidth(), label = { Text("文档标题") }, singleLine = true, readOnly = !canEdit)
        else Text(state.title, style = MaterialTheme.typography.titleLarge)
        val status = when (state.saveState) {
            DocumentSaveState.CLEAN -> "当前版本"
            DocumentSaveState.DIRTY -> "有未保存的修改"
            DocumentSaveState.AUTO_SAVING -> "正在保存…"
            DocumentSaveState.CLOUD_DRAFT -> "云端草稿已保存"
            DocumentSaveState.SAVED -> "已保存"
            DocumentSaveState.CONFLICT -> "版本冲突"
            DocumentSaveState.OFFLINE_DRAFT -> "本机草稿已保存 · 保留 24 小时"
            DocumentSaveState.FAILED -> "保存未完成"
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("v${state.baseVersion} · $status", Modifier.weight(1f).padding(vertical = 8.dp),
                style = MaterialTheme.typography.bodySmall)
            if (canEdit) {
                IconButton({ onUndo(false) }, enabled = state.canUndo && !state.savingVersion) {
                    Icon(Icons.AutoMirrored.Filled.Undo, "撤销上一步")
                }
                IconButton({ onUndo(true) }, enabled = state.canRedo && !state.savingVersion) {
                    Icon(Icons.AutoMirrored.Filled.Redo, "重做上一步")
                }
            }
            if (state.saveState == DocumentSaveState.CONFLICT) {
                TextButton({ onReview(null) }) { Text("核对最新版本") }
            }
        }
        if (state.draftRecovered) Row(Modifier.horizontalScroll(rememberScrollState())) {
            AssistChip(onClick = onRecoverDraft, label = { Text("恢复上次草稿") })
            TextButton({ ignoreDraft = true }) { Text("从正式版开始") }
        }
        state.conflictMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        DocumentStructureEditor(state, canEdit, onBlocksChange, onTableChange, onBatch, Modifier.weight(1f))
        val validation = validateNativeDocument(state)
        if (validation != null) Text(validation, color = MaterialTheme.colorScheme.error)
        if (state.editable) Button(onSave, enabled = canEdit && changed && state.title.isNotBlank() &&
            validation == null && !state.savingVersion, modifier = Modifier.fillMaxWidth()) {
            Text(if (state.bodyChanged || !changed) "保存新版本" else "保存标题")
        }
        if (versions.isNotEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("历史版本")
            versions.forEach { version ->
                AssistChip(onClick = { onReview(version.versionNo) },
                    enabled = !state.savingVersion,
                    label = { Text("v${version.versionNo} · ${EventTime.VERSION.display(version.createdAt)}") })
            }
        }
    }
}
