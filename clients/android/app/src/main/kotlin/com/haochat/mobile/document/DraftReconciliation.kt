package com.haochat.mobile.document

import com.haochat.mobile.network.DocumentDraft
import com.haochat.mobile.ui.NativeDocumentEditorState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Null is unknown (including legacy drafts); only an observed absence authorizes an empty key. */
internal data class DraftSnapshot(val cloud: Recovery?, val key: String?) {
    fun candidate(editor: NativeDocumentEditorState, local: Recovery?): Recovery? {
        val pending = local?.takeIf {
            it.body != editor.body() || editor.canRename && it.title != null && it.title != editor.title
        }
        return pending ?: cloud?.takeIf { it.body != editor.body() }
    }

    fun matches(draft: Recovery): Boolean = key != null && (draft.draftKey == key ||
        cloud != null && cloud.version == draft.version && cloud.body == draft.body)

    companion object {
        val unknown = DraftSnapshot(null, null)
        fun observed(draft: DocumentDraft?): DraftSnapshot = if (draft == null) DraftSnapshot(null, "")
            else DraftSnapshot(Recovery(draft.version, null, draft.content, draft.key), draft.key)
    }
}

internal fun NativeDocumentEditorState.fromCloud(cloud: NativeDocumentEditorState): NativeDocumentEditorState {
    require(editable && fileId == cloud.fileId && kind == cloud.kind && baseVersion >= cloud.baseVersion)
    return if (body() == cloud.body()) this else withBody(cloud.body()).changed(true)
}

internal suspend fun persistRecovery(editor: NativeDocumentEditorState, draftKey: String?,
    write: suspend (String) -> Unit): Boolean = try {
    val raw = withContext(Dispatchers.Default) {
        Recovery(editor.baseVersion, editor.title, editor.body(), draftKey).encode()
    }
    if (raw.length > 350_000) false else {
        write(raw)
        true
    }
} catch (cancel: CancellationException) {
    throw cancel
} catch (_: Exception) {
    false
}
