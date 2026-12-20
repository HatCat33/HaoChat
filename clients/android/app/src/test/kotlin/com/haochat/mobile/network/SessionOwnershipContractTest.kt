package com.haochat.mobile.network

import com.haochat.mobile.model.Session
import com.haochat.mobile.model.ApiException
import com.haochat.mobile.security.SessionStore
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONObject
import org.junit.After
import org.junit.Test
import kotlin.test.*

class SessionOwnershipContractTest {
    private val first = Session("tenant-a", "user-a", "测试成员", "MEMBER", "first-access", "first-refresh", "", "")
    private val next = first.copy(accessToken = "new-login-access", refreshToken = "new-login-refresh")
    private val refreshed = first.copy(accessToken = "rotated-access", refreshToken = "rotated-refresh")
    private val store = MemoryStore(first)
    private val server = MockWebServer().apply { start() }
    private val api = HaoChatApi(server.url("/").toString(), "test-device", "test", store, OkHttpClient())

    @After fun stop() = server.shutdown()
    private fun dispatch(handler: (RecordedRequest) -> MockResponse) {
        server.dispatcher = object : Dispatcher() { override fun dispatch(request: RecordedRequest) = handler(request) }
    }
    private fun json(body: String, status: Int = 200) = MockResponse().setResponseCode(status)
        .setHeader("Content-Type", "application/json").setBody(body)
    private fun sessionBody(session: Session) = JSONObject().put("tenantId", session.tenantId).put("userId", session.userId)
        .put("displayName", session.displayName).put("role", session.role).put("accessToken", session.accessToken)
        .put("refreshToken", session.refreshToken).put("accessExpiresAt", "2030-01-01T00:00:00Z")
        .put("refreshExpiresAt", "2030-01-02T00:00:00Z").toString()
    private fun fileBody() = """{"id":"file","displayName":"test.txt","mediaType":"text/plain","sizeBytes":1,"permissions":["VIEW_METADATA"]}"""

    @Test fun externalViewerUsesOpenWithTicketAndDownloadAction() = runBlocking<Unit> {
        server.enqueue(json("""{"ticket":"fixture-open-ticket"}"""))
        server.enqueue(MockResponse().setHeader("Content-Type", "application/pdf").setBody("pdf"))
        val output = ByteArrayOutputStream()
        api.writeExternalFileContent("file", output, 100)
        assertEquals("pdf", output.toString("UTF-8"))
        assertEquals("/api/v1/documents/file/open-with", server.takeRequest().path)
        assertEquals("DOWNLOAD", server.takeRequest().requestUrl!!.queryParameter("action"))
    }

    @Test fun externalViewerDenialOrOldNodeNeverFallsBackToPreview() = runBlocking<Unit> {
        for (code in listOf(403, 404)) {
            server.enqueue(json("{}", code))
            val output = ByteArrayOutputStream()
            val failure = runCatching { api.writeExternalFileContent("file", output, 100) }.exceptionOrNull()
            assertEquals(code, (failure as ApiException).status)
            assertEquals(0, output.size())
            assertEquals("/api/v1/documents/file/open-with", server.takeRequest().path)
        }
        assertEquals(2, server.requestCount)
    }

    @Test fun externalViewerRefreshKeepsOpenWithPolicyGate() = runBlocking<Unit> {
        server.enqueue(json("""{"ticket":"first-open-ticket"}"""))
        server.enqueue(json("{}", 401))
        server.enqueue(json(sessionBody(refreshed)))
        server.enqueue(json("""{"ticket":"fresh-open-ticket"}"""))
        server.enqueue(MockResponse().setBody("data"))
        val output = ByteArrayOutputStream()
        api.writeExternalFileContent("file", output, 100)
        val paths = (1..5).map { server.takeRequest().requestUrl!!.encodedPath }
        assertEquals(listOf("/api/v1/documents/file/open-with", "/api/v1/files/file/content",
            "/api/v1/identity/refresh", "/api/v1/documents/file/open-with", "/api/v1/files/file/content"), paths)
        assertEquals("data", output.toString("UTF-8"))
    }

