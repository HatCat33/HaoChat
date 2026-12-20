package com.haochat.mobile.network

import com.haochat.mobile.model.Session
import com.haochat.mobile.security.SessionStore
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Test
import kotlin.test.*

class GroupPrivacyContractTest {
    private val server = MockWebServer().apply { start() }
    private val sessions = object : SessionStore {
        override fun load() = Session("tenant", "me", "本人", "MEMBER", "synthetic", "synthetic-refresh", "", "")
        override fun save(session: Session) = Unit
        override fun clear() = Unit
    }
    private val api = HaoChatApi(server.url("/").toString(), "fixture", "privacy-contract", sessions, OkHttpClient())
    private fun reply(body: JSONObject) = server.enqueue(MockResponse().setHeader("Content-Type", "application/json")
        .setBody(JSONArray().put(body).toString()))
    private fun checkIn() = JSONObject("""{"id":"check","groupId":"group","createdBy":"owner","createdByDisplayName":"管理者",
        "title":"签到","purposeNotice":"用途","radiusMeters":200,"status":"OPEN","startsAt":"2027-01-01T01:00:00Z","endsAt":"2027-01-01T09:00:00Z",
        "latitude":30.0,"longitude":120.0,"signedByMe":true,"myMethod":"LOCATION",
        "records":[{"userId":"other","displayName":"其他成员","method":"LOCATION","signedAt":"2027-01-01T02:00:00Z","distanceMeters":10}],
        "makeupRequests":[{"id":"makeup","requesterUserId":"other","requesterDisplayName":"其他成员","reason":"个人原因","status":"PENDING","createdAt":"2027-01-01T02:00:00Z"}]}""")
    private fun collection() = JSONObject("""{"id":"task","groupId":"group","createdBy":"owner","createdByDisplayName":"管理者","title":"收集",
        "status":"CLOSED","dueAt":"2027-01-01T09:00:00Z","fields":[{"id":"f","fieldKey":"key","label":"名称","fieldType":"TEXT","required":true}],
        "mySubmission":{"id":"mine","submitterUserId":"me","submitterDisplayName":"本人","values":{"key":"本人材料"},"submittedAt":"2027-01-01T02:00:00Z","updatedAt":"2027-01-01T02:00:00Z"},
        "submissions":[{"id":"other","submitterUserId":"other","submitterDisplayName":"其他成员","values":{"key":"其他材料"},"submittedAt":"2027-01-01T02:00:00Z","updatedAt":"2027-01-01T02:00:00Z"}]}""")

    @After fun close() = server.shutdown()

    @Test fun absentOrFalseManagementFlagDropsCheckInRosterAndCoordinates() = runBlocking {
        for (flag in listOf<Boolean?>(null, false)) {
            val body = checkIn()
            if (flag != null) body.put("canManage", flag)
            reply(body)
            val task = api.groupCheckIns("group").single()
            assertFalse(task.canManage)
            assertNull(task.latitude)
            assertNull(task.longitude)
            assertTrue(task.records.isEmpty())
            assertTrue(task.makeupRequests.isEmpty())
            assertTrue(task.signedByMe)
            assertEquals("LOCATION", task.myMethod)
        }
    }

    @Test fun managerCanParseExplicitlyAuthorizedCheckInDetails() = runBlocking {
        reply(checkIn().put("canManage", true))
        val task = api.groupCheckIns("group").single()
        assertEquals(30.0, task.latitude)
        assertEquals(1, task.records.size)
        assertEquals(1, task.makeupRequests.size)
    }

    @Test fun memberCollectionStateKeepsOwnMaterialAndDropsContradictoryRoster() = runBlocking {
        for (flag in listOf<Boolean?>(null, false)) {
            val body = collection()
            if (flag != null) body.put("canManage", flag)
            reply(body)
            val task = api.collectionTasks("group").single()
            assertTrue(task.submissions.isEmpty())
            assertEquals("本人材料", task.mySubmission?.values?.get("key"))
        }
    }

    @Test fun managerCollectionStatePreservesExplicitlyAuthorizedMaterials() = runBlocking {
        reply(collection().put("canManage", true))
        assertEquals("其他材料", api.collectionTasks("group").single().submissions.single().values["key"])
    }

    @Test fun workspaceSummaryUsesTheDedicatedSmallProjectionEndpoint() = runBlocking {
        val empty = JSONObject().put("activeCount", 0).put("pendingForMeCount", 0)
        val body = JSONObject().put("groupId", "group").put("polls", JSONObject()
            .put("activeCount", 3).put("pendingForMeCount", 2).put("latest", JSONObject()
                .put("id", "poll").put("title", "投票安排").put("endsAt", "2027-01-01T09:00:00Z")))
            .put("checkIns", empty).put("collections", empty)
        server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(body.toString()))
        val summary = api.groupWorkspaceSummary("group")
        assertEquals("/api/v1/groups/group/workspace-summary", server.takeRequest().path)
        assertEquals(2, summary.polls.pendingForMeCount)
        assertEquals("投票安排", summary.polls.latest?.title)
        assertNull(summary.checkIns.latest)
        assertEquals(1, server.requestCount)
    }

    @Test fun contradictoryWorkspaceCountsAreRejectedInsteadOfDisplayed() = runBlocking {
        val bad = JSONObject().put("activeCount", 1).put("pendingForMeCount", 2)
        server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(JSONObject()
            .put("groupId", "group").put("polls", bad).put("checkIns", bad).put("collections", bad).toString()))
        assertFailsWith<IllegalArgumentException> { api.groupWorkspaceSummary("group") }
        Unit
    }
}
