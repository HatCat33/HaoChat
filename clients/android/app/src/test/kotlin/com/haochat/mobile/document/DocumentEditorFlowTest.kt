package com.haochat.mobile.document

import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.Session
import com.haochat.mobile.network.HaoChatApi
import com.haochat.mobile.security.SessionStore
import com.haochat.mobile.ui.DocumentCenterItemUi
import com.haochat.mobile.ui.DocumentSaveState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Test
import kotlin.test.*

class DocumentEditorFlowTest {
    private val actor = Session("tenant", "me", "测试", "MEMBER", "session", "refresh",
        "2030-01-01T00:00:00Z", "2030-01-03T00:00:00Z")
    private val store = object : SessionStore {
        override fun load() = actor
        override fun save(session: Session) = Unit
        override fun clear() = Unit
    }
    private val server = MockWebServer().apply { start() }
    private val api = HaoChatApi(server.url("/").toString(), "test", "editor", store, OkHttpClient())
    private val state = MutableStateFlow(MainUiState(session = actor, documentCenterOpen = true))
    private val item = DocumentCenterItemUi("one", "标题", "HAOCHAT_RICH_TEXT", 3, "INTERNAL", "PERSONAL",
        false, false, true, true, false, false, setOf("PREVIEW", "EDIT_CONTENT", "CREATE_VERSION", "RENAME"))
    private var reads = 0
    private var cached: String? = null
    private var rejectWrite = false
    private val partition = object : EditorDraftStorage {
        override suspend fun read(): String? { reads++; return cached }
        override suspend fun write(raw: String?) {
            check(!rejectWrite)
            cached = raw
        }
    }

    private fun CoroutineScope.editor() = DocumentEditorController(api, this, state,
        { account, id -> assertSame(actor, account); assertEquals("one", id); partition }, { throw it }, {})

    private fun reply(json: String, status: Int = 200) {
        server.enqueue(MockResponse().setResponseCode(status).setHeader("Content-Type", "application/json").setBody(json))
    }

    private fun openResponses(rights: Set<String> = item.permissions) {
        reply("""{"id":"one","displayName":"标题","mediaType":"application/json","sizeBytes":123,
            "permissions":${org.json.JSONArray(rights)},"currentVersion":3}""")
        if ("PREVIEW" in rights) reply("""{"fileId":"one","version":3,"kind":"HAOCHAT_RICH_TEXT",
            "content":{"blocks":["正式"]},"etag":"hash","savedAt":"now"}""")
    }

    private suspend fun loaded() = withTimeout(5000) { state.first { it.documentEditor != null } }.documentEditor!!

    @After fun stop() = server.shutdown()

    @Test fun revokedEditPermissionDoesNotReadEitherPrivateDraft() = runBlocking {
        openResponses(setOf("PREVIEW"))
        val controller = editor()
        controller.open(item)
        val shown = loaded()
        assertFalse(shown.editable)
        assertFalse(shown.canRename)
        assertEquals(listOf("正式"), shown.blocks)
        assertEquals(0, reads)
        assertEquals(2, server.requestCount)
        controller.write()
        assertEquals(2, server.requestCount)
    }

    @Test fun losingPreviewStopsBeforeContentAndRemovesStaleRecovery() = runBlocking {
        openResponses(setOf("RENAME"))
        cached = "old"
        val controller = editor()
        controller.open(item)
        withTimeout(5000) { state.first { it.documentError != null } }
        kotlinx.coroutines.yield()
        assertNull(state.value.documentEditor)
        assertNull(cached)
        assertEquals(0, reads)
        assertEquals(1, server.requestCount)
    }

    @Test fun sameVersionOtherDeviceRequiresReviewBeforePublishing() = runBlocking {
        cached = Recovery(3, "本机", mapOf("blocks" to listOf("原稿")), "previous").encode()
        val cloud = """{"fileId":"one","baseVersion":3,"content":{"blocks":["另一设备"]},"idempotencyKey":"latest"}"""
        repeat(2) { openResponses(); reply(cloud) }
        val controller = editor()
        controller.open(item)
        assertTrue(loaded().draftRecovered)
        controller.recover()
        assertEquals(DocumentSaveState.CONFLICT, loaded().saveState)
        controller.write()
        assertEquals(3, server.requestCount)
        controller.review()
        val review = withTimeout(5000) { state.first { it.documentReview?.preview != null } }.documentReview!!
        assertEquals(listOf("另一设备"), review.cloud?.blocks)
        controller.resolve(Resolution.CLOUD)
        assertEquals(listOf("另一设备"), loaded().blocks)
        assertEquals("标题", loaded().title)
        assertEquals(6, server.requestCount)
        reply("""{"fileId":"one","version":4,"kind":"HAOCHAT_RICH_TEXT","content":{"blocks":["另一设备"]},
            "etag":"hash","savedAt":"now"}""")
        controller.write()
        withTimeout(5000) { state.first { it.documentEditor?.baseVersion == 4 } }
        repeat(6) { server.takeRequest() }
        val request = server.takeRequest()
        assertEquals("/api/v1/documents/one/save", request.path)
        assertEquals("latest", JSONObject(request.body.readUtf8()).getString("expectedDraftKey"))
        assertNull(cached)
    }

