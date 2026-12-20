package com.haochat.mobile.document

import com.haochat.mobile.ui.DocumentSaveState
import com.haochat.mobile.ui.NativeDocumentEditorState

/** Editor history deliberately excludes permissions, write tokens and server version metadata. */
internal data class DocumentFrame(
    val title: String,
    val blocks: List<String>,
    val columns: List<String>,
    val rows: List<List<String>>,
) {
    fun applyTo(editor: NativeDocumentEditorState) = editor.copy(
        title = if (editor.canRename) title else editor.title, blocks = blocks, columns = columns, rows = rows,
    )

    fun estimate(): Long = title.length.toLong() + blocks.sumOf { it.length.toLong() + 1 } +
        columns.sumOf { it.length.toLong() + 1 } + rows.sumOf { row -> row.sumOf { it.length.toLong() + 1 } }
}

internal fun NativeDocumentEditorState.frame() = DocumentFrame(title, blocks, columns, rows)

internal class DocumentHistory(private val maxSteps: Int = 24, private val limit: Long = 2_100_000L) {
    private data class Entry(val frame: DocumentFrame, val cost: Long)
    private val past = ArrayDeque<Entry>()
    private val future = ArrayDeque<Entry>()
    val canUndo get() = past.isNotEmpty()
    val canRedo get() = future.isNotEmpty()

    fun clear() {
        past.clear()
        future.clear()
    }

    fun record(frame: DocumentFrame) {
        future.clear()
        push(past, frame)
    }

    fun move(current: DocumentFrame, redo: Boolean): DocumentFrame? {
        val source = if (redo) future else past
        val entry = source.removeLastOrNull() ?: return null
        push(if (redo) past else future, current)
        return entry.frame
    }

    private fun push(stack: ArrayDeque<Entry>, frame: DocumentFrame) {
        if (stack.lastOrNull()?.frame == frame) return
        stack.addLast(Entry(frame, frame.estimate()))
        while (stack.size > maxSteps || stack.sumOf { it.cost } > limit) stack.removeFirst()
    }
}

data class DocumentReview(val latest: Boolean, val version: Int?, val preview: NativeDocumentEditorState? = null,
    val error: String? = null, val cloud: NativeDocumentEditorState? = null)

internal enum class Resolution { LATEST, MINE, CLOUD }

/** Rebase is explicit: it changes only the local draft and never calls a save or restore endpoint. */
internal fun NativeDocumentEditorState.resolveAgainst(
    latest: NativeDocumentEditorState,
    keepMine: Boolean,
): NativeDocumentEditorState {
    require(saveState == DocumentSaveState.CONFLICT && fileId != null && latest.fileId == fileId && kind == latest.kind)
    require(latest.baseVersion >= baseVersion && latest.editable)
    if (!keepMine) return latest
    val local = if (bodyChanged) frame().applyTo(latest) else latest
    val titleToKeep = if (latest.canRename && title != originalTitle) title else latest.title
    val different = local.body() != latest.body()
    if (!different && titleToKeep == latest.title) return latest
    return local.copy(title = titleToKeep, revision = revision).changed(different)
}