    @Test fun lateExternalViewerTicketCannotCrossNewLogin() = runBlocking<Unit> {
        dispatch { store.save(next); json("""{"ticket":"old-open-ticket"}""") }
        val output = ByteArrayOutputStream()
        val failure = runCatching { api.writeExternalFileContent("file", output, 100) }.exceptionOrNull()
        assertIs<CancellationException>(failure)
        assertEquals(0, output.size())
        assertEquals(1, server.requestCount)
        assertEquals(next, store.load())
    }

    @Test fun oldUnauthorizedWriteCannotReplayUsingSameUserNewLogin() = runBlocking<Unit> {
        dispatch { request ->
            if (request.getHeader("Authorization") == "Bearer ${first.accessToken}") {
                store.save(next)
                json("{}", 401)
            } else MockResponse().setResponseCode(204)
        }
        assertFailsWith<CancellationException> { api.removeGroupMember("group", "member") }
        assertEquals(1, server.requestCount)
        assertEquals(next, store.load())
    }

    @Test fun lateRefreshSuccessCannotOverwriteDifferentAccount() = runBlocking<Unit> {
        val another = next.copy(tenantId = "tenant-b", userId = "user-b")
        dispatch { request ->
            when {
                request.path == "/api/v1/identity/refresh" -> { store.save(another); json(sessionBody(refreshed)) }
                request.getHeader("Authorization") == "Bearer ${first.accessToken}" -> json("{}", 401)
                else -> json("[]")
            }
        }
        val failure = runCatching { api.groups() }.exceptionOrNull()
        assertEquals(another, store.load(), "An old refresh must preserve the new account")
        assertTrue(failure is CancellationException)
        assertEquals(2, server.requestCount)
    }

    @Test fun lateRefreshRejectionCannotClearNewLogin() = runBlocking<Unit> {
        dispatch { request ->
            if (request.path == "/api/v1/identity/refresh") store.save(next)
            json("{}", 401)
        }
        val failure = runCatching { api.groups() }.exceptionOrNull()
        assertEquals(next, store.load(), "An old refresh failure must preserve the new login")
        assertTrue(failure is CancellationException)
        assertEquals(2, server.requestCount)
    }

    @Test fun delayedLogoutCannotClearNewLogin() = runBlocking<Unit> {
        dispatch { store.save(next); MockResponse().setResponseCode(204) }
        api.logout()
        assertEquals(next, store.load())
        assertEquals(1, server.requestCount)
    }

    @Test fun uploadAndVersionUploadCannotReplayUnderNewCredentials() = runBlocking<Unit> {
        for (version in listOf(false, true)) {
            store.save(first)
            val before = server.requestCount
            dispatch { request ->
                if (request.getHeader("Authorization") == "Bearer ${first.accessToken}") {
                    store.save(next); json("{}", 401)
                } else json(fileBody())
            }
            assertFailsWith<CancellationException> {
                if (version) api.uploadFileVersion("file", "test.txt", "text/plain", byteArrayOf(1))
                else api.uploadFile("test.txt", "text/plain", byteArrayOf(1))
            }
            assertEquals(before + 1, server.requestCount)
        }
    }

    @Test fun ticketResponseAfterAccountChangeCannotStartContentTransfer() = runBlocking<Unit> {
        val output = ByteArrayOutputStream()
        dispatch { request ->
            if (request.path!!.contains("access-ticket")) {
                store.save(next); json("""{"ticket":"synthetic-ticket"}""")
            } else MockResponse().setBody("synthetic content")
        }
        assertFailsWith<CancellationException> { api.writeFileContent("file", "PREVIEW", output, 1024) }
        assertEquals(1, server.requestCount)
        assertEquals(0, output.size())
    }

    @Test fun lateSuccessfulReadIsNotDeliveredToReplacementSession() = runBlocking<Unit> {
        dispatch { store.save(next); json("[]") }
        assertFailsWith<CancellationException> { api.groups() }
        assertEquals(next, store.load())
    }

