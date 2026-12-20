package com.haochat.mobile.connection

import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONObject
import org.junit.Test
import kotlin.test.*

class ServerProbeTest {
    private fun request(response: (String) -> MockResponse): ProbeResult = MockWebServer().use { server ->
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = response(request.getHeader("X-Request-Id").orEmpty())
        }
        server.start()
        val status = ServerProbe.echo(server.url("/").toString())
        val received = server.takeRequest()
        assertEquals(1, server.requestCount)
        assertEquals("POST", received.method)
        assertEquals("/api/v1/system/echo", received.path)
        for (header in listOf("Authorization", "Cookie", "X-Device-Id", "X-Tenant-Id")) {
            assertNull(received.getHeader(header))
        }
        val payload = JSONObject(received.body.readUtf8())
        assertEquals(1, payload.length())
        assertEquals(received.getHeader("X-Request-Id"), payload.getString("message"))
        status
    }

    private fun reply(id: String) = MockResponse().setHeader("X-Request-Id", id)
        .setHeader("Content-Type", "application/json")
        .setBody(JSONObject().put("message", id).toString())

    @Test fun anonymousChallengeRequiresBothHeadersAndBody() {
        assertEquals(ProbeResult.OK, request(::reply))
        assertEquals(ProbeResult.UNEXPECTED, request { reply(it).removeHeader("X-Request-Id") })
        assertEquals(ProbeResult.UNEXPECTED, request { reply(it).setBody("{}") })
    }

    @Test fun rejectsAmbiguousAndTrailingReplies() {
        assertEquals(ProbeResult.UNEXPECTED, request { reply(it).addHeader("X-Request-Id", it) })
        assertEquals(ProbeResult.UNEXPECTED, request { reply(it).addHeader("Content-Type", "application/json") })
        assertEquals(ProbeResult.UNEXPECTED, request { reply(it).setBody("""{"message":"$it"}{}""") })
        assertEquals(ProbeResult.UNEXPECTED, request { reply(it).setBody("""{"message":"$it","message":"$it"}""") })
        assertEquals(ProbeResult.OK, request { reply(it).setBody(""" { "message" : "$it" } """) })
    }

    @Test fun rejectsInterstitialsAndLargeResponses() {
        assertEquals(ProbeResult.UNEXPECTED, request { reply(it).setHeader("Content-Type", "text/html") })
        assertEquals(ProbeResult.UNEXPECTED, request { reply(it).setChunkedBody("a".repeat(2400), 100) })
        assertEquals(ProbeResult.UNEXPECTED, request { reply(it).setBody("a".repeat(2049)) })
    }

    @Test fun doesNotFollowRedirectOrRetryUnavailableEndpoint() {
        assertEquals(ProbeResult.REDIRECT, request { MockResponse().setResponseCode(307).setHeader("Location", "/other") })
        assertEquals(ProbeResult.UNAVAILABLE, request { MockResponse().setResponseCode(503) })
    }

    @Test fun publicEntryPointRejectsNonHttpsBeforeOpeningRequest() {
        assertEquals(ProbeResult.ADDRESS, ServerProbe.check("http://localhost"))
    }
}
