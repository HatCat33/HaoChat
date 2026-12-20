package com.haochat.mobile.files

import com.haochat.mobile.MainUiState
import com.haochat.mobile.messaging.recipient
import com.haochat.mobile.model.Conversation
import com.haochat.mobile.model.SecureFile
import com.haochat.mobile.model.Session
import com.haochat.mobile.network.HaoChatApi
import com.haochat.mobile.security.SessionStore
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Test
import kotlin.test.*

class FileLibraryControllerTest {
    @Test fun changedRecipientBeforeQueuedSendDoesNotStartHttpRequest() {
        val dispatcher = QueueDispatcher()
        val queued = CoroutineScope(SupervisorJob() + dispatcher)
        try {
            val controller = FileLibraryController(api, queued, state, { failures.add(it) }, {})
            val target = Conversation("x", "p", "同事", 1, 0, null, null, false, false, "")
            val source = file("FORWARD")
            state.value = MainUiState(session = account, fileLibraryOpen = true, selectedLibraryFile = source,
                conversations = listOf(target))
            controller.send(source, target.recipient())
            assertTrue(state.value.fileWorkspace.writing)
            state.value = state.value.copy(conversations = listOf(target.copy(peerBlocked = true)))
            dispatcher.drain()
            assertFalse(state.value.fileWorkspace.writing)
            assertNotNull(state.value.fileWorkspace.error)
            assertEquals(0, server.requestCount)
        } finally {
            queued.cancel()
        }
    }

    @Test fun queuedFileMutationCannotCaptureNewLoginOrWriteAfterPageBack() = runBlocking {
        for (changeAccount in listOf(false, true)) {
            val dispatcher = QueueDispatcher()
            val queued = CoroutineScope(SupervisorJob() + dispatcher)
            try {
                val controller = FileLibraryController(api, queued, state, { failures.add(it) }, {})
                state.value = MainUiState(session = account, fileLibraryOpen = true, selectedLibraryFile = file("RENAME"))
                // Bound the unfixed request so the regression records a failure instead of hanging on network I/O.
                reply("{}", 400)
                controller.rename("one", "queued.txt")
                if (changeAccount) state.value = state.value.copy(session = account.copy(accessToken = "replacement"))
                else controller.back()
                dispatcher.drain()
                withTimeout(5000) {
                    do {
                        kotlinx.coroutines.delay(20)
                        dispatcher.drain()
                    } while (queued.coroutineContext[Job]!!.children.any())
                }
                assertEquals(0, server.requestCount)
            } finally { queued.cancel(); dispatcher.drain() }
        }
    }