    @Test fun hiddenDocumentOnDraftReadRevokesBeforeUsingLocalRecovery() = runBlocking {
        openResponses()
        reply("""{"code":"RESOURCE_NOT_FOUND","message":"FILE_NOT_FOUND: 文件不存在"}""", 404)
        cached = Recovery(3, "原稿", mapOf("blocks" to listOf("旧内容")), "old").encode()
        val controller = editor()
        controller.open(item)
        withTimeout(5000) { state.first { it.documentError != null || it.documentEditor != null } }
        kotlinx.coroutines.yield()
        assertNull(state.value.documentEditor)
        assertNull(cached)
        assertEquals(0, reads)
        assertEquals(3, server.requestCount)
    }

    @Test fun ambiguousNotFoundDuringReviewCannotAuthorizeReplacement() = runBlocking {
        openResponses()
        reply("""{"fileId":"one","baseVersion":3,"content":{"blocks":["新云稿"]},"idempotencyKey":"new"}""")
        openResponses()
        reply("{}", 404)
        cached = Recovery(3, "本机", mapOf("blocks" to listOf("旧稿")), "old").encode()
        val controller = editor()
        controller.open(item)
        assertTrue(loaded().draftRecovered)
        controller.recover()
        controller.review()
        withTimeout(5000) { state.first { it.documentEditor == null || it.documentReview?.preview != null } }
        kotlinx.coroutines.yield()
        controller.resolve(Resolution.MINE)
        controller.write()
        assertNull(state.value.documentEditor)
        assertNull(state.value.documentReview)
        assertNull(cached)
        assertEquals(6, server.requestCount)
    }

    @Test fun unavailableDraftDoesNotMeanAbsenceOrAllowPublishing() = runBlocking<Unit> {
        openResponses()
        reply("{}", 503)
        val controller = editor()
        controller.open(item)
        assertTrue(loaded().editable)
        controller.change(true) { it.copy(blocks = listOf("未核对")) }
        controller.write()
        withTimeout(5000) { state.first { it.documentEditor?.saveState == DocumentSaveState.CONFLICT } }
        assertEquals(3, server.requestCount)
        assertNotNull(cached)
    }

    private suspend fun CoroutineScope.openTable(): DocumentEditorController {
        reply("""{"id":"one","displayName":"标题","mediaType":"application/json","sizeBytes":123,
            "permissions":${org.json.JSONArray(item.permissions)},"currentVersion":3}""")
        reply("""{"fileId":"one","version":3,"kind":"HAOCHAT_TABLE",
            "content":{"columns":["项目"],"rows":[["乙"],["甲"]]},"etag":"hash","savedAt":"now"}""")
        reply("""{"code":"RESOURCE_NOT_FOUND","message":"DOCUMENT_DRAFT_NOT_FOUND: 草稿不存在"}""", 404)
        val controller = editor()
        controller.open(item.copy(kind = "HAOCHAT_TABLE"))
        loaded()
        return controller
    }

    @Test fun batchCheckedAtWriteAndUndoIsOneControllerAction() = runBlocking {
        val controller = openTable()
        val original = loaded()
        val plan = original.previewBatch(TableAction.Paste(0, 0, "新一\n新二"))
        assertTrue(controller.applyBatch(plan))
        assertEquals(plan.rows, loaded().rows)
        assertFalse(controller.applyBatch(plan))
        controller.undo()
        assertEquals(original.rows, loaded().rows)
        assertFalse(loaded().canUndo)
        assertFalse(controller.applyBatch(plan))
        controller.undo(true)
        assertEquals(plan.rows, loaded().rows)
        controller.close()
        assertEquals(3, server.requestCount)
    }

    @Test fun batchLosesPermissionBeforeConfirm() = runBlocking {
        val controller = openTable()
        val original = loaded()
        val plan = original.previewBatch(TableAction.Paste(0, 0, "新一"))
        state.value = state.value.copy(documentEditor = original.copy(editable = false))
        assertFalse(controller.applyBatch(plan))
        assertEquals(original.rows, loaded().rows)
        controller.close()
        assertEquals(3, server.requestCount)
    }

    @Test fun failedLocalSaveDoesNotDismissOrUpload() = runBlocking {
        openResponses()
        reply("""{"code":"RESOURCE_NOT_FOUND","message":"DOCUMENT_DRAFT_NOT_FOUND: 草稿不存在"}""", 404)
        val controller = editor()
        controller.open(item)
        loaded()
        controller.change(true) { it.copy(blocks = listOf("修改")) }
        rejectWrite = true
        controller.keepAndLeave()
        withTimeout(5000) { state.first { it.documentError != null } }
        assertEquals(listOf("修改"), loaded().blocks)
        assertFalse(loaded().savingVersion)
        assertEquals(3, server.requestCount)
    }
}
