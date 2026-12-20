package com.haochat.mobile.network

import com.haochat.mobile.MainUiState
import com.haochat.mobile.document.DocumentCenterController
import com.haochat.mobile.ui.DocumentCenterView
import com.haochat.mobile.model.Conversation
import com.haochat.mobile.model.GroupConversation
import com.haochat.mobile.model.Session
import com.haochat.mobile.security.SessionStore
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import java.time.LocalDate

class HaoChatApiContractTest {
    @Test fun switchingAwayAndBackInvalidatesAnyPendingEditorOpen() = runBlocking {
        val state = MutableStateFlow(MainUiState(session = session(), documentCenterOpen = true))
        var invalidated = 0
        val center = DocumentCenterController(api, this, state, { throw it }, {}, {}, { invalidated++ })
        server.enqueue(jsonResponse("[]"))
        center.view(DocumentCenterView.GROUP)
        center.view(DocumentCenterView.RECENT)
        assertEquals(2, invalidated)
        withTimeout(5000) { state.first { !it.documentLoading } }
        assertEquals(DocumentCenterView.RECENT, state.value.documentCenterView)
        assertEquals(1, server.requestCount)
    }

    @Test fun doubleCreateThenExitDoesNotOpenEditorOrRefreshAnotherVisit() = runBlocking {
        val state = MutableStateFlow(MainUiState(session = session(), documentCenterOpen = true))
        var opened = 0
        val center = DocumentCenterController(api, this, state, { throw it }, { opened++ }, {}, {})
        server.enqueue(jsonResponse("""{"id":"d","displayName":"周报","kind":"HAOCHAT_RICH_TEXT","status":"AVAILABLE",
            "currentVersion":1,"sensitivity":"INTERNAL","spaceType":"PERSONAL","permissions":["PREVIEW"]}""", 201))
        center.create("周报", false, null)
        center.create("周报", false, null)
        assertTrue(state.value.documentWriting)
        yield()
        center.exit()
        state.value = state.value.copy(documentCenterOpen = true, documentNotice = "new visit")
        val pending = coroutineContext[kotlinx.coroutines.Job]!!.children.toList()
        withTimeout(5000) { pending.forEach { it.join() } }
        assertEquals(1, server.requestCount)
        assertEquals(0, opened)
        assertEquals("new visit", state.value.documentNotice)
    }

    @Test fun conditionalDocumentWritesFollowTheLastAcknowledgedCloudKey() = runBlocking {
        val content = mapOf("blocks" to listOf("A"))
        val draft = """{"fileId":"doc","baseVersion":3,"content":{"blocks":["A"]},"idempotencyKey":"draft:one"}"""
        server.enqueue(jsonResponse(draft))
        server.enqueue(jsonResponse(draft))
        server.enqueue(jsonResponse("""{"fileId":"doc","version":4,"kind":"HAOCHAT_RICH_TEXT",
            "content":{"blocks":["A"]},"etag":"hash","savedAt":"now"}"""))
        val key = api.saveDocumentDraft("doc", 3, content, "draft:one", "")
        val first = JSONObject(server.takeRequest().body.readUtf8())
        assertEquals("", first.getString("expectedDraftKey"))
        assertEquals("draft:one", first.getString("idempotencyKey"))
        assertEquals(key, api.readDocumentDraft("doc")?.key)
        assertEquals("GET", server.takeRequest().method)
        api.saveDocument("doc", 3, content, "MANUAL_SAVE", "one", key)
        val save = JSONObject(server.takeRequest().body.readUtf8())
        assertEquals("draft:one", save.getString("expectedDraftKey"))
        assertEquals("one", save.getString("idempotencyKey"))
    }

    @Test fun groupMentionLinksAreOptionalAndIndependentOfPreviewPermission() = runBlocking {
        server.enqueue(jsonResponse("""[
            {"id":"n1","type":"GROUP_MENTION","resourceType":"MESSAGE","resourceId":"m1","createdAt":"now","groupId":"g1"},
            {"id":"n2","type":"GROUP_MENTION","resourceType":"MESSAGE","resourceId":"m2","createdAt":"now"}]
        """))
        val (current, legacy) = api.notifications()
        assertEquals("g1", current.groupId)
        assertEquals(null, current.bodyPreview)
        assertEquals(null, legacy.groupId)
    }

    @Test fun versionPreviewAndConditionalRestoreReferToDifferentVersions() = runBlocking {
        fun response(version: Int) = jsonResponse("""{"fileId":"doc","version":$version,"kind":"HAOCHAT_RICH_TEXT",
            "content":{"blocks":["A"]},"etag":"hash","savedAt":"now"}""")
        server.enqueue(response(2))
        server.enqueue(response(6))
        server.enqueue(response(7))
        assertEquals(2, api.documentContent("doc", 2).version)
        assertEquals("/api/v1/documents/doc/content?version=2", server.takeRequest().path)
        assertEquals(6, api.restoreDocumentVersion("doc", 2, "command", expectedVersion = 5).version)
        val restore = server.takeRequest()
        assertEquals("POST", restore.method)
        assertEquals("/api/v1/documents/doc/versions/2/restore", restore.path)
        val body = JSONObject(restore.body.readUtf8())
        assertEquals("command", body.getString("idempotencyKey"))
        assertEquals(5, body.getInt("expectedVersion"))
        api.restoreDocumentVersion("doc", 2)
        assertFalse(JSONObject(server.takeRequest().body.readUtf8()).has("expectedVersion"))
    }

    @Test fun documentDraftFavoriteAndRetryUseExistingContracts() = runBlocking {
        server.enqueue(jsonResponse("""{"fileId":"doc","baseVersion":3,"content":{"blocks":["draft"]}}"""))
        server.enqueue(jsonResponse("""{"code":"RESOURCE_NOT_FOUND","message":"DOCUMENT_DRAFT_NOT_FOUND: 草稿不存在"}""", 404))
        server.enqueue(jsonResponse("{}"))
        assertEquals(3, api.documentDraft("doc")?.first)
        assertEquals(null, api.documentDraft("doc"))
        api.setDocumentFavorite("doc", true)
        assertEquals("/api/v1/documents/doc/draft", server.takeRequest().path)
        assertEquals("GET", server.takeRequest().method)
        val favorite = server.takeRequest()
        assertEquals("PUT", favorite.method)
        assertEquals("/api/v1/documents/doc/favorite", favorite.path)
        assertTrue(JSONObject(favorite.body.readUtf8()).getBoolean("favorite"))
        repeat(2) {
            server.enqueue(jsonResponse("""{"id":"m","senderUserId":"me","sequence":7,"messageType":"TEXT","createdAt":"now"}"""))
            api.sendMessage("chat", "test", clientMessageId = "same")
            assertEquals("same", JSONObject(server.takeRequest().body.readUtf8()).getString("clientMessageId"))
        }
    }

    @Test fun cachedIndexDoesNotCarryMessageBodyDraftOrGroupPrivileges() {
        val group = GroupConversation("g", "Team", "OWNER", 42, 70, 1, "body", "now", false, false, "draft")
        val index = com.haochat.mobile.messaging.groupIndex(listOf(group))
        assertFalse(index.contains("body"))
        assertFalse(index.contains("draft"))
        assertEquals("MEMBER", api.decodeGroupIndex(index).single().role)
        assertEquals(70L, api.decodeGroupIndex(index).single().lastSequence)
    }

    @Test
    fun identityLoginPolicyVerificationAndInvitationContractsArePublicAndDeviceBound() = runBlocking {
        server.enqueue(jsonResponse("""{"tenantCode":"demo","tenantName":"示例企业","passwordEnabled":true,
            "emailCodeEnabled":true,"phoneCodeEnabled":false,"invitationRegistrationEnabled":true,
            "openRegistrationEnabled":false}"""))
        server.enqueue(MockResponse().setResponseCode(201).setBody("""{"challengeId":"challenge-1",
            "channel":"EMAIL","channelHint":"m***@example.com","delivered":true,"reviewCode":"123456"}"""))
        server.enqueue(jsonResponse(sessionJson()))
        server.enqueue(jsonResponse("""{"invitationId":"invite-1","tenantCode":"demo","tenantName":"示例企业",
            "username":"member","displayName":"成员","email":"member@example.com","phone":null,
            "remainingUses":1,"expiresAt":"2026-12-13T00:00:00Z"}"""))
        server.enqueue(jsonResponse(sessionJson()))

        assertTrue(api.loginPolicy("demo").emailCodeEnabled)
        assertTrue(api.requestVerificationLogin("demo", "member@example.com", "EMAIL").delivered)
        api.verifyVerificationLogin("challenge-1", "123456")
        assertEquals("member", api.invitation("token-1").username)
        api.acceptInvitation("token-1", null, null, "strong-password-1", null, null)

        val policy = server.takeRequest(); val requestCode = server.takeRequest(); val verify = server.takeRequest()
        val invite = server.takeRequest(); val accept = server.takeRequest()
        assertEquals("/api/v1/identity/login-policy/demo", policy.path)
        assertEquals("EMAIL", JSONObject(requestCode.body.readUtf8()).getString("channel"))
        assertEquals("test-device", verify.getHeader("X-HaoChat-Device-Id"))
        assertEquals("/api/v1/identity/invitations/token-1", invite.path)
        assertEquals("strong-password-1", JSONObject(accept.body.readUtf8()).getString("password"))
    }
    @Test
    fun groupCollectionContractUsesScopedCreateAndPersonalSubmissionEndpoints() = runBlocking {
        val response = """{"id":"task-1","groupId":"group-1","createdBy":"user-1",
            "createdByDisplayName":"管理员","title":"资料收集","description":"说明","status":"OPEN",
            "dueAt":"2026-12-19T00:00:00Z","closedAt":null,"submittedCount":0,"memberCount":3,
            "canManage":true,"mySubmission":null,"fields":[{"id":"field-1","fieldKey":"field_1",
            "label":"项目名称","fieldType":"TEXT","required":true,"sortOrder":0}],"submissions":[]}"""
        repeat(2) { server.enqueue(jsonResponse(response)) }

        api.createCollectionTask("group-1", "资料收集", "说明", "2026-12-19T00:00:00Z",
            listOf(com.haochat.mobile.model.CollectionFieldDefinition("field_4", "到期日", "DATE", false),
                com.haochat.mobile.model.CollectionFieldDefinition("field_1", "项目名称", "TEXT", true),
                com.haochat.mobile.model.CollectionFieldDefinition("field_2", "进度说明", "LONG_TEXT", false),
                com.haochat.mobile.model.CollectionFieldDefinition("field_3", "数量", "NUMBER", true)))
        api.submitCollectionTask("group-1", "task-1", mapOf("field_1" to "华东项目"))

        val create = server.takeRequest(); val submit = server.takeRequest()
        assertEquals("/api/v1/groups/group-1/collection-tasks", create.path)
        val fields = JSONObject(create.body.readUtf8()).getJSONArray("fields")
        assertEquals("项目名称", fields.getJSONObject(1).getString("label"))
        assertEquals(listOf("DATE", "TEXT", "LONG_TEXT", "NUMBER"), (0 until fields.length()).map { fields.getJSONObject(it).getString("fieldType") })
        assertEquals("field_4", fields.getJSONObject(0).getString("fieldKey"))
        assertFalse(fields.getJSONObject(0).getBoolean("required"))
        assertTrue(fields.getJSONObject(1).getBoolean("required"))
        assertEquals("PUT", submit.method)
        assertEquals("华东项目", JSONObject(submit.body.readUtf8()).getJSONObject("values").getString("field_1"))
    }

