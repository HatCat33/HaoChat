package com.haochat.mobile.document

import com.haochat.mobile.model.DocumentContent
import com.haochat.mobile.model.DocumentSummary
import com.haochat.mobile.network.jsonObjectToMap
import com.haochat.mobile.network.mapToJson
import com.haochat.mobile.ui.DocumentCenterItemUi
import com.haochat.mobile.ui.DocumentSaveState
import com.haochat.mobile.ui.NativeDocumentEditorState
import com.haochat.mobile.ui.NativeDocumentKind
import java.util.UUID
import org.json.JSONObject

internal fun documentItem(document: DocumentSummary) = with(document) {
    DocumentCenterItemUi(id, displayName, kind, currentVersion, sensitivity, spaceType, favorite,
        status == "DELETED", "PREVIEW" in permissions,
        permissions.containsAll(setOf("EDIT_CONTENT", "CREATE_VERSION", "PREVIEW")),
        "DOWNLOAD" in permissions, "RESTORE" in permissions, permissions)
}

internal fun documentEditor(item: DocumentCenterItemUi, content: DocumentContent): NativeDocumentEditorState {
    require(item.id == content.fileId && item.kind == content.kind)
    return NativeDocumentEditorState(item.id, item.name, NativeDocumentKind.valueOf(content.kind), content.version,
        editable = item.canEdit, canRename = item.canEdit && "RENAME" in item.permissions,
        canRestoreVersion = item.canEdit && "VERSION_RESTORE" in item.permissions).withBody(content.content)
}

internal fun NativeDocumentEditorState.withBody(body: Map<String, Any?>): NativeDocumentEditorState {
    fun strings(value: Any?) = (value as? List<*>)?.map { it?.toString().orEmpty() }.orEmpty()
    return copy(blocks = strings(body["blocks"]), columns = strings(body["columns"]),
        rows = (body["rows"] as? List<*>)?.map { strings(it) }.orEmpty())
}

internal fun NativeDocumentEditorState.body(): Map<String, Any?> = when (kind) {
    NativeDocumentKind.HAOCHAT_RICH_TEXT -> mapOf("blocks" to blocks)
    NativeDocumentKind.HAOCHAT_TABLE -> mapOf("columns" to columns, "rows" to rows)
}

internal fun NativeDocumentEditorState.changed(content: Boolean) = copy(
    revision = revision + 1, bodyChanged = bodyChanged || content, saveState = DocumentSaveState.DIRTY,
    commandId = UUID.randomUUID().toString(), conflictMessage = null, draftRecovered = false,
)

internal fun NativeDocumentEditorState.acknowledge(submitted: NativeDocumentEditorState, version: Int,
    savedTitle: String): NativeDocumentEditorState {
    if (fileId != submitted.fileId || baseVersion != submitted.baseVersion) return this
    val newer = revision != submitted.revision
    return copy(baseVersion = version, originalTitle = savedTitle, title = if (newer) title else savedTitle,
        savingVersion = false, bodyChanged = newer && body() != submitted.body(),
        saveState = if (newer) DocumentSaveState.DIRTY else DocumentSaveState.SAVED,
        draftRecovered = false, conflictMessage = null, commandId = UUID.randomUUID().toString())
}

internal data class Recovery(val version: Int, val title: String?, val body: Map<String, Any?>,
    val draftKey: String? = null) {
    fun encode(): String = JSONObject().put("version", version).put("title", title)
        .put("body", mapToJson(body)).put("draftKey", draftKey).toString()

    companion object {
        fun decode(raw: String): Recovery = with(JSONObject(raw)) {
            Recovery(getInt("version"), if (isNull("title")) null else getString("title"),
                jsonObjectToMap(getJSONObject("body")), opt("draftKey") as? String)
        }
    }
}