    private class QueueDispatcher : kotlinx.coroutines.CoroutineDispatcher() {
        private val queue = java.util.concurrent.ConcurrentLinkedQueue<Runnable>()
        override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) { queue.add(block) }
        fun drain() { while (true) (queue.poll() ?: return).run() }
    }

    private val account = Session("org", "me", "测试", "MEMBER", "session", "refresh", "2030-01-01Z", "2030-01-02Z")
    private val server = MockWebServer().apply { start() }
    private val state = MutableStateFlow(MainUiState(session = account, fileLibraryOpen = true))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val failures = mutableListOf<Throwable>()
    private val store = object : SessionStore {
        override fun load() = state.value.session
        override fun save(session: Session) { state.value = state.value.copy(session = session) }
        override fun clear() = Unit
    }
    private val api = HaoChatApi(server.url("/").toString(), "test", "files", store, OkHttpClient())
    private val files = FileLibraryController(api, scope, state, { failures.add(it) }, {})

    private fun reply(body: String, code: Int = 200, delayed: Boolean = false) {
        server.enqueue(MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json")
            .setBody(body).apply { if (delayed) setBodyDelay(200, TimeUnit.MILLISECONDS) })
    }

    private fun metadata(id: String = "one", rights: Set<String> = setOf("VIEW_METADATA")) =
        """{"id":"$id","displayName":"示例.txt","mediaType":"text/plain","sizeBytes":8,
            "permissions":${org.json.JSONArray(rights)},"currentVersion":2,"locationCode":"PERSONAL"}"""

    private fun list(id: String = "one", status: String = "AVAILABLE", name: String = "示例文件") =
        """[{"id":"$id","displayName":"$name","mediaType":"text/plain","sizeBytes":8,"status":"$status",
            "currentVersion":2,"locationCode":"PERSONAL","createdAt":"2026-12-18T00:00:00Z","canRestore":true}]"""

    private suspend fun request() = withContext(Dispatchers.IO) { server.takeRequest(5, TimeUnit.SECONDS)!! }
    private suspend fun idle() = withTimeout(5000) {
        do { scope.coroutineContext[Job]!!.children.toList().joinAll() }
        while (scope.coroutineContext[Job]!!.children.any())
    }

    @After fun stop() { scope.cancel(); server.shutdown() }

    @Test fun metadataPermissionDoesNotRequestVersionHistory() = runBlocking {
        reply(metadata())
        files.open("one")
        idle()
        assertEquals("one", state.value.selectedLibraryFile?.id)
        assertEquals(1, server.requestCount)
        assertNull(state.value.fileWorkspace.error)
        assertFalse(state.value.fileVersionsLoading)
    }

    @Test fun historyFailureKeepsMetadataAndCanRetryIndependently() = runBlocking {
        reply(metadata(rights = setOf("VIEW_METADATA", "VERSION_READ")))
        reply("{}", 503)
        files.open("one")
        idle()
        assertEquals("one", state.value.selectedLibraryFile?.id)
        assertNotNull(state.value.fileWorkspace.versionsError)
        assertNull(state.value.fileWorkspace.error)
        reply("[]")
        files.retryVersions()
        idle()
        assertNull(state.value.fileWorkspace.versionsError)
        assertEquals(3, server.requestCount)
    }

    @Test fun deniedHistoryClearsContentWithoutPretendingHistoryIsEmpty() = runBlocking {
        reply(metadata(rights = setOf("VIEW_METADATA", "VERSION_READ")))
        reply("{}", 403)
        files.open("one")
        idle()
        assertNull(state.value.selectedLibraryFile)
        assertTrue(state.value.fileVersions.isEmpty())
        assertFalse(state.value.fileVersionsLoading)
        assertNotNull(state.value.fileWorkspace.versionsError)
        reply(list("new"))
        files.refresh()
        idle()
        assertNull(state.value.fileWorkspace.versionsError)
        assertEquals("new", state.value.fileLibrary.single().id)
    }

    @Test fun lateDetailsCannotReopenAfterBack() = runBlocking {
        reply(metadata(), delayed = true)
        files.open("one")
        request()
        files.back()
        idle()
        assertNull(state.value.selectedLibraryFile)
        assertFalse(state.value.fileWorkspace.opening)
        assertTrue(failures.isEmpty())
    }

    @Test fun lateDetailsCannotEnterAnotherSession() = runBlocking {
        reply(metadata(), delayed = true)
        files.open("one")
        request()
        val next = MainUiState(session = account.copy(), fileLibraryOpen = true)
        state.value = next
        idle()
        assertSame(next, state.value)
    }

    @Test fun newerSelectionWinsOverDelayedMetadata() = runBlocking {
        reply(metadata("old"), delayed = true)
        files.open("old")
        request()
        reply(metadata("new"))
        files.open("new")
        idle()
        assertEquals("new", state.value.selectedLibraryFile?.id)
        assertTrue(failures.isEmpty())
    }

    @Test fun statusSwitchRejectsOldListAndTrashQueryDoesNotCallAvailableSearch() = runBlocking {
        reply(list("old"), delayed = true)
        files.refresh()
        request()
        reply(list("trash", "DELETED"))
        files.status("DELETED")
        idle()
        assertEquals("trash", state.value.fileLibrary.single().id)
        assertEquals("/api/v1/files?status=DELETED", request().path)
        reply(list("trash", "DELETED"))
        files.query("示例")
        idle()
        assertEquals("/api/v1/files?status=DELETED", request().path)
        assertEquals("trash", state.value.fileLibrary.single().id)
    }

    @Test fun oneCharacterQueryClearsPreviousRowsWithoutCallingApi() = runBlocking {
        reply(list())
        files.refresh()
        idle()
        files.query("示")
        idle()
        assertTrue(state.value.fileLibrary.isEmpty())
        assertFalse(state.value.fileWorkspace.loading)
        assertFalse(state.value.fileLibrarySearching)
        assertEquals(1, server.requestCount)
    }

    @Test fun successfulRenameAndFailedRefreshKeepOneSuccessfulReceipt() = runBlocking {
        state.value = state.value.copy(selectedLibraryFile = file("RENAME"))
        reply(metadata(), delayed = true)
        reply("{}", 503)
        repeat(2) { files.rename("one", "改名.txt") }
        assertTrue(state.value.fileWorkspace.writing)
        idle()
        assertEquals(2, server.requestCount)
        assertEquals("PUT", request().method)
        assertEquals("GET", request().method)
        assertEquals("文件已重命名", state.value.fileWorkspace.receipt)
        assertNotNull(state.value.fileWorkspace.error)
        assertFalse(state.value.fileWorkspace.writing)
    }

    @Test fun closingWhileWritingDoesNotReselectOrRewriteANewAccount() = runBlocking {
        state.value = state.value.copy(selectedLibraryFile = file("RENAME"))
        reply(metadata(), delayed = true)
        files.rename("one", "改名.txt")
        request()
        files.back()
        reply("[]")
        idle()
        assertNull(state.value.selectedLibraryFile)
        assertEquals("文件已重命名", state.value.fileWorkspace.receipt)
        state.value = state.value.copy(selectedLibraryFile = file("RENAME"))
        reply(metadata(), delayed = true)
        files.rename("one", "又改名.txt")
        request() // previous refresh
        request()
        val next = MainUiState(session = account.copy(), fileLibraryOpen = true)
        state.value = next
        idle()
        assertSame(next, state.value)
    }

    @Test fun writeRequiresTheSelectedResourceAndSpecificPermissions() {
        state.value = state.value.copy(selectedLibraryFile = file("VIEW_METADATA", "CREATE_VERSION"))
        files.rename("one", "名称")
        files.delete("one")
        files.restoreVersion("one", 1)
        files.move("other", "PERSONAL")
        assertEquals(0, server.requestCount)
        assertFalse(state.value.fileWorkspace.writing)
        assertFalse(file("CREATE_VERSION", "VERSION_READ").canRestoreVersion())
        assertTrue(file("CREATE_VERSION", "VERSION_READ", "VERSION_RESTORE").canRestoreVersion())
    }

    @Test fun pickerCannotWriteAfterBackReentryOrSameAccountLogin() = runBlocking {
        state.value = state.value.copy(selectedLibraryFile = file("EDIT_CONTENT", "CREATE_VERSION"))
        val guard = files.transferGuard()
        assertTrue(guard())
        files.back()
        assertFalse(guard())
        val second = files.transferGuard()
        // A real new login rotates its token; an equal copy is conflated by StateFlow.
        state.value = state.value.copy(session = account.copy(accessToken = "next-test-session"))
        assertFalse(second())
        val third = files.transferGuard()
        reply("[]")
        files.enter()
        idle()
        assertFalse(third())
    }

    @Test fun anotherAccountIsNotBlockedByAnOldAccountsPendingCommand() = runBlocking {
        state.value = state.value.copy(selectedLibraryFile = file("RENAME"))
        reply(metadata(), delayed = true)
        files.rename("one", "名称")
        request()
        state.value = MainUiState(session = account.copy(userId = "other"))
        reply("[]")
        files.enter()
        assertFalse(state.value.fileWorkspace.writing)
        idle()
        assertNull(state.value.selectedLibraryFile)
        assertNull(state.value.fileWorkspace.receipt)
        assertFalse(state.value.fileWorkspace.writing)
    }

    @Test fun unknownWriteResultCannotBeSubmittedAgainWithoutReload() = runBlocking {
        state.value = state.value.copy(selectedLibraryFile = file("RENAME"))
        reply("{}", 503)
        files.rename("one", "第一次.txt")
        idle()
        assertNotNull(state.value.fileWorkspace.error)
        reply(metadata())
        reply("[]")
        files.rename("one", "重复提交.txt")
        idle()
        assertEquals(1, server.requestCount)
    }

    @Test fun interruptedCurrentListIsNotShownAsAnEmptyReadyList() = runBlocking {
        reply(list(), delayed = true)
        files.refresh()
        request()
        scope.coroutineContext[Job]!!.children.toList().forEach { it.cancel() }
        idle()
        assertFalse(state.value.fileWorkspace.loading)
        assertNotNull(state.value.fileWorkspace.error)
        assertTrue(state.value.fileLibrary.isEmpty())
    }

    @Test fun interruptedCurrentDetailsProvideRetryInsteadOfSilentReturn() = runBlocking {
        reply(metadata(), delayed = true)
        files.open("one")
        request()
        scope.coroutineContext[Job]!!.children.toList().forEach { it.cancel() }
        idle()
        assertFalse(state.value.fileWorkspace.opening)
        assertNotNull(state.value.fileWorkspace.error)
        assertNull(state.value.selectedLibraryFile)
    }

    @Test fun interruptedCurrentHistoryKeepsMetadataButSignalsIncompleteHistory() = runBlocking {
        reply(metadata(rights = setOf("VIEW_METADATA", "VERSION_READ")))
        reply("[]", delayed = true)
        files.open("one")
        request()
        request()
        scope.coroutineContext[Job]!!.children.toList().forEach { it.cancel() }
        idle()
        assertFalse(state.value.fileVersionsLoading)
        assertNotNull(state.value.fileWorkspace.versionsError)
        assertEquals("one", state.value.selectedLibraryFile?.id)
        assertNull(state.value.fileWorkspace.error)
        assertFalse(state.value.fileWorkspace.writeBlocked)
    }

    @Test fun uncertainCommandNeedsSuccessfulReloadAndFreshSelectedMetadata() = runBlocking {
        state.value = state.value.copy(selectedLibraryFile = file("RENAME"))
        reply("{}", 503)
        files.rename("one", "未确认.txt")
        idle()
        assertTrue(state.value.fileWorkspace.writeBlocked)
        reply("{}", 503)
        files.refresh()
        idle()
        assertNull(state.value.selectedLibraryFile)
        assertFalse(state.value.fileWorkspace.canWrite)
        files.upload("test.txt", "text/plain", byteArrayOf(1))
        assertEquals(2, server.requestCount)
        reply(list())
        files.refresh()
        idle()
        assertTrue(state.value.fileWorkspace.canWrite)
        files.rename("one", "旧详情不能再写.txt")
        assertEquals(3, server.requestCount)
        reply(metadata(rights = setOf("VIEW_METADATA", "RENAME")))
        files.open("one")
        idle()
        reply(metadata())
        reply(list())
        files.rename("one", "核对后修改.txt")
        idle()
        assertEquals(6, server.requestCount)
        assertEquals("文件已重命名", state.value.fileWorkspace.receipt)
    }

    @Test fun invalidFieldCanBeCorrectedWithoutVerificationReload() = runBlocking {
        state.value = state.value.copy(selectedLibraryFile = file("RENAME"))
        reply("{}", 400)
        files.rename("one", "无效.txt")
        idle()
        assertFalse(state.value.fileWorkspace.writeBlocked)
        assertTrue(state.value.fileWorkspace.canWrite)
        reply(metadata())
        reply(list())
        files.rename("one", "有效.txt")
        idle()
        assertEquals(3, server.requestCount)
        assertEquals("文件已重命名", state.value.fileWorkspace.receipt)
    }

    @Test fun cancelledWriteMustBeVerifiedBeforeAnotherMutation() = runBlocking {
        state.value = state.value.copy(selectedLibraryFile = file("RENAME"))
        reply(metadata(), delayed = true)
        files.rename("one", "修改.txt")
        request()
        scope.coroutineContext[Job]!!.children.toList().forEach { it.cancel() }
        idle()
        assertTrue(state.value.fileWorkspace.writeBlocked)
        assertNotNull(state.value.fileWorkspace.error)
        assertNull(state.value.fileWorkspace.receipt)
        files.rename("one", "再次修改.txt")
        assertEquals(1, server.requestCount)
    }

    @Test fun reopeningAfterUnknownResultCannotBypassAFailedVerificationRead() = runBlocking {
        state.value = state.value.copy(selectedLibraryFile = file("RENAME"))
        reply("{}", 503)
        files.rename("one", "修改.txt")
        idle()
        reply("{}", 503)
        files.enter()
        assertFalse(state.value.fileWorkspace.canWrite)
        idle()
        files.upload("test.txt", "text/plain", byteArrayOf(1))
        assertEquals(2, server.requestCount)
        assertTrue(state.value.fileWorkspace.writeBlocked)
    }

    @Test fun newVisitWaitsForOldWriteThenReadsWithoutInheritingItsReceipt() = runBlocking {
        state.value = state.value.copy(selectedLibraryFile = file("RENAME"))
        reply(metadata(), delayed = true)
        files.rename("one", "修改.txt")
        request()
        reply(list("new"))
        files.enter()
        assertTrue(state.value.fileWorkspace.writing)
        idle()
        assertFalse(state.value.fileWorkspace.writing)
        assertEquals("new", state.value.fileLibrary.single().id)
        assertNull(state.value.fileWorkspace.receipt)
        assertEquals(2, server.requestCount)
    }

    @Test fun tooShortSearchCannotSilentlyRemoveVerificationBlock() = runBlocking {
        state.value = state.value.copy(selectedLibraryFile = file("RENAME"))
        reply("{}", 503)
        files.rename("one", "修改.txt")
        idle()
        files.query("示")
        idle()
        assertTrue(state.value.fileWorkspace.writeBlocked)
        assertFalse(state.value.fileWorkspace.canWrite)
        assertNotNull(state.value.fileWorkspace.error)
        assertEquals(1, server.requestCount)
        reply(list())
        files.query("")
        idle()
        assertTrue(state.value.fileWorkspace.canWrite)
        assertEquals(2, server.requestCount)
    }

    @Test fun nativeCommandsAreBlockedEvenIfOldUiInvokesThem() = runBlocking {
        state.value = state.value.copy(selectedLibraryFile = file("COPY", "EDIT_CONTENT", "CREATE_VERSION",
            "VERSION_READ", "VERSION_RESTORE").copy(mediaType = "application/vnd.haochat.richtext+json"),
            fileVersions = listOf(com.haochat.mobile.model.FileVersion(1, "text/plain", 8, "sha", "me", null, "now")))
        files.copy("one", "copy.txt", "PERSONAL")
        files.uploadVersion("one", "native.txt", "text/plain", byteArrayOf(1))
        files.restoreVersion("one", 1)
        idle()
        assertEquals(0, server.requestCount)
        assertFalse(state.value.fileWorkspace.writing)
        assertTrue(state.value.fileWorkspace.canWrite)
    }

    @Test fun leavingForDocumentCenterInvalidatesPickerAndFileVisit() {
        state.value = state.value.copy(selectedLibraryFile = file("VIEW_METADATA")
            .copy(mediaType = "application/vnd.haochat.table+json"), fileLibraryReturnToApproval = true)
        val guard = files.transferGuard()
        assertTrue(guard())
        assertTrue(files.leaveForDocumentCenter())
        assertFalse(guard())
        assertFalse(state.value.fileLibraryOpen)
        assertFalse(state.value.fileLibraryReturnToApproval)
        assertNull(state.value.selectedLibraryFile)
        assertTrue(state.value.fileVersions.isEmpty())
        assertFalse(files.leaveForDocumentCenter())
        assertEquals(0, server.requestCount)
    }

    @Test fun documentCenterTransitionCannotDiscardAnUnknownWriteResultOrOpenBinaryFile() {
        state.value = state.value.copy(selectedLibraryFile = file("VIEW_METADATA"))
        assertFalse(files.leaveForDocumentCenter())
        state.value = state.value.copy(selectedLibraryFile = file("VIEW_METADATA")
            .copy(mediaType = "application/vnd.haochat.table+json"), fileWorkspace = FileWorkspaceState(writeBlocked = true))
        assertFalse(files.leaveForDocumentCenter())
        state.value = state.value.copy(fileWorkspace = FileWorkspaceState(writing = true))
        assertFalse(files.leaveForDocumentCenter())
        assertTrue(state.value.fileLibraryOpen)
    }

    private fun file(vararg rights: String) = SecureFile("one", "示例.txt", "text/plain", 8, true,
        rights.toSet(), 2, "PERSONAL")
}