    @Test
    fun groupCheckInContractUsesPurposeAwareLocationAndMakeupEndpoints() = runBlocking {
        val response = """{"id":"check-1","groupId":"group-1","createdBy":"user-1",
            "createdByDisplayName":"管理员","title":"现场签到","purposeNotice":"仅用于范围核验",
            "latitude":31.23,"longitude":121.47,"radiusMeters":200,"status":"OPEN",
            "startsAt":"2026-12-12T00:00:00Z","endsAt":"2026-12-12T08:00:00Z","closedAt":null,
            "signedCount":0,"memberCount":3,"signedByMe":false,"myMethod":null,"mySignedAt":null,
            "myMakeupStatus":null,"canManage":true,"records":[],"makeupRequests":[]}"""
        repeat(3) { server.enqueue(jsonResponse(response)) }

        api.createGroupCheckIn("group-1", "现场签到", "仅用于范围核验", 31.23, 121.47, 200,
            "2026-12-12T00:00:00Z", "2026-12-12T08:00:00Z")
        api.submitGroupCheckIn("group-1", "check-1", 31.2301, 121.4701, 12.0)
        api.requestGroupCheckInMakeup("group-1", "check-1", "定位服务异常")

        val create = server.takeRequest(); val submit = server.takeRequest(); val makeup = server.takeRequest()
        assertEquals("/api/v1/groups/group-1/check-ins", create.path)
        assertEquals("仅用于范围核验", JSONObject(create.body.readUtf8()).getString("purposeNotice"))
        assertTrue(JSONObject(submit.body.readUtf8()).getBoolean("purposeAcknowledged"))
        assertEquals("/api/v1/groups/group-1/check-ins/check-1/makeup-requests", makeup.path)
    }

    @Test
    fun groupPollContractUsesScopedCreateVoteAndCloseEndpoints() = runBlocking {
        val response = """{"id":"poll-1","groupId":"group-1","createdBy":"user-1",
            "createdByDisplayName":"管理员","title":"发布日期","description":"请选择",
            "pollType":"SINGLE","maxChoices":1,"anonymous":false,"status":"OPEN",
            "closesAt":"2026-12-13T00:00:00Z","closedAt":null,"participantCount":1,"canManage":true,
            "options":[{"id":"option-1","label":"周一","sortOrder":0,"voteCount":1,"selectedByMe":true},
            {"id":"option-2","label":"周二","sortOrder":1,"voteCount":0,"selectedByMe":false}]}"""
        repeat(3) { server.enqueue(jsonResponse(response)) }

        api.createGroupPoll("group-1", "发布日期", "请选择", "SINGLE", 1, false,
            "2026-12-13T00:00:00Z", listOf("周一", "周二"))
        api.voteGroupPoll("group-1", "poll-1", listOf("option-1"))
        api.closeGroupPoll("group-1", "poll-1")

        val create = server.takeRequest(); val vote = server.takeRequest(); val close = server.takeRequest()
        assertEquals("/api/v1/groups/group-1/polls", create.path)
        assertEquals("SINGLE", JSONObject(create.body.readUtf8()).getString("pollType"))
        assertEquals("PUT", vote.method)
        assertEquals("option-1", JSONObject(vote.body.readUtf8()).getJSONArray("optionIds").getString(0))
        assertEquals("CLOSE_GROUP_POLL", JSONObject(close.body.readUtf8()).getString("confirmation"))
    }

    @Test
    fun businessSpaceMembershipActionsUseScopedEndpoints() = runBlocking {
        val response = """{"id":"space-1","name":"华东空间","description":"区域协作",
            "visibility":"TENANT","visibilityDepartmentId":null,"joinRule":"APPROVAL","status":"ACTIVE",
            "membershipStatus":"NONE","memberRole":null,"regions":[],"pendingRequests":[]}"""
        server.enqueue(jsonResponse(response))
        server.enqueue(jsonResponse(response))

        api.cancelBusinessSpaceRequest("space-1")
        api.leaveBusinessSpace("space-1")

        val cancel = server.takeRequest()
        val leave = server.takeRequest()
        assertEquals("POST", cancel.method)
        assertEquals("/api/v1/organization/business-spaces/space-1/join-requests/cancel", cancel.path)
        assertEquals("DELETE", leave.method)
        assertEquals("/api/v1/organization/business-spaces/space-1/members/me", leave.path)
    }

    @Test
    fun notificationPreferenceContractUsesPersonalAndEffectivePreviewStates() = runBlocking {
        server.enqueue(MockResponse().setBody("""
            {"quietHoursEnabled":true,"quietStart":"22:00","quietEnd":"08:00",
             "requestedPreviewEnabled":true,"effectivePreviewEnabled":false,
             "mutedCategories":["GROUP"],"enterprisePreviewEnabled":false,
             "sensitiveScreenCaptureBlocked":true,"dynamicWatermarkEnabled":true}
            """))
        val preference = api.updateNotificationPreference(true, "22:00", "08:00", true, listOf("GROUP"))
        val request = server.takeRequest()
        assertEquals("/api/v1/notifications/preference", request.path)
        assertEquals(true, preference.quietHoursEnabled)
        assertEquals(false, preference.effectivePreviewEnabled)
        assertEquals(listOf("GROUP"), preference.mutedCategories)
        assertTrue(preference.sensitiveScreenCaptureBlocked)
        assertTrue(preference.dynamicWatermarkEnabled)
    }