    @Test fun legitimateRefreshRetriesOnceWithSameRequestIdAndPayload() = runBlocking<Unit> {
        val commands = ConcurrentLinkedQueue<Pair<String?, String>>()
        dispatch { request ->
            if (request.path == "/api/v1/identity/refresh") json(sessionBody(refreshed))
            else {
                commands.add(request.getHeader("X-Request-Id") to request.body.readUtf8())
                if (request.getHeader("Authorization") == "Bearer ${first.accessToken}") json("{}", 401)
                else MockResponse().setResponseCode(204)
            }
        }
        api.removeGroupMember("group", "member")
        assertEquals(3, server.requestCount)
        assertEquals(2, commands.size)
        assertNotNull(commands.first().first)
        assertEquals(commands.first(), commands.last())
        assertEquals(refreshed.accessToken, store.load()?.accessToken)
    }

    @Test fun concurrentUnauthorizedReadsShareOneRefresh() = runBlocking<Unit> {
        for (separateStoreInstance in listOf(false, true)) {
        store.save(first)
        val before = server.requestCount
        val peer = if (separateStoreInstance) HaoChatApi(server.url("/").toString(), "test-device", "worker",
            object : SessionStore by store { override val coordinationKey: Any = store.coordinationKey }, OkHttpClient()) else api
        val firstReads = CountDownLatch(2)
        val refreshes = AtomicInteger()
        dispatch { request ->
            when {
                request.path == "/api/v1/identity/refresh" -> { refreshes.incrementAndGet(); json(sessionBody(refreshed)) }
                request.getHeader("Authorization") == "Bearer ${first.accessToken}" -> {
                    firstReads.countDown()
                    if (!firstReads.await(5, TimeUnit.SECONDS)) json("{}", 503) else json("{}", 401)
                }
                else -> json("[]")
            }
        }
        listOf(async { api.groups() }, async { peer.groups() }).awaitAll().forEach { assertTrue(it.isEmpty()) }
        assertEquals(1, refreshes.get())
        assertEquals(before + 5, server.requestCount)
        }
    }

    @Test fun refreshServerFailureKeepsSessionAndDoesNotReplayCommand() = runBlocking<Unit> {
        dispatch { request -> if (request.path == "/api/v1/identity/refresh") json("{}", 503) else json("{}", 401) }
        val failure = assertFailsWith<ApiException> { api.removeGroupMember("group", "member") }
        assertEquals(503, failure.status)
        assertEquals(first, store.load())
        assertEquals(2, server.requestCount)
    }

    @Test fun genuineRefreshExpiryClearsOnlyTheRejectedSession() = runBlocking<Unit> {
        dispatch { json("{}", 401) }
        val failure = assertFailsWith<ApiException> { api.groups() }
        assertEquals(401, failure.status)
        assertNull(store.load())
        assertEquals(2, server.requestCount)
    }

    @Test fun refreshCannotChangeTenantOrUser() = runBlocking<Unit> {
        dispatch { request ->
            if (request.path == "/api/v1/identity/refresh") json(sessionBody(refreshed.copy(userId = "wrong-user")))
            else json("{}", 401)
        }
        val failure = assertFailsWith<ApiException> { api.groups() }
        assertEquals(502, failure.status)
        assertEquals(first, store.load())
        assertEquals(2, server.requestCount)
    }

    @Test fun streamStopsBeforeNextWriteWhenAccountChangesMidTransfer() = runBlocking<Unit> {
        val total = 128 * 1024
        var transferred = 0
        val output = object : OutputStream() {
            override fun write(value: Int) = error("Expected buffered transfer")
            override fun write(bytes: ByteArray, offset: Int, length: Int) {
                transferred += length
                store.save(next)
            }
        }
        dispatch { request ->
            if (request.path!!.contains("access-ticket")) json("""{"ticket":"synthetic-ticket"}""")
            else MockResponse().setBody("x".repeat(total))
        }
        assertFailsWith<CancellationException> { api.writeFileContent("file", "DOWNLOAD", output, total.toLong()) }
        assertTrue(transferred in 1 until total)
        assertEquals(2, server.requestCount)
        assertEquals(next, store.load())
    }

