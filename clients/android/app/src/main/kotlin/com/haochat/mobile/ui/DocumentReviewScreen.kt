package com.haochat.mobile.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.haochat.mobile.document.DocumentReview
import com.haochat.mobile.document.Resolution

internal fun reviewDifferences(local: NativeDocumentEditorState, remote: NativeDocumentEditorState): Int {
    require(local.fileId == remote.fileId && local.kind == remote.kind)
    fun count(a: List<*>, b: List<*>) = (0 until maxOf(a.size, b.size)).count { a.getOrNull(it) != b.getOrNull(it) }
    return when (local.kind) {
        NativeDocumentKind.HAOCHAT_RICH_TEXT -> count(local.blocks, remote.blocks)
        NativeDocumentKind.HAOCHAT_TABLE -> count(local.columns, remote.columns) + count(local.rows, remote.rows)
    }
}

@Composable
internal fun DocumentReviewScreen(
    editor: NativeDocumentEditorState,
    review: DocumentReview,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onResolve: (Resolution) -> Unit,
    onRestore: (Int) -> Unit,
) {
    BackHandler(onBack = onBack)
    val preview = review.preview
    var tab by remember(review) { mutableStateOf(Resolution.LATEST) }
    var changesOnly by remember(review) { mutableStateOf(false) }
    var confirm by remember(review) { mutableStateOf<ReviewChoice?>(null) }
    Column(Modifier.fillMaxSize().navigationBarsPadding().padding(horizontal = 16.dp)) {
        HaoChatDetailTopBar(if (review.latest) "核对最新版本" else "历史版本 · v${review.version}", onBack)
        when {
            review.error != null -> {
                Text(review.error, color = MaterialTheme.colorScheme.error)
                TextButton(onRetry) { Text("重新读取") }
            }
            preview == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
            else -> {
                val shown = when (tab) {
                    Resolution.LATEST -> preview
                    Resolution.MINE -> editor
                    Resolution.CLOUD -> review.cloud ?: preview
                }
                val other = if (tab == Resolution.MINE) preview else editor
                val differences = remember(shown, other) { reviewDifferences(shown, other) }
                val unit = if (editor.kind == NativeDocumentKind.HAOCHAT_TABLE) "处列名或行" else "个段落"
                val comparison = if (tab == Resolution.MINE) "正式版" else "本机内容"
                val titleChange = if (shown.title != other.title) " · 标题不同" else ""
                Text("与$comparison 按位置比较 · $differences $unit 不同$titleChange",
                    style = MaterialTheme.typography.labelLarge)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(changesOnly, { changesOnly = !changesOnly }, { Text("只看差异") })
                    FilterChip(tab == Resolution.LATEST, { tab = Resolution.LATEST }, { Text("正式版 v${preview.baseVersion}") })
                    FilterChip(tab == Resolution.MINE, { tab = Resolution.MINE }, { Text(if (review.latest) "我的修改" else "当前内容") })
                    review.cloud?.let { cloud ->
                        FilterChip(tab == Resolution.CLOUD, { tab = Resolution.CLOUD }, { Text("云草稿 · 基于 v${cloud.baseVersion}") })
                    }
                }
                Text(shown.title, style = MaterialTheme.typography.titleMedium, maxLines = 2)
                key(tab) {
                    if (changesOnly) DocumentDifferenceList(shown, other, comparison, Modifier.weight(1f))
                    else ReadOnlyDocument(shown, other, Modifier.weight(1f))
                }
                if (review.latest) {
                    if (review.cloud != null) Text("另有本人云端草稿，选择后不会自动发布。",
                        style = MaterialTheme.typography.bodySmall)
                    when (tab) {
                        Resolution.LATEST -> Button({ confirm = ReviewChoice.LATEST }, Modifier.fillMaxWidth()) { Text("使用最新正式版") }
                        Resolution.MINE -> Button({ confirm = ReviewChoice.MINE }, Modifier.fillMaxWidth()) { Text("保留我的修改并继续编辑") }
                        Resolution.CLOUD -> Button({ confirm = ReviewChoice.CLOUD }, Modifier.fillMaxWidth()) { Text("载入云端草稿") }
                    }
                } else if (editor.canRestoreVersion && preview.canRestoreVersion && editor.editable &&
                    editor.baseVersion != preview.baseVersion && tab == Resolution.LATEST) {
                    Button({ confirm = ReviewChoice.RESTORE }, Modifier.fillMaxWidth(),
                        enabled = !editor.bodyChanged && editor.title == editor.originalTitle && !editor.savingVersion &&
                            !editor.draftRecovered && editor.saveState != DocumentSaveState.CONFLICT) { Text("恢复为新版本") }
                }
            }
        }
    }
    confirm?.let { choice ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(choice.title) },
            text = { Text(choice.description) },
            confirmButton = {
                Button({
                    confirm = null
                    when (choice) {
                        ReviewChoice.RESTORE -> review.version?.let(onRestore)
                        ReviewChoice.LATEST -> onResolve(Resolution.LATEST)
                        ReviewChoice.MINE -> onResolve(Resolution.MINE)
                        ReviewChoice.CLOUD -> onResolve(Resolution.CLOUD)
                    }
                }) { Text("确认") }
            },
            dismissButton = { TextButton({ confirm = null }) { Text("返回核对") } },
        )
    }
}

private enum class ReviewChoice(val title: String, val description: String) {
    LATEST("载入最新正式版？", "将放弃编辑器中的修改。此前已保存的恢复草稿仍可能在下次打开时提示。"),
    MINE("基于新版本继续编辑？", "保留本机修改过的整份正文，不自动合并。自动保存将替换本人云端草稿。请核对后再手动保存正式版。"),
    CLOUD("载入云端草稿？", "放弃编辑器中的修改，将云端草稿整份载入最新版本，不自动合并。请核对后手动保存。"),
    RESTORE("恢复这个历史版本？", "将以所选内容创建一个新版本，原有历史仍可查看。"),
}

@Composable
private fun ReadOnlyDocument(
    shown: NativeDocumentEditorState,
    other: NativeDocumentEditorState,
    modifier: Modifier,
) {
    val table = shown.kind == NativeDocumentKind.HAOCHAT_TABLE
    val scroll = rememberScrollState()
    val layout = if (table) modifier.horizontalScroll(scroll).width((48 + 156 * shown.columns.size).dp)
        else modifier.fillMaxWidth()
    LazyColumn(layout, contentPadding = PaddingValues(vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (table) {
            item {
                Row {
                    Spacer(Modifier.width(48.dp))
                    shown.columns.forEachIndexed { index, title ->
                        Text(title, Modifier.width(156.dp).padding(8.dp), fontWeight = FontWeight.SemiBold,
                            color = if (title != other.columns.getOrNull(index)) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
            itemsIndexed(shown.rows) { index, row ->
                Row {
                    Text("${index + 1}", Modifier.width(48.dp).padding(8.dp))
                    row.forEachIndexed { column, value ->
                        ReviewText(value, value != other.rows.getOrNull(index)?.getOrNull(column), Modifier.width(156.dp))
                    }
                }
            }
        } else {
            itemsIndexed(shown.blocks) { index, block ->
                ReviewText(block, block != other.blocks.getOrNull(index), Modifier.fillMaxWidth())
            }
            if (shown.blocks.isEmpty()) item { Text("空白文档") }
        }
    }
}

@Composable
private fun ReviewText(text: String, changed: Boolean, modifier: Modifier) {
    Surface(modifier, shape = MaterialTheme.shapes.small,
        color = if (changed) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface) {
        Text(text, Modifier.padding(8.dp))
    }
}
