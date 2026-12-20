package com.haochat.mobile.network

import com.haochat.mobile.model.Session
import com.haochat.mobile.model.ApiException
import com.haochat.mobile.security.SessionStore
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONObject
import org.junit.After
import org.junit.Test
import kotlin.test.*

class AuthenticationOwnershipContractTest {
    private val old = Session("tenant-a", "user-a", "测试成员", "MEMBER", "old-access", "old-refresh", "", "")
    private val newer = old.copy(userId = "user-b", accessToken = "new-access", refreshToken = "new-refresh")
    private val store = MemoryStore()
    private val server = MockWebServer().apply { start() }
    private val api = client()

    @After fun stop() = server.shutdown()
    private fun client() = HaoChatApi(server.url("/").toString(), "test-device", "test", store, OkHttpClient())
    private fun dispatch(handler: (RecordedRequest) -> MockResponse) {
        server.dispatcher = object : Dispatcher() { override fun dispatch(request: RecordedRequest) = handler(request) }
    }
    private fun response(session: Session) = MockResponse().setHeader("Content-Type", "application/json")
        .setBody(JSONObject().put("tenantId", session.tenantId).put("userId", session.userId)
            .put("displayName", session.displayName).put("role", session.role)
            .put("accessToken", session.accessToken).put("refreshToken", session.refreshToken)
            .put("accessExpiresAt", session.accessExpiresAt).put("refreshExpiresAt", session.refreshExpiresAt).toString())

    private suspend fun assertReplacementPreserved(operation: suspend () -> Session) {
        dispatch { store.save(newer); response(old) }
        val failure = runCatching { operation() }.exceptionOrNull()
        assertEquals(newer, store.load(), "Late authentication must not overwrite a replacement login")
        assertTrue(failure is CancellationException)
        assertEquals(1, server.requestCount)
    }

    @Test fun passwordLoginCannotOverwriteNewerStoredLogin() = runBlocking<Unit> {
        assertReplacementPreserved { api.login("tenant", "test", "synthetic") }
    }

    @Test fun verificationLoginCannotOverwriteNewerStoredLogin() = runBlocking<Unit> {
        assertReplacementPreserved { api.verifyVerificationLogin("challenge", "123456") }
    }

    @Test fun deviceVerificationCannotOverwriteNewerStoredLogin() = runBlocking<Unit> {
        assertReplacementPreserved { api.verifyChallenge("device-challenge", "123456") }
    }

    @Test fun invitationAcceptanceCannotOverwriteNewerStoredLogin() = runBlocking<Unit> {
        assertReplacementPreserved { api.acceptInvitation("synthetic-invitation", "test", "测试", "synthetic", null, null) }
    }

    @Test fun earlierLoginCannotReplaceLaterAttemptFromAnotherApiInstance() = runBlocking<Unit> {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        dispatch { request ->
            if (request.body.readUtf8().contains("first-user")) {
                entered.countDown()
                if (release.await(10, TimeUnit.SECONDS)) response(old) else MockResponse().setResponseCode(503)
            } else response(newer)
        }
        val first = async { runCatching { api.login("tenant", "first-user", "synthetic") } }
        try {
            withContext(Dispatchers.IO) { assertTrue(entered.await(5, TimeUnit.SECONDS)) }
            assertEquals(newer, withTimeout(5_000) { client().login("tenant", "second-user", "synthetic") })
        } finally { release.countDown() }
        val result = first.await()
        assertEquals(newer, store.load())
        assertTrue(result.exceptionOrNull() is CancellationException)
    }

    @Test fun lateAuthenticationFailureDoesNotBecomeNewAccountsFailure() = runBlocking<Unit> {
        dispatch { store.save(newer); MockResponse().setResponseCode(428).setBody("{}") }
        assertFailsWith<CancellationException> { api.login("tenant", "test", "synthetic") }
        assertEquals(newer, store.load())
    }

    @Test fun clearingAnExistingSessionInvalidatesAnInFlightReplacementLogin() = runBlocking<Unit> {
        store.save(old)
        dispatch { store.clear(); response(newer) }
        val failure = runCatching { api.login("tenant", "test", "synthetic") }.exceptionOrNull()
        assertNull(store.load())
        assertTrue(failure is CancellationException)
    }

    @Test fun newestFailedAttemptStillInvalidatesEarlierSuccessfulAttempt() = runBlocking<Unit> {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        dispatch { request ->
            if (request.body.readUtf8().contains("first-user")) {
                entered.countDown()
                if (release.await(10, TimeUnit.SECONDS)) response(old) else MockResponse().setResponseCode(503)
            } else MockResponse().setResponseCode(401).setBody("{}")
        }
        val first = async { runCatching { api.login("tenant", "first-user", "synthetic") } }
        try {
            withContext(Dispatchers.IO) { assertTrue(entered.await(5, TimeUnit.SECONDS)) }
            assertEquals(401, assertFailsWith<ApiException> {
                client().login("tenant", "second-user", "synthetic")
            }.status)
        } finally { release.countDown() }
        assertTrue(first.await().exceptionOrNull() is CancellationException)
        assertNull(store.load())
        assertEquals(2, server.requestCount)
    }