    @Test fun multipartLegitimateRefreshKeepsCommandIdentity() = runBlocking<Unit> {
        val commandIds = ConcurrentLinkedQueue<String>()
        dispatch { request ->
            if (request.path == "/api/v1/identity/refresh") json(sessionBody(refreshed))
            else {
                commandIds.add(requireNotNull(request.getHeader("X-Request-Id")))
                if (request.getHeader("Authorization") == "Bearer ${first.accessToken}") json("{}", 401)
                else json(fileBody())
            }
        }
        assertEquals("file", api.uploadFileVersion("file", "test.txt", "text/plain", byteArrayOf(1)).id)
        assertEquals(2, commandIds.size)
        assertEquals(commandIds.first(), commandIds.last())
        assertEquals(3, server.requestCount)
    }

    @Test fun conditionalStoreUpdatesCannotReplaceOrClearAnotherLogin() {
        store.save(next)
        assertFalse(store.replaceIfCurrent(first, refreshed))
        assertFalse(store.clearIfCurrent(first))
        assertTrue(store.isCurrent(next))
        assertEquals(next, store.load())
        assertTrue(store.replaceIfCurrent(next, refreshed))
        assertTrue(store.clearIfCurrent(refreshed))
        assertNull(store.load())
    }

    @Test fun replacementLoginDoesNotWaitForOldRefreshAndCannotBeOverwritten() = runBlocking<Unit> {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val nextRefreshed = next.copy(accessToken = "next-rotated-access", refreshToken = "next-rotated-refresh")
        dispatch { request ->
            when {
                request.path == "/api/v1/identity/refresh" && request.body.readUtf8().contains(first.refreshToken) -> {
                    entered.countDown()
                    if (release.await(10, TimeUnit.SECONDS)) json(sessionBody(refreshed)) else json("{}", 503)
                }
                request.path == "/api/v1/identity/refresh" -> json(sessionBody(nextRefreshed))
                request.getHeader("Authorization") == "Bearer ${nextRefreshed.accessToken}" -> json("[]")
                else -> json("{}", 401)
            }
        }
        val old = async { runCatching { api.groups() } }
        try {
            withContext(Dispatchers.IO) { assertTrue(entered.await(5, TimeUnit.SECONDS)) }
            store.save(next)
            assertTrue(withTimeout(5_000) { api.groups() }.isEmpty())
            assertEquals(nextRefreshed.accessToken, store.load()?.accessToken)
        } finally { release.countDown() }
        assertTrue(old.await().exceptionOrNull() is CancellationException)
        assertEquals(nextRefreshed.accessToken, store.load()?.accessToken)
        assertEquals(5, server.requestCount)
    }

    @Test fun coroutineCancellationStopsBeforeNextDownloadBuffer() = runBlocking<Unit> {
        val transferJob = Job()
        val total = 128 * 1024
        var copied = 0
        val output = object : OutputStream() {
            override fun write(value: Int) = error("Expected buffered transfer")
            override fun write(bytes: ByteArray, offset: Int, length: Int) {
                copied += length
                transferJob.cancel()
            }
        }
        dispatch { request ->
            if (request.path!!.contains("access-ticket")) json("""{"ticket":"synthetic-ticket"}""")
            else MockResponse().setBody("x".repeat(total))
        }
        try {
            assertFailsWith<CancellationException> {
                withContext(transferJob) { api.writeFileContent("file", "DOWNLOAD", output, total.toLong()) }
            }
        } finally { transferJob.cancel() }
        assertTrue(copied in 1 until total, "Cancelled transfer must stop before copying the remaining buffers")
        assertEquals(first, store.load())
    }

    private class MemoryStore(initial: Session) : SessionStore {
        private var value: Session? = initial
        @Synchronized override fun load(): Session? = value
        @Synchronized override fun save(session: Session) { value = session }
        @Synchronized override fun clear() { value = null }
    }
}