    @Test
    fun groupCreationUsesTypeAndTemplateContract() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(201).setBody("""
            {"id":"group-1","name":"项目群","role":"OWNER","memberCount":2,"lastSequence":0,
             "unreadCount":0,"pinned":false,"muted":false,"draft":"","description":"项目协作",
             "muteAll":true,"memberListVisibility":"MANAGERS_ONLY","groupType":"PROJECT",
             "templateKey":"project-default"}
            """))
        val group = api.createGroup("项目群", listOf("member-1"), "PROJECT", "project-default")
        val request = server.takeRequest()
        assertEquals("/api/v1/groups", request.path)
        val body = JSONObject(request.body.readUtf8())
        assertEquals("PROJECT", body.getString("groupType"))
        assertEquals("project-default", body.getString("templateKey"))
        assertEquals("PROJECT", group.groupType)
        assertEquals("project-default", group.templateKey)
    }

    @Test
    fun contactPreferenceContractCarriesExternalIdentity() = runBlocking {
        server.enqueue(MockResponse().setBody("""
            {"id":"external-1","username":"vendor","displayName":"供应商人员","employeeNo":null,
             "status":"ACTIVE","primaryDepartmentId":null,"managerUserId":null,"memberType":"EXTERNAL",
             "externalOrganization":"供应商甲","favorite":true,"blocked":true}
            """))
        val member = api.updateContactPreference("external-1", favorite = true, blocked = true)
        val request = server.takeRequest()
        assertEquals("/api/v1/organization/contacts/external-1/preference", request.path)
        assertEquals("EXTERNAL", member.memberType)
        assertEquals("供应商甲", member.externalOrganization)
        assertEquals(true, member.blocked)
    }

    @Test
    fun documentSearchUsesAuthorizedServerViewAndScopeParameters() = runBlocking {
        server.enqueue(jsonResponse("[]"))

        api.documentCenter("SEARCH", scopeId = "scope-1", folderId = "folder-1", query = "安全 制度")

        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("SEARCH", request.requestUrl!!.queryParameter("view"))
        assertEquals("scope-1", request.requestUrl!!.queryParameter("scopeId"))
        assertEquals("folder-1", request.requestUrl!!.queryParameter("folderId"))
        assertEquals("安全 制度", request.requestUrl!!.queryParameter("query"))
    }

    @Test
    fun documentFolderTemplateAndTemplateUseContractsCarryServerScope() = runBlocking {
        val folder = """{"id":"folder-1","parentId":null,"spaceType":"PERSONAL","spaceId":null,
            "name":"制度","status":"ACTIVE"}"""
        val template = """{"id":"template-1","name":"周报","kind":"HAOCHAT_RICH_TEXT",
            "content":{"blocks":["本周完成"]},"active":true}"""
        val document = """{"id":"document-1","displayName":"周报副本","kind":"HAOCHAT_RICH_TEXT",
            "status":"AVAILABLE","currentVersion":1,"sensitivity":"INTERNAL","spaceType":"PERSONAL",
            "spaceId":null,"folderId":"folder-1","favorite":false,
            "permissions":["VIEW_METADATA","PREVIEW","EDIT_CONTENT"]}"""
        server.enqueue(jsonResponse("[$folder]"))
        server.enqueue(jsonResponse(folder, 201))
        server.enqueue(jsonResponse("[$template]"))
        server.enqueue(jsonResponse(template, 201))
        server.enqueue(jsonResponse(document, 201))

        assertEquals("制度", api.documentFolders().single().name)
        api.createDocumentFolder("制度")
        val loadedTemplate = api.documentTemplates().single()
        api.createDocumentTemplate("周报", "HAOCHAT_RICH_TEXT", mapOf("blocks" to listOf("本周完成")))
        api.createNativeDocument("周报副本", loadedTemplate.kind, loadedTemplate.content,
            templateId = loadedTemplate.id, folderId = "folder-1")

        val listFolders = server.takeRequest(); val createFolder = server.takeRequest()
        val listTemplates = server.takeRequest(); val createTemplate = server.takeRequest()
        val createDocument = server.takeRequest()
        assertEquals("/api/v1/documents/folders?spaceType=PERSONAL", listFolders.path)
        assertEquals(JSONObject.NULL, JSONObject(createFolder.body.readUtf8()).get("spaceId"))
        assertEquals("/api/v1/documents/templates", listTemplates.path)
        assertEquals("HAOCHAT_RICH_TEXT", JSONObject(createTemplate.body.readUtf8()).getString("kind"))
        val body = JSONObject(createDocument.body.readUtf8())
        assertEquals("template-1", body.getString("templateId"))
        assertEquals("folder-1", body.getString("folderId"))
        assertEquals("PERSONAL", body.getString("spaceType"))
    }

    private lateinit var server: MockWebServer
    private lateinit var api: HaoChatApi

    private fun sessionJson() = """{"tenantId":"tenant-1","userId":"user-1","displayName":"成员",
        "role":"MEMBER","accessToken":"access-token","refreshToken":"refresh-token",
        "accessExpiresAt":"2026-12-12T01:00:00Z","refreshExpiresAt":"2026-12-26T00:00:00Z"}"""

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        api = HaoChatApi(
            baseUrl = server.url("/").toString(),
            deviceId = "test-device",
            deviceName = "contract-test",
            sessions = InMemorySessionStore(session()),
            client = OkHttpClient(),
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `opening a direct conversation sends peer user id`() = runBlocking {
        server.enqueue(jsonResponse(directConversationJson()))

        api.openConversation("peer-42")

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/v1/messaging/conversations", request.path)
        assertEquals("peer-42", JSONObject(request.body.readUtf8()).getString("peerUserId"))
        assertEquals("Bearer access-token", request.getHeader("Authorization"))
    }

    @Test
    fun `identity profile reads only current authenticated account`() = runBlocking {
        server.enqueue(jsonResponse("""{"id":"user-1","tenantId":"tenant-1","username":"member",
            "displayName":"测试成员","status":"ACTIVE","role":"MEMBER","tenantCode":"demo",
            "tenantName":"示例企业","deviceId":"device-1","deviceName":"Android 手机",
            "devicePlatform":"ANDROID"}"""))

        val identity = api.identity()

        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/api/v1/identity/me", request.path)
        assertEquals("Bearer access-token", request.getHeader("Authorization"))
        assertEquals("示例企业", identity.tenantName)
        assertEquals("member", identity.username)
        assertEquals("Android 手机", identity.deviceName)
    }

    @Test
    fun `organization browsing uses tenant scoped departments and explicit department query`() = runBlocking {
        server.enqueue(jsonResponse("""[{"id":"dep-root","parentId":null,"name":"研发中心",
            "sortOrder":10,"status":"ACTIVE"},{"id":"dep-child","parentId":"dep-root","name":"平台组",
            "sortOrder":20,"status":"ACTIVE"}]"""))
        server.enqueue(jsonResponse("""[{"id":"user-2","username":"member2","displayName":"成员二",
            "employeeNo":"E002","phone":null,"email":null,"status":"ACTIVE","managerUserId":"manager-1",
            "primaryDepartmentId":"dep-child"}]"""))

        val departments = api.departments()
        val members = api.directory("成员", "dep-child")

        val departmentRequest = server.takeRequest()
        val memberRequest = server.takeRequest()
        assertEquals("/api/v1/organization/departments", departmentRequest.path)
        assertEquals("/api/v1/organization/directory?keyword=%E6%88%90%E5%91%98&departmentId=dep-child",
            memberRequest.path)
        assertEquals("dep-root", departments.first().id)
        assertEquals("dep-child", members.single().primaryDepartmentId)
        assertEquals("manager-1", members.single().managerUserId)
        assertEquals("Bearer access-token", memberRequest.getHeader("Authorization"))
    }

    @Test
    fun `direct preference update preserves existing draft`() = runBlocking {
        server.enqueue(jsonResponse(directConversationJson(draft = "稍后发送")))
        val conversation = Conversation(
            "conversation-1", "peer-42", "同事", 8, 2, "收到", "2026-12-05T04:00:00Z",
            pinned = false, muted = false, draft = "稍后发送",
        )

        api.updateConversationPreference(conversation, pinned = true, muted = true)

        val request = server.takeRequest()
        val body = JSONObject(request.body.readUtf8())
        assertEquals("PUT", request.method)
        assertEquals("/api/v1/messaging/conversations/conversation-1/preference", request.path)
        assertTrue(body.getBoolean("pinned"))
        assertTrue(body.getBoolean("muted"))
        assertEquals("稍后发送", body.getString("draft"))
    }

    @Test
    fun `group preference update preserves existing draft`() = runBlocking {
        server.enqueue(jsonResponse(groupConversationJson(draft = "群聊草稿")))
        val group = GroupConversation(
            "group-1", "项目群", "MEMBER", 6, 5, 0, "进度同步", "2026-12-05T04:00:00Z",
            pinned = false, muted = false, draft = "群聊草稿",
        )

        api.updateGroupPreference(group, pinned = true, muted = false)

        val request = server.takeRequest()
        val body = JSONObject(request.body.readUtf8())
        assertEquals("PUT", request.method)
        assertEquals("/api/v1/groups/group-1/preference", request.path)
        assertTrue(body.getBoolean("pinned"))
        assertFalse(body.getBoolean("muted"))
        assertEquals("群聊草稿", body.getString("draft"))
    }

    @Test
    fun `directory keyword is encoded as one query parameter`() = runBlocking {
        server.enqueue(jsonResponse("[]"))

        api.directory("张 三+研发")

        val url = server.takeRequest().requestUrl!!
        assertEquals("/api/v1/organization/directory", url.encodedPath)
        assertEquals("张 三+研发", url.queryParameter("keyword"))
        assertFalse(url.toString().contains("张 三"))
    }

    @Test
    fun `approval task and mine lists use separate read only endpoints`() = runBlocking {
        server.enqueue(jsonResponse("""[{"id":"task-1","instanceId":"instance-1","title":"出差申请",
            "applicantName":"体验成员","stepIndex":0,"stepName":"部门负责人","mode":"SINGLE",
            "status":"PENDING","createdAt":"2026-12-05T10:00:00Z"}]"""))
        server.enqueue(jsonResponse("""[{"id":"instance-2","title":"请假申请","definitionName":"请假",
            "applicantName":"测试成员","status":"APPROVED","currentStep":1,
            "submittedAt":"2026-12-05T08:00:00Z"}]"""))

        val tasks = api.approvalTasks()
        val mine = api.approvalInstances()

        assertEquals("/api/v1/approvals/tasks", server.takeRequest().path)
        assertEquals("/api/v1/approvals/instances?view=MINE", server.takeRequest().path)
        assertEquals("instance-1", tasks.single().instanceId)
        assertEquals("部门负责人", tasks.single().stepName)
        assertEquals("APPROVED", mine.single().status)
    }

    @Test
    fun `watching approvals use explicit watcher scoped view`() = runBlocking {
        server.enqueue(jsonResponse("""[{"id":"instance-3","title":"文件外发",
            "definitionName":"文件外发申请","applicantName":"申请人","status":"PENDING",
            "currentStep":1,"submittedAt":"2026-12-06T00:30:00Z"}]"""))

        val watching = api.approvalInstances("WATCHING")

        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/api/v1/approvals/instances?view=WATCHING", request.path)
        assertEquals("instance-3", watching.single().id)
    }

    @Test
    fun `approval detail parses form fields and trace without write request`() = runBlocking {
        server.enqueue(jsonResponse("""{
            "id":"instance-1","definitionId":"definition-1","definitionName":"请假","definitionVersion":2,
            "applicantUserId":"user-1","applicantName":"测试成员","title":"年度休假",
            "formData":{"reason":"家庭安排","days":2},"status":"PENDING","currentStep":0,
            "submittedAt":"2026-12-05T08:00:00Z","completedAt":null,
            "tasks":[{"id":"task-1","stepIndex":0,"stepName":"部门负责人","mode":"ALL",
            "roundNo":2,"assigneeUserId":"user-2","assigneeName":"审批人","status":"PENDING",
            "decision":null,"opinion":null,"createdAt":"2026-12-05T08:01:00Z","decidedAt":null}],
            "traces":[{"action":"SUBMITTED","actorUserId":"user-1","actorName":"测试成员",
            "opinion":"请审批","fromStep":null,"toStep":0,"fromStatus":null,"toStatus":"PENDING",
            "deviceId":null,"sessionId":null,"requestId":"request-1","createdAt":"2026-12-05T08:00:00Z"}],
            "attachments":[{"fileId":"file-1","displayName":"证明.pdf","mediaType":"application/pdf",
            "sizeBytes":2048,"previewSupported":true,"permissions":["VIEW_METADATA","PREVIEW"]}]}"""))

        val detail = api.approvalInstance("instance-1")

        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/api/v1/approvals/instances/instance-1", request.path)
        assertEquals(listOf("days" to "2", "reason" to "家庭安排"), detail.formFields)
        assertEquals("SUBMITTED", detail.traces.single().action)
        assertEquals("请审批", detail.traces.single().opinion)
        assertEquals("file-1", detail.attachments.single().fileId)
        assertEquals(setOf("VIEW_METADATA", "PREVIEW"), detail.attachments.single().permissions)
        assertEquals("user-1", detail.applicantUserId)
        assertEquals("审批人", detail.tasks.single().assigneeName)
        assertEquals(2, detail.tasks.single().roundNo)
    }

    @Test
    fun `attendance overview uses only current user read endpoints`() = runBlocking {
        server.enqueue(jsonResponse("""{
            "date":"2026-12-05","calendarDay":null,
            "assignment":{"groupId":"group-1","groupName":"研发考勤组","groupType":"FIXED",
            "shiftId":"shift-1","shiftName":"标准班","shiftType":"FIXED","startTime":"09:00:00",
            "endTime":"18:00:00","latestStartTime":"09:05:00","requiredMinutes":null,"breakMinutes":60},
            "assignmentReason":null,"records":[{"id":"clock-1","userId":"user-1","username":"member",
            "displayName":"测试成员","workDate":"2026-12-05","clockType":"IN","method":"WIFI",
            "wifiIdentifier":null,"latitude":null,"longitude":null,"locationLabel":null,"note":null,
            "privacyAcknowledged":true,"clockedAt":"2026-12-05T01:00:00Z"}]}"""))
        server.enqueue(jsonResponse("""[{"userId":"user-1","leaveTypeId":"leave-1","code":"ANNUAL",
            "name":"年假","year":2026,"allocatedMinutes":4800,"usedMinutes":480,"remainingMinutes":4320,
            "allowOverdraft":false,"minimumUnitMinutes":60}]"""))
        server.enqueue(jsonResponse("""[{"id":"request-1","userId":"user-1","displayName":"测试成员",
            "leaveTypeId":"leave-1","leaveTypeName":"年假","startDate":"2026-12-08","endDate":"2026-12-08",
            "durationUnit":"DAY","requestedMinutes":480,"reason":"个人安排","approvalInstanceId":"instance-1",
            "status":"PENDING","appliedAt":"2026-12-05T08:00:00Z","decidedAt":null,"cancelledAt":null}]"""))

        val today = api.attendanceToday()
        val balances = api.leaveBalances(2026)
        val requests = api.leaveRequests()

        val recorded = listOf(server.takeRequest(), server.takeRequest(), server.takeRequest())
        assertEquals(listOf("GET", "GET", "GET"), recorded.map { it.method })
        assertEquals("/api/v1/attendance/today", recorded[0].path)
        assertEquals("/api/v1/attendance/leave-balances?year=2026", recorded[1].path)
        assertEquals("/api/v1/attendance/leave-requests", recorded[2].path)
        assertEquals("标准班", today.shiftName)
        assertEquals("IN", today.records.single().clockType)
        assertEquals(4320, balances.single().remainingMinutes)
        assertEquals("PENDING", requests.single().status)
        assertEquals("instance-1", requests.single().approvalInstanceId)
    }

    @Test
    fun `wifi and field clock requests keep location fields mutually exclusive`() = runBlocking {
        val today = """{"date":"2026-12-06","calendarDay":{"name":"工作日","dayType":"WORKDAY",
            "nonWorking":false},"assignment":null,"assignmentReason":"已打卡","records":[]}"""
        server.enqueue(jsonResponse(today, 201))
        server.enqueue(jsonResponse(today, 201))

        api.clockAttendance("IN", "WIFI", wifiIdentifier = "office-5g", note = "上班")
        api.clockAttendance("OUT", "FIELD", latitude = 31.2304, longitude = 121.4737,
            locationLabel = "客户现场", note = "外勤结束", privacyAcknowledged = true)

        val wifi = JSONObject(server.takeRequest().body.readUtf8())
        val field = JSONObject(server.takeRequest().body.readUtf8())
        assertEquals("WIFI", wifi.getString("method"))
        assertEquals("office-5g", wifi.getString("wifiIdentifier"))
        assertTrue(wifi.isNull("latitude"))
        assertFalse(wifi.getBoolean("privacyAcknowledged"))
        assertEquals("FIELD", field.getString("method"))
        assertTrue(field.isNull("wifiIdentifier"))
        assertEquals(31.2304, field.getDouble("latitude"))
        assertEquals("客户现场", field.getString("locationLabel"))
        assertTrue(field.getBoolean("privacyAcknowledged"))
    }

    @Test
    fun `attendance history and summary request only the signed in member scope`() = runBlocking {
        server.enqueue(jsonResponse("""[{"userId":"user-1","username":"member","displayName":"测试成员",
            "date":"2026-12-06","calendarDay":null,"groupId":null,"groupName":null,"groupType":null,
            "shiftId":null,"shiftName":"标准班","statusCode":"NORMAL","statusDescription":"考勤正常",
            "clocks":[{"id":"clock-1","clockType":"IN","clockedAt":"2026-12-06T01:00:00Z"}],
            "corrections":[]}]"""))
        server.enqueue(jsonResponse("""[{"userId":"user-1","username":"member","displayName":"测试成员",
            "from":"2026-12-01","to":"2026-12-06","totalDays":6,"workingDays":5,"normalDays":4,
            "abnormalDays":1,"leaveDays":0,"nonWorkingDays":1,"unassignedDays":0,"correctedDays":0,
            "statusCounts":{"NORMAL":4,"LATE":1,"NON_WORKING":1}}]"""))

        val from = LocalDate.parse("2026-12-01")
        val to = LocalDate.parse("2026-12-06")
        val results = api.attendanceResults(from, to)
        val summary = api.attendanceSummary(from, to)

        val historyRequest = server.takeRequest()
        val summaryRequest = server.takeRequest()
        assertEquals("/api/v1/attendance/results?from=2026-12-01&to=2026-12-06", historyRequest.path)
        assertEquals("/api/v1/attendance/summary?from=2026-12-01&to=2026-12-06", summaryRequest.path)
        assertFalse(historyRequest.requestUrl!!.queryParameterNames.contains("userId"))
        assertFalse(summaryRequest.requestUrl!!.queryParameterNames.contains("userId"))
        assertEquals("NORMAL", results.single().statusCode)
        assertEquals(1, results.single().clockCount)
        assertEquals(1, summary?.abnormalDays)
    }

    @Test
    fun `approved leave cancellation uses exact confirmation phrase`() = runBlocking {
        server.enqueue(jsonResponse("""{"id":"leave-1","userId":"user-1","displayName":"测试成员",
            "leaveTypeId":"type-1","leaveTypeName":"年假","startDate":"2026-12-08","endDate":"2026-12-08",
            "durationUnit":"DAY","requestedMinutes":480,"reason":"安排","approvalInstanceId":"instance-1",
            "status":"CANCELLED","appliedAt":"2026-12-05T08:00:00Z","decidedAt":"2026-12-05T09:00:00Z",
            "cancelledAt":"2026-12-06T00:00:00Z"}"""))

        val cancelled = api.cancelApprovedLeave("leave-1", "计划取消")

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/v1/attendance/leave-requests/leave-1/cancel", request.path)
        val body = JSONObject(request.body.readUtf8())
        assertEquals("计划取消", body.getString("reason"))
        assertEquals("CANCEL_APPROVED_LEAVE", body.getString("confirmation"))
        assertEquals("CANCELLED", cancelled.status)
    }

    @Test
    fun `device center reads current account devices without mutation`() = runBlocking {
        server.enqueue(jsonResponse("""[{"id":"device-1","name":"Pixel 2","platform":"ANDROID",
            "trustStatus":"TRUSTED","riskStatus":"NORMAL","firstSeenAt":"2026-12-01T08:00:00Z",
            "lastActiveAt":"2026-12-05T12:00:00Z","current":true,"activeSessionCount":1}]"""))

        val devices = api.devices()

        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/api/v1/identity/devices", request.path)
        assertTrue(devices.single().current)
        assertEquals("TRUSTED", devices.single().trustStatus)
        assertEquals(1, devices.single().activeSessionCount)
    }

    @Test
    fun `file library lists available authorized files with get`() = runBlocking {
        server.enqueue(jsonResponse("""[{"id":"file-1","displayName":"项目说明.pdf","mediaType":"application/pdf",
            "sizeBytes":2048,"status":"AVAILABLE","currentVersion":2,"locationCode":"MY_FILES",
            "deletedAt":null,"createdAt":"2026-12-05T08:00:00Z","canRestore":false}]"""))

        val files = api.fileLibrary()

        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/api/v1/files?status=AVAILABLE", request.path)
        assertEquals("项目说明.pdf", files.single().displayName)
        assertEquals(2, files.single().currentVersion)
        assertFalse(files.single().canRestore)
    }

    @Test
    fun `file search encodes query and remains read only`() = runBlocking {
        server.enqueue(jsonResponse("[]"))

        api.searchFiles("项目 说明+PDF")

        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/api/v1/files/search", request.requestUrl!!.encodedPath)
        assertEquals("项目 说明+PDF", request.requestUrl!!.queryParameter("query"))
    }

    @Test
    fun `file versions preserve source version and use scoped read endpoint`() = runBlocking {
        server.enqueue(jsonResponse("""[{
            "versionNo":3,"mediaType":"application/pdf","sizeBytes":4096,
            "sha256":"abc123","createdBy":"user-1","sourceVersion":1,
            "createdAt":"2026-12-05T15:00:00Z"}]"""))

        val versions = api.fileVersions("file-1")

        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/api/v1/files/file-1/versions", request.path)
        assertEquals(3, versions.single().versionNo)
        assertEquals(1, versions.single().sourceVersion)
        assertEquals("abc123", versions.single().sha256)
    }

    @Test
    fun `new file version is multipart and scoped to selected file`() = runBlocking {
        server.enqueue(jsonResponse("""{"id":"file-1","displayName":"方案.pdf",
            "mediaType":"application/pdf","sizeBytes":3,"previewSupported":true,
            "permissions":["VIEW_METADATA","EDIT_CONTENT","CREATE_VERSION"]}""", 201))

        api.uploadFileVersion("file-1", "方案.pdf", "application/pdf", byteArrayOf(1, 2, 3))

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/v1/files/file-1/versions", request.path)
        assertTrue(request.getHeader("Content-Type")!!.startsWith("multipart/form-data; boundary="))
        val body = request.body.readUtf8()
        assertTrue(body.contains("name=\"file\"; filename=\"方案.pdf\""))
        assertTrue(body.contains("Content-Type: application/pdf"))
    }

    @Test
    fun `historical version restore creates through exact version endpoint`() = runBlocking {
        server.enqueue(jsonResponse("""{"id":"file-1","displayName":"方案.pdf",
            "mediaType":"application/pdf","sizeBytes":2048,"previewSupported":true,
            "permissions":["VIEW_METADATA","CREATE_VERSION"]}""", 201))

        api.restoreFileVersion("file-1", 2)

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/v1/files/file-1/versions/2/restore", request.path)
        assertEquals(0, JSONObject(request.body.readUtf8()).length())
    }

    @Test
    fun `file lifecycle mutations use scoped endpoints and explicit delete confirmation`() = runBlocking {
        val fileJson = """{"id":"file-1","displayName":"新名称.pdf","mediaType":"application/pdf",
            "sizeBytes":2048,"previewSupported":true,"permissions":["VIEW_METADATA","RENAME"]}"""
        server.enqueue(jsonResponse(fileJson))
        server.enqueue(jsonResponse("", 204))
        server.enqueue(jsonResponse(fileJson))

        api.renameFile("file-1", "新名称.pdf")
        api.deleteFile("file-1")
        api.restoreFile("file-1")

        val rename = server.takeRequest()
        val delete = server.takeRequest()
        val restore = server.takeRequest()
        assertEquals("PUT", rename.method)
        assertEquals("/api/v1/files/file-1/name", rename.path)
        assertEquals("新名称.pdf", JSONObject(rename.body.readUtf8()).getString("displayName"))
        assertEquals("DELETE", delete.method)
        assertEquals("/api/v1/files/file-1", delete.path)
        assertEquals("DELETE", JSONObject(delete.body.readUtf8()).getString("confirmation"))
        assertEquals("POST", restore.method)
        assertEquals("/api/v1/files/file-1/restore", restore.path)
    }

    @Test
    fun `file move and copy submit only supported location and preserve copy name`() = runBlocking {
        val movedJson = """{"id":"file-1","displayName":"方案.pdf","mediaType":"application/pdf",
            "sizeBytes":2048,"previewSupported":true,"currentVersion":2,"locationCode":"TEAM",
            "permissions":["VIEW_METADATA","MOVE","COPY"]}"""
        val copiedJson = """{"id":"file-2","displayName":"方案副本.pdf","mediaType":"application/pdf",
            "sizeBytes":2048,"previewSupported":true,"currentVersion":1,"locationCode":"PERSONAL",
            "permissions":["VIEW_METADATA","MOVE","COPY"]}"""
        server.enqueue(jsonResponse(movedJson))
        server.enqueue(jsonResponse(copiedJson, 201))

        val moved = api.moveFile("file-1", "TEAM")
        val copied = api.copyFile("file-1", "方案副本.pdf", "PERSONAL")

        val move = server.takeRequest()
        val copy = server.takeRequest()
        assertEquals("PUT", move.method)
        assertEquals("/api/v1/files/file-1/location", move.path)
        assertEquals("TEAM", JSONObject(move.body.readUtf8()).getString("locationCode"))
        assertEquals("POST", copy.method)
        assertEquals("/api/v1/files/file-1/copies", copy.path)
        val copyBody = JSONObject(copy.body.readUtf8())
        assertEquals("方案副本.pdf", copyBody.getString("displayName"))
        assertEquals("PERSONAL", copyBody.getString("locationCode"))
        assertEquals(2, moved.currentVersion)
        assertEquals("TEAM", moved.locationCode)
        assertEquals("file-2", copied.id)
    }

    @Test
    fun `existing file can be sent only through scoped direct or group message endpoint`() = runBlocking {
        val message = """{"id":"message-1","senderUserId":"user-1","sequence":3,"content":"",
            "messageType":"FILE","fileId":"file-1","createdAt":"2026-12-06T00:10:00Z",
            "recalledAt":null,"important":false}"""
        server.enqueue(jsonResponse(message, 201))
        server.enqueue(jsonResponse(message.replace("message-1", "message-2"), 201))

        api.sendFileMessage("conversation-1", false, "file-1")
        api.sendFileMessage("group-1", true, "file-1")

        val direct = server.takeRequest()
        val group = server.takeRequest()
        assertEquals("/api/v1/messaging/conversations/conversation-1/file-messages", direct.path)
        assertEquals("/api/v1/groups/group-1/file-messages", group.path)
        listOf(direct, group).forEach { request ->
            assertEquals("POST", request.method)
            val body = JSONObject(request.body.readUtf8())
            assertEquals("file-1", body.getString("fileId"))
            assertTrue(body.getString("clientMessageId").isNotBlank())
        }
    }

    @Test
    fun `voice message uses scoped endpoint stable client id and heard receipt`() = runBlocking {
        val directMessage = """{"id":"voice-1","conversationId":"conversation-1","senderUserId":"user-1",
            "sequence":4,"content":null,"messageType":"VOICE","fileId":"file-voice",
            "voiceDurationSeconds":7,"heardByMe":true,"createdAt":"2026-12-13T00:10:00Z",
            "recalledAt":null,"important":false}"""
        val groupMessage = directMessage.replace("voice-1", "voice-2")
            .replace("\"conversationId\":\"conversation-1\"", "\"groupId\":\"group-1\"")
            .replace("\"heardByMe\":true", "\"heardByMe\":false")
        server.enqueue(jsonResponse(directMessage, 201))
        server.enqueue(jsonResponse(groupMessage, 201))
        server.enqueue(jsonResponse("""{"messageId":"voice-2","userId":"user-1","heardAt":"2026-12-13T00:11:00Z"}"""))

        val direct = api.sendVoiceMessage("conversation-1", false, "file-voice", 7, "client-voice-1")
        val group = api.sendVoiceMessage("group-1", true, "file-voice", 7, "client-voice-2")
        api.markVoiceHeard("group-1", true, "voice-2")

        val directRequest = server.takeRequest()
        val groupRequest = server.takeRequest()
        val heardRequest = server.takeRequest()
        assertEquals("/api/v1/messaging/conversations/conversation-1/voice-messages", directRequest.path)
        assertEquals("/api/v1/groups/group-1/voice-messages", groupRequest.path)
        assertEquals("client-voice-1", JSONObject(directRequest.body.readUtf8()).getString("clientMessageId"))
        assertEquals(7, JSONObject(groupRequest.body.readUtf8()).getInt("durationSeconds"))
        assertEquals("/api/v1/groups/group-1/messages/voice-2/heard", heardRequest.path)
        assertEquals(7, direct.voiceDurationSeconds)
        assertEquals(false, group.heardByMe)
    }

    @Test
    fun `recycle bin requests only deleted authorized files`() = runBlocking {
        server.enqueue(jsonResponse("""[{"id":"file-1","displayName":"旧方案.pdf",
            "mediaType":"application/pdf","sizeBytes":2048,"status":"DELETED","currentVersion":2,
            "locationCode":"MY_FILES","createdAt":"2026-12-05T08:00:00Z","canRestore":true}]"""))

        val files = api.fileLibrary("DELETED")

        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/api/v1/files?status=DELETED", request.path)
        assertTrue(files.single().canRestore)
        assertEquals("DELETED", files.single().status)
    }

    @Test
    fun `single notification read uses scoped endpoint`() = runBlocking {
        server.enqueue(jsonResponse("""{"notificationId":"notice-1","read":true,"affected":1}"""))

        api.markNotificationRead("notice-1")

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/v1/notifications/notice-1/read", request.path)
    }

    @Test
    fun `notification list retains server resource identity for safe navigation`() = runBlocking {
        server.enqueue(jsonResponse("""[{
            "id":"notice-1","type":"APPROVAL_TRANSFERRED","actorUserId":"user-2",
            "actorDisplayName":"审批人","resourceType":"APPROVAL","resourceId":"instance-1",
            "bodyPreview":"有一项审批已转交给你","readAt":null,"createdAt":"2026-12-05T16:00:00Z"}]"""))

        val notifications = api.notifications(unreadOnly = true)

        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/api/v1/notifications?unreadOnly=true&limit=100", request.path)
        assertEquals("APPROVAL", notifications.single().resourceType)
        assertEquals("instance-1", notifications.single().resourceId)
        assertEquals("审批人", notifications.single().actorDisplayName)
    }

    @Test
    fun `latest announcement and explicit confirmation use scoped group endpoints`() = runBlocking {
        val announcement = """{"id":"announcement-1","groupId":"group-1","content":"请确认发布窗口",
            "publishedBy":"user-1","publishedByDisplayName":"管理员","publishedAt":"2026-12-05T08:00:00Z",
            "confirmedCount":2,"confirmedByMe":false}"""
        server.enqueue(jsonResponse(announcement))
        server.enqueue(jsonResponse(announcement.replace("\"confirmedByMe\":false", "\"confirmedByMe\":true")))

        val latest = api.latestAnnouncement("group-1", "研发群")
        val confirmed = api.confirmAnnouncement("group-1", "研发群", "announcement-1")

        val read = server.takeRequest()
        val write = server.takeRequest()
        assertEquals("GET", read.method)
        assertEquals("/api/v1/groups/group-1/announcements/latest", read.path)
        assertEquals("POST", write.method)
        assertEquals("/api/v1/groups/group-1/announcements/announcement-1/confirm", write.path)
        assertEquals("研发群", latest!!.groupName)
        assertTrue(confirmed.confirmedByMe)
    }

    @Test
    fun `announcement publication uses current group and preserves confirmation state`() = runBlocking {
        server.enqueue(jsonResponse("""{"id":"announcement-2","groupId":"group-1","content":"今晚发布",
            "publishedBy":"user-1","publishedByDisplayName":"管理员","publishedAt":"2026-12-05T14:00:00Z",
            "confirmedCount":1,"confirmedByMe":true}"""))

        val announcement = api.publishAnnouncement("group-1", "交付群", "今晚发布")

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/v1/groups/group-1/announcements", request.path)
        assertEquals("今晚发布", JSONObject(request.body.readUtf8()).getString("content"))
        assertEquals("交付群", announcement.groupName)
        assertTrue(announcement.confirmedByMe)
    }

    @Test
    fun `group without announcement returns empty result`() = runBlocking {
        server.enqueue(jsonResponse(""))

        assertEquals(null, api.latestAnnouncement("group-1", "研发群"))
        assertEquals("GET", server.takeRequest().method)
    }

    @Test
    fun `message discovery merges typed read only contracts`() = runBlocking {
        server.enqueue(jsonResponse("""[{"messageId":"direct-1","conversationId":"conversation-1",
            "senderUserId":"user-2","content":"项目进度","createdAt":"2026-12-05T08:00:00Z"}]"""))
        server.enqueue(jsonResponse("""[{"messageId":"group-1-message","groupId":"group-1",
            "senderUserId":"user-3","content":"群项目进度","createdAt":"2026-12-05T09:00:00Z"}]"""))
        server.enqueue(jsonResponse("""[{"messageId":"favorite-1","conversationId":"conversation-1",
            "senderUserId":"user-2","messageType":"TEXT","fileId":null,"content":"收藏内容",
            "recalled":false,"favoritedAt":"2026-12-05T10:00:00Z"}]"""))
        server.enqueue(jsonResponse("[]"))

        val direct = api.searchDirectMessages("项目 进度")
        val groups = api.searchGroupMessages("项目 进度")
        val favorites = api.directFavorites() + api.groupFavorites()

        val requests = List(4) { server.takeRequest() }
        assertTrue(requests.all { it.method == "GET" })
        assertEquals("项目 进度", requests[0].requestUrl!!.queryParameter("query"))
        assertEquals("/api/v1/groups/search/messages", requests[1].requestUrl!!.encodedPath)
        assertEquals("/api/v1/messaging/favorites?limit=100", requests[2].path)
        assertEquals("/api/v1/groups/favorites?limit=100", requests[3].path)
        assertFalse(direct.single().group)
        assertTrue(groups.single().group)
        assertEquals("收藏内容", favorites.single().content)
    }

    @Test
    fun `message search favorites and context keep the selected chat scope`() = runBlocking {
        repeat(6) { server.enqueue(jsonResponse("[]")) }
        api.searchDirectMessages("加号+%_", "d&1")
        api.searchGroupMessages("查找", "g1")
        api.directFavorites("d1")
        api.groupFavorites("g1")
        api.messageContext("d1", false, "m1")
        api.messageContext("g1", true, "m2")
        val calls = List(6) { server.takeRequest() }
        assertTrue(calls.all { it.method == "GET" })
        assertEquals("加号+%_", calls[0].requestUrl!!.queryParameter("query"))
        assertEquals("d&1", calls[0].requestUrl!!.queryParameter("conversationId"))
        assertEquals("g1", calls[1].requestUrl!!.queryParameter("groupId"))
        assertEquals("d1", calls[2].requestUrl!!.queryParameter("conversationId"))
        assertEquals("g1", calls[3].requestUrl!!.queryParameter("groupId"))
        assertEquals("/api/v1/messaging/conversations/d1/messages/m1/context", calls[4].path)
        assertEquals("/api/v1/groups/g1/messages/m2/context", calls[5].path)
    }

    @Test
    fun `direct and group collaboration actions use scoped message endpoints`() = runBlocking {
        server.enqueue(jsonResponse(""))
        server.enqueue(jsonResponse(""))
        server.enqueue(jsonResponse("""{"messageId":"message-3","confirmedCount":2,
            "requiredCount":4,"confirmedByMe":true,"pendingUserIds":[]}"""))
        server.enqueue(jsonResponse("""{"messageId":"message-4","confirmedCount":1,
            "requiredCount":3,"confirmedByMe":false,"pendingUserIds":[]}"""))

        api.favoriteMessage("conversation-1", "message-1", group = false)
        api.unfavoriteMessage("group-1", "message-2", group = true)
        val directConfirmation = api.confirmImportant("conversation-1", "message-3", group = false)
        val groupConfirmation = api.messageConfirmation("group-1", "message-4", group = true)

        val requests = List(4) { server.takeRequest() }
        assertEquals("POST", requests[0].method)
        assertEquals("/api/v1/messaging/conversations/conversation-1/messages/message-1/favorite", requests[0].path)
        assertEquals("DELETE", requests[1].method)
        assertEquals("/api/v1/groups/group-1/messages/message-2/favorite", requests[1].path)
        assertEquals("POST", requests[2].method)
        assertEquals("/api/v1/messaging/conversations/conversation-1/messages/message-3/confirm", requests[2].path)
        assertEquals("GET", requests[3].method)
        assertEquals("/api/v1/groups/group-1/messages/message-4/confirmations", requests[3].path)
        assertTrue(directConfirmation.confirmedByMe)
        assertEquals(3, groupConfirmation.requiredCount)
    }

    @Test
    fun `message parser retains collaboration metadata without changing sequence`() = runBlocking {
        server.enqueue(jsonResponse("""[{"id":"message-1","conversationId":"conversation-1",
            "senderUserId":"user-2","sequence":42,"content":"已更新","messageType":"TEXT",
            "createdAt":"2026-12-05T10:00:00Z","recalledAt":null,"fileId":null,
            "replyToMessageId":"message-0","important":true,"editedAt":"2026-12-05T10:01:00Z"}]"""))

        val message = api.messages("conversation-1", afterSequence = 41).single()

        assertEquals(42, message.sequence)
        assertEquals("message-0", message.replyToMessageId)
        assertTrue(message.important)
        assertEquals("2026-12-05T10:01:00Z", message.editedAt)
    }

    @Test
    fun `direct and group replies carry only their scoped reply target`() = runBlocking {
        server.enqueue(jsonResponse("""{"id":"direct-reply","conversationId":"conversation-1",
            "senderUserId":"user-1","sequence":9,"content":"收到","messageType":"TEXT",
            "createdAt":"2026-12-05T10:00:00Z","recalledAt":null,"replyToMessageId":"message-1"}"""))
        server.enqueue(jsonResponse("""{"id":"group-reply","groupId":"group-1","senderUserId":"user-1",
            "senderDisplayName":"测试成员","sequence":10,"content":"跟进","messageType":"TEXT",
            "createdAt":"2026-12-05T10:01:00Z","recalledAt":null,"replyToMessageId":"message-2"}"""))

        api.sendMessage("conversation-1", "收到", replyToMessageId = "message-1")
        api.sendGroupMessage("group-1", "跟进", replyToMessageId = "message-2")

        val direct = server.takeRequest()
        val group = server.takeRequest()
        assertEquals("message-1", JSONObject(direct.body.readUtf8()).getString("replyToMessageId"))
        val groupBody = JSONObject(group.body.readUtf8())
        assertEquals("message-2", groupBody.getString("replyToMessageId"))
        assertFalse(groupBody.getBoolean("mentionAll"))
        assertEquals(0, groupBody.getJSONArray("mentionedUserIds").length())
    }

    @Test
    fun `message mutation and important send contracts stay conversation scoped`() = runBlocking {
        server.enqueue(jsonResponse(messageJson("edited-direct", "conversationId", "conversation-1", 11,
            editedAt = "2026-12-05T10:02:00Z")))
        server.enqueue(jsonResponse(messageJson("recalled-group", "groupId", "group-1", 12,
            recalledAt = "2026-12-05T10:03:00Z")))
        server.enqueue(jsonResponse(messageJson("important-direct", "conversationId", "conversation-1", 13,
            important = true)))

        val edited = api.editMessage("conversation-1", "message-1", "更新内容", group = false)
        val recalled = api.recallMessage("group-1", "message-2", group = true)
        val important = api.sendGroupMessage("group-1", "请确认", important = true,
            deliveryReason = "紧急制度确认")

        val editRequest = server.takeRequest()
        val recallRequest = server.takeRequest()
        val importantRequest = server.takeRequest()
        assertEquals("PATCH", editRequest.method)
        assertEquals("/api/v1/messaging/conversations/conversation-1/messages/message-1", editRequest.path)
        assertEquals("更新内容", JSONObject(editRequest.body.readUtf8()).getString("content"))
        assertEquals("POST", recallRequest.method)
        assertEquals("/api/v1/groups/group-1/messages/message-2/recall", recallRequest.path)
        val importantBody = JSONObject(importantRequest.body.readUtf8())
        assertTrue(importantBody.getBoolean("important"))
        assertEquals("紧急制度确认", importantBody.getString("deliveryReason"))
        assertEquals(11, edited.sequence)
        assertTrue(recalled.recalledAt != null)
        assertTrue(important.important)
    }

    @Test
    fun `single forward includes source and target scope with a fresh client id`() = runBlocking {
        server.enqueue(jsonResponse("""{"messageId":"forwarded-1","sourceCount":1,"mode":"SINGLE"}"""))

        val result = api.forwardMessage(
            sourceId = "conversation-1", sourceGroup = false, messageId = "message-1",
            targetId = "group-1", targetGroup = true,
        )

        val request = server.takeRequest()
        val body = JSONObject(request.body.readUtf8())
        assertEquals("POST", request.method)
        assertEquals("/api/v1/message-forwards", request.path)
        assertEquals("DIRECT", body.getString("sourceType"))
        assertEquals("conversation-1", body.getString("sourceConversationId"))
        assertEquals("message-1", body.getJSONArray("messageIds").getString(0))
        assertEquals("GROUP", body.getString("targetType"))
        assertEquals("group-1", body.getString("targetConversationId"))
        assertTrue(body.getString("clientMessageId").isNotBlank())
        assertEquals("SINGLE", body.getString("mode"))
        assertEquals(1, result.sourceCount)
    }

    @Test
    fun `merged forward preserves selected order and requests server authorization`() = runBlocking {
        server.enqueue(jsonResponse("""{"messageId":"forwarded-merged","sourceCount":3,"mode":"MERGED"}"""))

        val result = api.forwardMessages(
            sourceId = "group-1", sourceGroup = true, messageIds = listOf("message-3", "message-5", "message-8"),
            targetId = "conversation-1", targetGroup = false, merged = true,
        )

        val request = server.takeRequest()
        val body = JSONObject(request.body.readUtf8())
        assertEquals("GROUP", body.getString("sourceType"))
        assertEquals("DIRECT", body.getString("targetType"))
        assertEquals("MERGED", body.getString("mode"))
        assertEquals(listOf("message-3", "message-5", "message-8"),
            (0 until body.getJSONArray("messageIds").length()).map { body.getJSONArray("messageIds").getString(it) })
        assertEquals(3, result.sourceCount)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `forward rejects empty selections before network access`() {
        runBlocking {
            api.forwardMessages("group-1", true, emptyList(), "conversation-1", false, merged = true)
        }
    }

    @Test
    fun `group mentions load visible members and send only selected ids`() = runBlocking {
        server.enqueue(jsonResponse("""[
            {"userId":"user-1","username":"member.one","displayName":"成员一","role":"MEMBER",
             "mutedUntil":null,"joinedAt":"2026-12-01T00:00:00Z"},
            {"userId":"user-2","username":"admin.two","displayName":"管理员二","role":"ADMIN",
             "mutedUntil":null,"joinedAt":"2026-12-01T00:00:00Z"}
        ]"""))
        server.enqueue(jsonResponse(messageJson("mention-message", "groupId", "group-1", 14)))

        val members = api.groupMembers("group-1")
        api.sendGroupMessage("group-1", "请查看", mentionedUserIds = listOf("user-2"))

        val listRequest = server.takeRequest()
        val sendRequest = server.takeRequest()
        val body = JSONObject(sendRequest.body.readUtf8())
        assertEquals("GET", listRequest.method)
        assertEquals("/api/v1/groups/group-1/members", listRequest.path)
        assertEquals("管理员二", members[1].displayName)
        assertEquals("ADMIN", members[1].role)
        assertEquals(1, body.getJSONArray("mentionedUserIds").length())
        assertEquals("user-2", body.getJSONArray("mentionedUserIds").getString(0))
        assertFalse(body.getBoolean("mentionAll"))
    }

    @Test
    fun `group manager can send mention all without individual ids`() = runBlocking {
        server.enqueue(jsonResponse(messageJson("mention-all-message", "groupId", "group-1", 15)))

        api.sendGroupMessage("group-1", "请所有人确认", mentionAll = true)

        val request = server.takeRequest()
        val body = JSONObject(request.body.readUtf8())
        assertEquals("/api/v1/groups/group-1/messages", request.path)
        assertTrue(body.getBoolean("mentionAll"))
        assertEquals(0, body.getJSONArray("mentionedUserIds").length())
    }

    @Test
    fun `group creation sends distinct selected members and parses governance metadata`() = runBlocking {
        server.enqueue(jsonResponse("""{"id":"group-new","name":"交付小组","description":"发布协作",
            "role":"OWNER","memberCount":3,"lastSequence":0,"lastReadSequence":0,"unreadCount":0,
            "latestContent":null,"latestCreatedAt":null,"muteAll":false,
            "memberListVisibility":"ALL_MEMBERS","pinned":false,"muted":false,"draft":""}"""))

        val group = api.createGroup("交付小组", listOf("user-2", "user-3"))

        val request = server.takeRequest()
        val body = JSONObject(request.body.readUtf8())
        assertEquals("POST", request.method)
        assertEquals("/api/v1/groups", request.path)
        assertEquals("交付小组", body.getString("name"))
        assertEquals(listOf("user-2", "user-3"), (0 until body.getJSONArray("memberIds").length())
            .map { body.getJSONArray("memberIds").getString(it) })
        assertEquals("发布协作", group.description)
        assertEquals("OWNER", group.role)
        assertEquals("ALL_MEMBERS", group.memberListVisibility)
    }

    @Test
    fun `group profile and invitations use manager scoped endpoints`() = runBlocking {
        server.enqueue(jsonResponse("""{"id":"group-1","name":"交付群","description":"新简介",
            "role":"ADMIN","memberCount":2,"lastSequence":3,"lastReadSequence":3,"unreadCount":0,
            "latestContent":"收到","latestCreatedAt":"2026-12-05T10:00:00Z","muteAll":false,
            "memberListVisibility":"MANAGERS_ONLY","pinned":false,"muted":false,"draft":""}"""))
        server.enqueue(jsonResponse("""[{"userId":"user-1","username":"admin","displayName":"管理员",
            "role":"ADMIN","mutedUntil":null,"joinedAt":"2026-12-01T00:00:00Z"},
            {"userId":"user-2","username":"member","displayName":"成员","role":"MEMBER",
            "mutedUntil":null,"joinedAt":"2026-12-05T00:00:00Z"}]"""))

        val updated = api.updateGroupProfile("group-1", "交付群", "新简介")
        val members = api.inviteGroupMembers("group-1", listOf("user-2"))

        val profileRequest = server.takeRequest()
        val inviteRequest = server.takeRequest()
        assertEquals("PUT", profileRequest.method)
        assertEquals("/api/v1/groups/group-1/profile", profileRequest.path)
        assertEquals("新简介", JSONObject(profileRequest.body.readUtf8()).getString("description"))
        assertEquals("POST", inviteRequest.method)
        assertEquals("/api/v1/groups/group-1/members", inviteRequest.path)
        assertEquals("user-2", JSONObject(inviteRequest.body.readUtf8()).getJSONArray("userIds").getString(0))
        assertEquals("MANAGERS_ONLY", updated.memberListVisibility)
        assertEquals(2, members.size)
    }

    @Test
    fun `group governance actions use exact scoped endpoints and confirmation phrases`() = runBlocking {
        val member = """{"userId":"user-2","username":"member","displayName":"成员",
            "role":"ADMIN","mutedUntil":null,"joinedAt":"2026-12-05T00:00:00Z"}"""
        server.enqueue(jsonResponse("", 204))
        server.enqueue(jsonResponse(member))
        server.enqueue(jsonResponse("", 204))
        server.enqueue(jsonResponse(member.replace("\"mutedUntil\":null",
            "\"mutedUntil\":\"2026-12-07T00:00:00Z\"")))
        server.enqueue(jsonResponse("", 204))
        server.enqueue(jsonResponse("", 204))

        api.removeGroupMember("group-1", "user-2")
        api.changeGroupMemberRole("group-1", "user-2", "ADMIN")
        api.transferGroupOwner("group-1", "user-2")
        api.updateGroupMemberMute("group-1", "user-2", "2026-12-07T00:00:00Z")
        api.leaveGroup("group-1")
        api.dissolveGroup("group-2")

        val remove = server.takeRequest()
        val role = server.takeRequest()
        val transfer = server.takeRequest()
        val mute = server.takeRequest()
        val leave = server.takeRequest()
        val dissolve = server.takeRequest()
        assertEquals("DELETE", remove.method)
        assertEquals("/api/v1/groups/group-1/members/user-2", remove.path)
        assertEquals("ADMIN", JSONObject(role.body.readUtf8()).getString("role"))
        assertEquals("user-2", JSONObject(transfer.body.readUtf8()).getString("newOwnerUserId"))
        val muteBody = JSONObject(mute.body.readUtf8())
        assertEquals("CONFIRM_MEMBER_MUTE", muteBody.getString("confirmation"))
        assertEquals("2026-12-07T00:00:00Z", muteBody.getString("mutedUntil"))
        assertEquals("/api/v1/groups/group-1/leave", leave.path)
        assertEquals("DISSOLVE", JSONObject(dissolve.body.readUtf8()).getString("confirmation"))
    }

    @Test
    fun `group policy change uses governance confirmation and exact enum`() = runBlocking {
        server.enqueue(jsonResponse("""{"id":"group-1","name":"交付群","description":"",
            "role":"ADMIN","memberCount":4,"lastSequence":3,"lastReadSequence":3,"unreadCount":0,
            "latestContent":"收到","latestCreatedAt":"2026-12-05T10:00:00Z","muteAll":true,
            "memberListVisibility":"MANAGERS_ONLY","pinned":false,"muted":false,"draft":""}"""))

        val group = api.updateGroupPolicy("group-1", true, "MANAGERS_ONLY")

        val request = server.takeRequest()
        assertEquals("PUT", request.method)
        assertEquals("/api/v1/groups/group-1/policy", request.path)
        val body = JSONObject(request.body.readUtf8())
        assertTrue(body.getBoolean("muteAll"))
        assertEquals("MANAGERS_ONLY", body.getString("memberListVisibility"))
        assertEquals("CONFIRM_GOVERNANCE_CHANGE", body.getString("confirmation"))
        assertTrue(group.muteAll)
    }

    @Test
    fun `device security actions send exact server confirmation phrases`() = runBlocking {
        server.enqueue(jsonResponse(""))
        server.enqueue(jsonResponse(""))
        server.enqueue(jsonResponse(""))

        api.remoteLogoutDevice("device-2")
        api.changeDeviceStatus("device-2", disabled = true)
        api.changeDeviceStatus("device-2", disabled = false)

        val logout = server.takeRequest()
        val disable = server.takeRequest()
        val restore = server.takeRequest()
        val disableBody = JSONObject(disable.body.readUtf8())
        val restoreBody = JSONObject(restore.body.readUtf8())
        assertEquals("POST", logout.method)
        assertEquals("/api/v1/identity/devices/device-2/remote-logout", logout.path)
        assertEquals("REMOTE_LOGOUT", JSONObject(logout.body.readUtf8()).getString("confirmation"))
        assertEquals("PATCH", disable.method)
        assertTrue(disableBody.getBoolean("disabled"))
        assertEquals("DISABLE_DEVICE", disableBody.getString("confirmation"))
        assertEquals("PATCH", restore.method)
        assertFalse(restoreBody.getBoolean("disabled"))
        assertEquals("RESTORE_DEVICE", restoreBody.getString("confirmation"))
    }

    @Test
    fun `approval applicant flow reads definitions submits withdraws and reminds`() = runBlocking {
        server.enqueue(jsonResponse("""[{"id":"definition-1","name":"请假","description":"休假申请",
            "status":"PUBLISHED","currentVersion":2,"templateCode":"LEAVE","updatedAt":"2026-12-05T10:00:00Z"}]"""))
        server.enqueue(jsonResponse("""{"id":"definition-1","name":"请假","description":"休假申请",
            "status":"PUBLISHED","currentVersion":2,"displayedVersion":2,
            "fields":[{"key":"days","label":"天数","type":"NUMBER","required":true,"options":[]}],
            "steps":[],"watcherUserIds":[]}"""))
        repeat(3) { server.enqueue(jsonResponse(approvalInstanceJson(if (it == 0) "PENDING" else if (it == 1) "WITHDRAWN" else "PENDING"))) }

        val definitions = api.approvalDefinitions()
        val definition = api.approvalDefinition("definition-1")
        api.submitApproval("definition-1", "年度休假", mapOf("days" to "2"), listOf("file-1", "file-2"))
        api.withdrawApproval("instance-1", "计划有变")
        api.remindApproval("instance-1")

        val requests = List(5) { server.takeRequest() }
        assertEquals("/api/v1/approvals/definitions", requests[0].path)
        assertEquals("/api/v1/approvals/definitions/definition-1", requests[1].path)
        val submit = JSONObject(requests[2].body.readUtf8())
        assertEquals("POST", requests[2].method)
        assertEquals("年度休假", submit.getString("title"))
        assertEquals("2", submit.getJSONObject("formData").getString("days"))
        assertEquals(listOf("file-1", "file-2"), (0 until submit.getJSONArray("fileIds").length())
            .map { submit.getJSONArray("fileIds").getString(it) })
        val withdraw = JSONObject(requests[3].body.readUtf8())
        assertEquals("WITHDRAW_APPROVAL", withdraw.getString("confirmation"))
        assertEquals("计划有变", withdraw.getString("reason"))
        assertEquals("/api/v1/approvals/instances/instance-1/remind", requests[4].path)
        assertEquals("请假", definitions.single().name)
        assertEquals("NUMBER", definition.fields.single().type)
    }

    @Test
    fun `approval task actions remain scoped and carry reasons and confirmations`() = runBlocking {
        repeat(5) { server.enqueue(jsonResponse(approvalInstanceJson("PENDING"))) }

        api.decideApproval("task-1", "APPROVE", "同意")
        api.transferApproval("task-1", "user-2", "由专业同事处理")
        api.returnApproval("task-1", "资料需补充")
        api.countersignApproval("task-1", "user-3", "需要财务复核")
        api.decideApproval("task-1", "REJECT", "不符合要求")

        val requests = List(5) { server.takeRequest() }
        assertEquals("APPROVE", JSONObject(requests[0].body.readUtf8()).getString("decision"))
        assertEquals("user-2", JSONObject(requests[1].body.readUtf8()).getString("toUserId"))
        val returned = JSONObject(requests[2].body.readUtf8())
        assertEquals("RETURN_APPROVAL_TASK", returned.getString("confirmation"))
        assertEquals("资料需补充", returned.getString("reason"))
        assertEquals("user-3", JSONObject(requests[3].body.readUtf8()).getString("userId"))
        assertEquals("REJECT", JSONObject(requests[4].body.readUtf8()).getString("decision"))
        assertTrue(requests.all { it.method == "POST" })
    }

    @Test
    fun `attendance application contracts load policy and submit linked approval definitions`() = runBlocking {
        server.enqueue(jsonResponse("""[{"id":"leave-type-1","code":"ANNUAL","name":"年假",
            "annualAllowanceMinutes":4800,"allowOverdraft":false,"minimumUnitMinutes":240,
            "proofRequired":false,"status":"ACTIVE","createdAt":"2026-12-01T00:00:00Z"}]"""))
        server.enqueue(jsonResponse("""{"windowDays":30,"monthlyLimit":3}"""))
        server.enqueue(jsonResponse("""{"id":"leave-1","userId":"user-1","displayName":"测试成员",
            "leaveTypeId":"leave-type-1","leaveTypeName":"年假","startDate":"2026-12-08",
            "endDate":"2026-12-08","durationUnit":"DAY","requestedMinutes":480,"reason":"家庭安排",
            "approvalInstanceId":"instance-1","status":"PENDING","appliedAt":"2026-12-05T14:00:00Z",
            "decidedAt":null,"cancelledAt":null}"""))
        server.enqueue(jsonResponse("""{"id":"correction-1","userId":"user-1","displayName":"测试成员",
            "date":"2026-12-04","requestType":"CLOCK_CORRECTION","originalStatusCode":"MISSING_IN",
            "requestedStatusCode":"NORMAL","reason":"忘记打卡","approvalInstanceId":"instance-2",
            "status":"PENDING","appliedAt":"2026-12-05T14:00:00Z","decidedAt":null}"""))

        val types = api.leaveTypes()
        val policy = api.attendanceRequestPolicy()
        api.applyLeave("leave-type-1", "2026-12-08", "2026-12-08", "DAY", null,
            "家庭安排", "leave-definition")
        api.applyAttendanceCorrection("2026-12-04", "CLOCK_CORRECTION", "NORMAL",
            "忘记打卡", "correction-definition")

        val requests = List(4) { server.takeRequest() }
        assertEquals("/api/v1/attendance/leave-types", requests[0].path)
        assertEquals("/api/v1/attendance/request-policy", requests[1].path)
        val leave = JSONObject(requests[2].body.readUtf8())
        assertEquals("leave-definition", leave.getString("approvalDefinitionId"))
        assertEquals("DAY", leave.getString("durationUnit"))
        assertFalse(leave.has("requestedMinutes"))
        val correction = JSONObject(requests[3].body.readUtf8())
        assertEquals("correction-definition", correction.getString("approvalDefinitionId"))
        assertEquals("CLOCK_CORRECTION", correction.getString("requestType"))
        assertEquals("NORMAL", correction.getString("requestedStatusCode"))
        assertEquals(240, types.single().minimumUnitMinutes)
        assertEquals(3, policy.monthlyLimit)
    }

    @Test
    fun `attendance correction list uses current user endpoint`() = runBlocking {
        server.enqueue(jsonResponse("""[{"id":"correction-1","userId":"user-1","displayName":"测试成员",
            "date":"2026-12-04","requestType":"APPEAL","originalStatusCode":"LATE",
            "requestedStatusCode":"NORMAL","reason":"班车延误","approvalInstanceId":"instance-2",
            "status":"APPROVED","appliedAt":"2026-12-05T14:00:00Z","decidedAt":"2026-12-05T15:00:00Z"}]"""))

        val requests = api.correctionRequests()

        val recorded = server.takeRequest()
        assertEquals("GET", recorded.method)
        assertEquals("/api/v1/attendance/correction-requests", recorded.path)
        assertEquals("APPEAL", requests.single().requestType)
        assertEquals("APPROVED", requests.single().status)
    }

    @Test
    fun `mobile admin summaries use separated versioned endpoints and parse blockers`() = runBlocking {
        server.enqueue(jsonResponse("""{"enterpriseAdmin":true,"platformOperator":false,
            "operations":true,"securityAuditor":true,"trustedDevice":true}"""))
        server.enqueue(jsonResponse("""{"dashboard":${adminDashboardJson("PLATFORM")},"tenants":[
            {"id":"tenant-1","code":"demo","name":"演示企业","status":"ACTIVE","userCount":12,
            "createdAt":"2026-12-17T00:00:00Z"}]}"""))
        server.enqueue(jsonResponse("""{"dashboard":${adminDashboardJson("OPERATIONS")},
            "readiness":{"runtimeStatus":"UP","storageStatus":"UP","backupStatus":"FRESH",
            "backupAgeSeconds":120,"realtimeOutboxPending":2,"realtimeOutboxRetrying":1,
            "webhookRetryPending":3,"webhookDeadLetters":1,"rtcControlFailures":0,
            "capabilities":[{"name":"RTC_CALL","status":"BLOCKED",
            "code":"BLOCKED_EXTERNAL_RTC_MEDIA_E2E","detail":"需外部媒体资源"}],
            "generatedAt":"2026-12-17T00:00:00Z"},
            "openPlatform":{"applications":2,"activeApplications":1,"webhooks":3,"activeWebhooks":2,
            "bots":1,"activeBotInstallations":1,"retryingDeliveries":1,"deadLetters":0},
            "riskAlerts":[],"auditEvents":[]}"""))

        val access = api.adminAccess()
        val platform = api.mobilePlatformSummary()
        val operations = api.mobileOperationsSummary()

        assertTrue(access.enterpriseAdmin)
        assertTrue(access.trustedDevice)
        assertEquals("demo", platform.tenants.single().code)
        assertEquals("BLOCKED_EXTERNAL_RTC_MEDIA_E2E", operations.readiness.capabilities.single().code)
        assertEquals(listOf(
            "/api/v1/admin/access",
            "/api/v1/admin/platform/mobile-summary?page=0&size=50",
            "/api/v1/admin/operations/mobile-summary?page=0&size=50",
        ), List(3) { server.takeRequest().path })
    }

    @Test
    fun `rtc history is bounded and remains metadata only`() = runBlocking {
        server.enqueue(jsonResponse("""[{"id":"call-1","conversationId":"conversation-1",
            "initiatorUserId":"user-1","calleeUserId":"user-2","state":"TIMED_OUT",
            "endReason":"NO_ANSWER","version":3,"createdAt":"2026-12-17T00:00:00Z",
            "connectedAt":null,"endedAt":"2026-12-17T00:01:00Z"}]"""))

        val history = api.rtcCallHistory(500)

        val request = server.takeRequest()
        assertEquals("/api/v1/rtc/calls?limit=50", request.path)
        assertEquals("NO_ANSWER", history.single().endReason)
    }

    @Test
    fun `tenant rtc quality summary is bounded and drops identities and raw media data`() = runBlocking {
        server.enqueue(jsonResponse("""[{"id":"sample-1","callId":"call-1","actorUserId":"user-1",
            "phase":"CONNECTED","networkType":"WIFI","qualityLevel":"POOR","rttMs":300,
            "jitterMs":40,"packetLossPercent":3.5,"bitrateKbps":128,"frameRate":null,
            "degradationReason":"AUDIO_FIRST","failureCode":null,
            "sampledAt":"2026-12-17T00:00:00Z"}]"""))

        val summary = api.rtcTenantQualitySummary(500)

        assertEquals("/api/v1/admin/enterprise/rtc/quality-audit?limit=50", server.takeRequest().path)
        assertEquals("POOR", summary.single().qualityLevel)
        assertEquals("AUDIO_FIRST", summary.single().degradationReason)
    }

    @Test
    fun `mobile rtc policy change uses reasoned tenant-only endpoint`() = runBlocking {
        val response = """{"enabled":true,"mediaEnabled":false,"audioEnabled":true,"videoEnabled":false,
            "qualityTelemetryEnabled":true,"weakNetworkAudioFirst":true,"allowedMemberType":"INTERNAL_ONLY",
            "maxConcurrentCalls":10,"maxConcurrentVideoCalls":2,"ringTimeoutSeconds":30,
            "reconnectTimeoutSeconds":20}"""
        server.enqueue(jsonResponse(response))
        val current = com.haochat.mobile.model.RtcTenantPolicy(true, false, true, false, true, true,
            "INTERNAL_ONLY", 10, 2, 30, 20)

        api.updateRtcTenantPolicy(current, true, true, false, true,
            "移动端调整通话范围", "CONFIRM_RTC_POLICY_CHANGE")

        val request = server.takeRequest()
        val body = JSONObject(request.body.readUtf8())
        assertEquals("PATCH", request.method)
        assertEquals("/api/v1/admin/enterprise/rtc/policy/mobile", request.path)
        assertEquals("移动端调整通话范围", body.getString("reason"))
        assertFalse(body.getBoolean("mediaEnabled"))
        assertTrue(body.getString("idempotencyKey").isNotBlank())
    }

    @Test
    fun `mobile member lifecycle command carries idempotency key`() = runBlocking {
        server.enqueue(jsonResponse("""{"id":"user-2","username":"member","displayName":"成员",
            "status":"FROZEN","role":"MEMBER","updatedAt":"2026-12-17T00:00:00Z"}"""))

        api.changeLifecycle("user-2", "FREEZE", "移动端安全处置", "FREEZE_ACCOUNT")

        val request = server.takeRequest()
        val body = JSONObject(request.body.readUtf8())
        assertEquals("/api/v1/identity/lifecycle/users/user-2/transitions", request.path)
        assertEquals("FREEZE", body.getString("action"))
        assertTrue(body.getString("idempotencyKey").isNotBlank())
    }

    @Test
    fun `mobile risk alert action carries idempotency key`() = runBlocking {
        server.enqueue(jsonResponse("""{"id":"alert-1","tenantId":"tenant-1","type":"LOGIN_RISK",
            "severity":"HIGH","title":"异常登录","summary":"低敏摘要","status":"RESOLVED",
            "occurrenceCount":1,"lastSeenAt":"2026-12-17T00:00:00Z"}"""))

        api.handleRiskAlert("alert-1", "RESOLVED", "已完成账号隔离", "CONFIRM_ALERT_HANDLING")

        val request = server.takeRequest()
        val body = JSONObject(request.body.readUtf8())
        assertEquals("/api/v1/admin/operations/risk-alerts/alert-1", request.path)
        assertEquals("RESOLVED", body.getString("status"))
        assertTrue(body.getString("idempotencyKey").isNotBlank())
    }

    private fun adminDashboardJson(domain: String) = """{"domain":"$domain","tenantCount":1,
        "activeUsers":12,"messages":30,"files":4,"approvals":2,"clockRecords":10,"openAlerts":1,
        "generatedAt":"2026-12-17T00:00:00Z"}"""

    private fun jsonResponse(body: String, status: Int = 200) = MockResponse()
        .setResponseCode(status)
        .setHeader("Content-Type", "application/json")
        .setBody(body)

    private fun directConversationJson(draft: String = "") = """
        {"id":"conversation-1","peerUserId":"peer-42","peerDisplayName":"同事","lastSequence":8,
        "unreadCount":2,"latestContent":"收到","latestCreatedAt":"2026-12-05T04:00:00Z",
        "pinned":true,"muted":true,"draft":${JSONObject.quote(draft)}}
    """.trimIndent()

    private fun groupConversationJson(draft: String) = """
        {"id":"group-1","name":"项目群","role":"MEMBER","memberCount":6,"lastSequence":5,
        "unreadCount":0,"latestContent":"进度同步","latestCreatedAt":"2026-12-05T04:00:00Z",
        "pinned":true,"muted":false,"draft":${JSONObject.quote(draft)}}
    """.trimIndent()

    private fun messageJson(
        id: String,
        scopeName: String,
        scopeId: String,
        sequence: Long,
        editedAt: String? = null,
        recalledAt: String? = null,
        important: Boolean = false,
    ): String = JSONObject()
        .put("id", id)
        .put(scopeName, scopeId)
        .put("senderUserId", "user-1")
        .put("sequence", sequence)
        .put("content", "内容")
        .put("messageType", "TEXT")
        .put("createdAt", "2026-12-05T10:00:00Z")
        .put("editedAt", editedAt)
        .put("recalledAt", recalledAt)
        .put("important", important)
        .toString()

    private fun approvalInstanceJson(status: String): String = """
        {"id":"instance-1","definitionId":"definition-1","definitionName":"请假","definitionVersion":2,
        "applicantUserId":"user-1","applicantName":"测试成员","title":"年度休假",
        "formData":{"days":"2"},"status":"$status","currentStep":0,
        "submittedAt":"2026-12-05T08:00:00Z","completedAt":null,"tasks":[],"traces":[],"attachments":[]}
    """.trimIndent()

    private fun session() = Session(
        "tenant-1", "user-1", "测试成员", "MEMBER", "access-token", "refresh-token",
        "2026-12-05T05:00:00Z", "2026-12-12T05:00:00Z",
    )

    private class InMemorySessionStore(private var session: Session?) : SessionStore {
        override fun save(session: Session) { this.session = session }
        override fun load(): Session? = session
        override fun clear() { session = null }
    }
}