    @Test fun explicitCancellationDiscardsAllFourCredentialResponses() = runBlocking<Unit> {
        val operations: List<suspend () -> Session> = listOf(
            { api.login("tenant", "test", "synthetic") },
            { api.verifyVerificationLogin("challenge", "123456") },
            { api.verifyChallenge("device-challenge", "123456") },
            { api.acceptInvitation("invitation", "test", "测试", "synthetic", null, null) },
        )
        store.save(old)
        dispatch { api.cancelAuthentication(); response(newer) }
        for (operation in operations) {
            assertFailsWith<CancellationException> { operation() }
            assertEquals(old, store.load())
        }
        assertEquals(4, server.requestCount)
    }

    @Test fun cancelledAuthProjectionsNeverReachTheNewFlow() = runBlocking<Unit> {
        val operations: List<Pair<suspend () -> Any, String>> = listOf(
            suspend { api.loginPolicy("tenant") } to """{"tenantCode":"tenant","tenantName":"测试企业","passwordEnabled":true,"emailCodeEnabled":false,"phoneCodeEnabled":false,"invitationRegistrationEnabled":true,"openRegistrationEnabled":false}""",
            suspend { api.requestVerificationLogin("tenant", "synthetic@example.invalid", "EMAIL") } to
                """{"challengeId":"challenge","channel":"EMAIL","delivered":true}""",
            suspend { api.createChallenge("tenant", "test", "synthetic") } to """{"challengeId":"challenge","delivered":true}""",
            suspend { api.invitation("synthetic") } to """{"invitationId":"invitation","tenantCode":"tenant","tenantName":"测试企业","remainingUses":1,"expiresAt":"2030-01-01T00:00:00Z"}""",
        )
        for ((operation, body) in operations) {
            dispatch { api.cancelAuthentication(); MockResponse().setBody(body) }
            assertFailsWith<CancellationException> { operation() }
            assertNull(store.load())
        }
        assertEquals(4, server.requestCount)
    }

    @Test fun normalLatestAuthenticationRoutesStillSaveSession() = runBlocking<Unit> {
        val operations: List<suspend () -> Session> = listOf(
            { api.login("tenant", "test", "synthetic") },
            { api.verifyVerificationLogin("challenge", "123456") },
            { api.verifyChallenge("challenge", "123456") },
            { api.acceptInvitation("invitation", "test", "测试", "synthetic", null, null) },
        )
        dispatch { response(newer) }
        for (operation in operations) {
            store.clear()
            assertEquals(newer, operation())
            assertEquals(newer, store.load())
        }
        assertEquals(4, server.requestCount)
    }

    @Test fun normalDeviceChallengeCanFollowPasswordPreconditionFailure() = runBlocking<Unit> {
        server.enqueue(MockResponse().setResponseCode(428)
            .setBody("""{"code":"DEVICE_VERIFICATION_REQUIRED","message":"请验证设备"}"""))
        server.enqueue(MockResponse().setBody("""{"challengeId":"challenge","delivered":true}"""))
        server.enqueue(response(newer))
        assertEquals(428, assertFailsWith<ApiException> { api.login("tenant", "test", "synthetic") }.status)
        assertNull(store.load())
        assertEquals("challenge", api.createChallenge("tenant", "test", "synthetic").id)
        assertEquals(newer, api.verifyChallenge("challenge", "123456"))
        assertEquals(newer, store.load())
        assertEquals(3, server.requestCount)
    }

    @Test fun sameUserReauthenticationIsAlsoProtected() = runBlocking<Unit> {
        val sameUser = old.copy(accessToken = "same-user-new-access", refreshToken = "same-user-new-refresh")
        dispatch { store.save(sameUser); response(old) }
        assertFailsWith<CancellationException> { api.login("tenant", "test", "synthetic") }
        assertEquals(sameUser, store.load())
    }

    @Test fun malformedSuccessfulCredentialsAreNotPersisted() = runBlocking<Unit> {
        store.save(old)
        dispatch { response(newer.copy(accessToken = "")) }
        assertEquals(502, assertFailsWith<ApiException> { api.login("tenant", "test", "synthetic") }.status)
        assertEquals(old, store.load())
    }

    @Test fun cancellingAuthDoesNotCancelAlreadyAuthenticatedRequests() = runBlocking<Unit> {
        store.save(old)
        dispatch { api.cancelAuthentication(); MockResponse().setBody("[]") }
        assertTrue(api.groups().isEmpty())
        assertEquals(old, store.load())
    }

    @Test fun closingAnOlderApiInstanceDoesNotCancelAnotherInstancesAuthentication() = runBlocking<Unit> {
        val latestApi = client()
        dispatch { api.cancelAuthentication(); response(newer) }
        assertEquals(newer, latestApi.login("tenant", "test", "synthetic"))
        assertEquals(newer, store.load())
    }

    private class MemoryStore : SessionStore {
        private var value: Session? = null
        @Synchronized override fun load(): Session? = value
        @Synchronized override fun save(session: Session) { value = session }
        @Synchronized override fun clear() { value = null }
    }
}
