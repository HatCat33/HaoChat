package com.haochat.mobile.network

import com.haochat.mobile.model.ApiException
import com.haochat.mobile.model.Session
import com.haochat.mobile.security.SessionStore
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Test
import kotlin.test.*

class PollApiContractTest {
    private val server = MockWebServer().apply { start() }
    private val store = object : SessionStore {
        override fun load() = Session("org", "user", "示例", "MEMBER", "session", "refresh", "", "")
        override fun save(session: Session) = Unit
        override fun clear() = Unit
    }
    private val api = HaoChatApi(server.url("/").toString(), "test", "polls", store, OkHttpClient())
    private fun body() = JSONObject("""{"id":"poll","groupId":"group","createdBy":"creator","createdByDisplayName":"示例",
        "title":"会议时间","pollType":"SINGLE","maxChoices":1,"status":"OPEN","closesAt":"2027-01-08T10:00:00Z",
        "options":[{"id":"one","label":"周一","voteCount":7,"selectedByMe":true}]}""")
    private fun reply(json: JSONObject, status: Int = 200) = server.enqueue(MockResponse().setResponseCode(status)
        .setHeader("Content-Type", "application/json").setBody(json.toString()))

    @After fun stop() = server.shutdown()

    @Test fun legacyPublicCreationKeepsTheExistingEndpointAndDefaults() = runBlocking {
        reply(body(), 201)
        val poll = api.createGroupPoll("group", "会议", "说明", "SINGLE", 1, false, "2027-01-08T10:00:00Z", listOf("甲", "乙"))
        val request = server.takeRequest()
        assertEquals("/api/v1/groups/group/polls", request.path)
        assertEquals("ALWAYS", JSONObject(request.body.readUtf8()).getString("resultVisibility"))
        assertTrue(poll.resultsVisible)
        assertEquals(7, poll.options.single().voteCount)
    }

    @Test fun restrictedCreationCannotSilentlyFallBackToAnOldServer() = runBlocking {
        reply(JSONObject("""{"code":"RESOURCE_NOT_FOUND","message":"Unavailable"}"""), 404)
        val failure = assertFailsWith<ApiException> {
            api.createGroupPoll("group", "会议", "说明", "MULTIPLE", 2, true, "2027-01-08T10:00:00Z",
                listOf("甲", "乙"), "AFTER_CLOSE")
        }
        assertEquals(404, failure.status)
        assertEquals("/api/v2/groups/group/polls", server.takeRequest().path)
        assertEquals(1, server.requestCount)
    }

    @Test fun hiddenResultNeverRetainsContradictoryCountsInClientState() = runBlocking {
        reply(body().put("resultVisibility", "AFTER_VOTE").put("resultsVisible", false), 201)
        val poll = api.createGroupPoll("group", "会议", "说明", "SINGLE", 1, true, "2027-01-08T10:00:00Z",
            listOf("甲", "乙"), "AFTER_VOTE")
        assertFalse(poll.resultsVisible)
        assertNull(poll.options.single().voteCount)
        assertTrue(poll.options.single().selectedByMe)
    }

    @Test fun restrictedResultWithoutVisibilityAcknowledgementFailsClosed() = runBlocking {
        reply(body().put("resultVisibility", "AFTER_CLOSE"), 201)
        val poll = api.createGroupPoll("group", "会议", "说明", "SINGLE", 1, true, "2027-01-08T10:00:00Z",
            listOf("甲", "乙"), "AFTER_CLOSE")
        assertFalse(poll.resultsVisible)
        assertNull(poll.options.single().voteCount)
    }
}
