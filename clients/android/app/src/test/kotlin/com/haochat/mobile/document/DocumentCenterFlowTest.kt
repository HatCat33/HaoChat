package com.haochat.mobile.document

import com.haochat.mobile.MainUiState
import com.haochat.mobile.model.Session
import com.haochat.mobile.network.HaoChatApi
import com.haochat.mobile.security.SessionStore
import com.haochat.mobile.ui.DocumentCenterView
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Test
import kotlin.test.*

class DocumentCenterFlowTest {
    private val account = Session("tenant", "me", "Member", "MEMBER", "test-a", "test-r", "", "")
    private val state = MutableStateFlow(MainUiState(session = account, documentCenterOpen = true))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val server = MockWebServer().apply { start() }
    private val api = HaoChatApi(server.url("/").toString(), "test", "test", object : SessionStore {
        override fun load() = state.value.session
        override fun save(session: Session) { state.value = state.value.copy(session = session) }
        override fun clear() = Unit
    }, OkHttpClient())
    private val failures = mutableListOf<Throwable>()
    private val controller = DocumentCenterController(api, scope, state, { failures.add(it) }, {}, {}, {})

    private fun reply(body: String = "[]", code: Int = 200, delayed: Boolean = false) {
        server.enqueue(MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json")
            .setBody(body).apply { if (delayed) setBodyDelay(250, TimeUnit.MILLISECONDS) })
    }
    private suspend fun idle() = withTimeout(5000) {
        do { scope.coroutineContext[Job]!!.children.toList().joinAll() }
        while (scope.coroutineContext[Job]!!.children.any())
    }
    private suspend fun request() = withContext(Dispatchers.IO) { server.takeRequest(5, TimeUnit.SECONDS)!! }
    @After fun stop() { scope.cancel(); server.shutdown() }

    @Test fun unknownWriteCannotBeRetriedUntilSuccessfulListRead() = runBlocking {
        server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
            override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest) =
                if (request.method == "GET") MockResponse().setBody("[]").setHeader("Content-Type", "application/json")
                else MockResponse().setResponseCode(503).setBody("{}")
        }
        controller.createFolder("first")
        idle()
        controller.createFolder("duplicate")
        idle()
        assertEquals(1, server.requestCount)
        assertNotNull(state.value.documentError)
        controller.reload()
        idle()
        assertNull(state.value.documentError)
        controller.createFolder("verified")
        idle()
        assertEquals(3, server.requestCount)
    }

    @Test fun currentWriteCancellationFinishesBusyStateAndRequiresVerification() = runBlocking {
        reply("{}", 503, delayed = true)
        controller.createFolder("pending")
        request()
        scope.coroutineContext[Job]!!.children.toList().forEach { it.cancel() }
        idle()
        assertFalse(state.value.documentWriting)
        assertNotNull(state.value.documentError)
        controller.createFolder("duplicate")
        assertEquals(1, server.requestCount)
    }

    @Test fun currentListCancellationEndsLoadingWithExplicitRetry() = runBlocking {
        reply(delayed = true)
        controller.reload()
        request()
        scope.coroutineContext[Job]!!.children.toList().forEach { it.cancel() }
        idle()
        assertFalse(state.value.documentLoading)
        assertNotNull(state.value.documentError)
        assertTrue(state.value.documents.isEmpty())
    }

    @Test fun fieldErrorAllowsCorrectionWithoutAListRead() = runBlocking {
        repeat(2) { reply("{}", 400); controller.createFolder("invalid"); idle() }
        assertEquals(2, server.requestCount)
        assertFalse(state.value.documentWriting)
    }

    @Test fun reopeningWaitsForPendingWriteAndDoesNotImportOldReceipt() = runBlocking {
        reply("{}", 503, delayed = true)
        controller.createFolder("pending")
        request()
        controller.exit()
        repeat(8) { reply() }
        controller.enter()
        assertTrue(state.value.documentWriting)
        assertEquals(1, server.requestCount)
        idle()
        assertFalse(state.value.documentWriting)
        assertNull(state.value.documentNotice)
        assertNull(state.value.documentError)
    }

    @Test fun successfulFolderReceiptSurvivesFailedFollowUpListRead() = runBlocking<Unit> {
        reply("""{"id":"folder","name":"new","spaceType":"PERSONAL","status":"ACTIVE"}""")
        repeat(4) { reply() }
        controller.createFolder("new")
        idle()
        assertEquals("个人文件夹已创建", state.value.documentNotice)
        reply("{}", 503)
        controller.reload()
        idle()
        assertEquals("个人文件夹已创建", state.value.documentNotice)
        assertTrue(state.value.documentError!!.contains("操作已成功"))
        assertTrue(state.value.documentWriteBlocked)
    }

    @Test fun failedVerificationReadCannotEnableAnotherWrite() = runBlocking {
        reply("{}", 503)
        controller.createFolder("pending")
        idle()
        reply("{}", 503)
        controller.reload()
        idle()
        controller.createFolder("duplicate")
        assertEquals(2, server.requestCount)
        assertTrue(state.value.documentWriteBlocked)
    }

    @Test fun cancelledCatalogReadFinishesBusyFlag() = runBlocking {
        repeat(4) { reply(delayed = true) }
        controller.resources()
        request()
        scope.coroutineContext[Job]!!.children.toList().forEach { it.cancel() }
        idle()
        assertFalse(state.value.documentResourcesLoading)
        assertTrue(state.value.documentError!!.contains("中断"))
    }

    @Test fun anotherAccountDoesNotInheritOldPendingWriteOrItsFailure() = runBlocking {
        val posts = java.util.concurrent.atomic.AtomicInteger()
        server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
            override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest): MockResponse {
                if (request.method == "GET") return MockResponse().setBody("[]").setHeader("Content-Type", "application/json")
                return if (posts.incrementAndGet() == 1) MockResponse().setResponseCode(503).setBody("{}")
                    .setBodyDelay(800, TimeUnit.MILLISECONDS) else MockResponse().setResponseCode(400).setBody("{}")
            }
        }
        controller.createFolder("old")
        request()
        controller.exit()
        state.value = state.value.copy(session = account.copy(userId = "other", accessToken = "new-session"))
        controller.enter()
        assertFalse(state.value.documentWriting)
        withTimeout(3000) { while (state.value.documentLoading || state.value.documentResourcesLoading) delay(10) }
        controller.createFolder("new")
        idle()
        assertEquals(2, posts.get())
        assertEquals("输入不符合要求，请修正后重试。", state.value.documentError)
        assertFalse(state.value.documentWriteBlocked)
    }

    @Test fun failedOrIncompleteSearchCannotClearUnknownWriteBlock() = runBlocking<Unit> {
        reply("{}", 503)
        controller.createFolder("pending")
        idle()
        controller.view(DocumentCenterView.SEARCH)
        controller.query("x")
        idle()
        reply("{}", 400)
        controller.createFolder("duplicate")
        idle()
        assertEquals(1, server.requestCount)
        assertNotNull(state.value.documentError)
    }
}
