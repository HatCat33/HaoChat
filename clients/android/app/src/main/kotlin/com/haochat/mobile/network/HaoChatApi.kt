package com.haochat.mobile.network

import com.haochat.mobile.model.*
import com.haochat.mobile.security.DeviceIdentity
import com.haochat.mobile.security.SecureSessionStore
import com.haochat.mobile.security.SessionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit
import okhttp3.MultipartBody
import com.haochat.sync.SessionLifecyclePolicy
import com.haochat.sync.StreamLimitExceededException
import com.haochat.sync.copyLimited
import java.io.OutputStream
import java.time.Year
import java.time.LocalDate

internal data class DocumentDraft(val version: Int, val content: Map<String, Any?>, val key: String?)

class HaoChatApi internal constructor(
    baseUrl: String,
    private val deviceId: String,
    private val deviceName: String,
    private val sessions: SessionStore,
    private val client: OkHttpClient,
) {
    private val root = baseUrl.trimEnd('/')
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val requestSessions = RequestSessionScopes(sessions)

    constructor(device: DeviceIdentity, sessions: SecureSessionStore) : this(
        baseUrl = sessions.server.url,
        deviceId = device.id,
        deviceName = device.name,
        sessions = sessions,
        client = defaultClient(),
    )

    suspend fun login(tenant: String, username: String, password: String): Session = authenticationOperation({ it }) {
        val body = JSONObject().put("tenantCode", tenant).put("username", username).put("password", password)
        parseSession(execute("/api/v1/identity/login", "POST", body, authenticated = false))
    }

    suspend fun loginPolicy(tenant: String): LoginPolicy = authenticationOperation {
        val json = JSONObject(execute("/api/v1/identity/login-policy/${path(tenant)}", authenticated = false))
        LoginPolicy(json.getString("tenantCode"), json.getString("tenantName"),
            json.getBoolean("passwordEnabled"), json.getBoolean("emailCodeEnabled"),
            json.getBoolean("phoneCodeEnabled"), json.getBoolean("invitationRegistrationEnabled"),
            json.getBoolean("openRegistrationEnabled"))
    }

    suspend fun requestVerificationLogin(tenant: String, destination: String, channel: String): VerificationLoginChallenge = authenticationOperation {
        val body = JSONObject().put("tenantCode", tenant).put("destination", destination).put("channel", channel)
        val json = JSONObject(execute("/api/v1/identity/verification-logins", "POST", body, authenticated = false))
        VerificationLoginChallenge(json.getString("challengeId"), json.getString("channel"),
            json.nullable("channelHint"), json.optBoolean("delivered"), json.nullable("reviewCode"))
    }

    suspend fun verifyVerificationLogin(challengeId: String, code: String): Session = authenticationOperation({ it }) {
        parseSession(execute("/api/v1/identity/verification-logins/$challengeId/verify", "POST",
            JSONObject().put("code", code), authenticated = false))
    }

    suspend fun invitation(token: String): InvitationPreview = authenticationOperation {
        val json = JSONObject(execute("/api/v1/identity/invitations/${path(token)}", authenticated = false))
        InvitationPreview(json.getString("invitationId"), json.getString("tenantCode"),
            json.getString("tenantName"), json.nullable("username"), json.nullable("displayName"),
            json.nullable("email"), json.nullable("phone"), json.getInt("remainingUses"),
            json.getString("expiresAt"))
    }

    suspend fun acceptInvitation(token: String, username: String?, displayName: String?, password: String,
        email: String?, phone: String?): Session = authenticationOperation({ it }) {
        val body = JSONObject().put("username", username).put("displayName", displayName).put("password", password)
            .put("email", email).put("phone", phone)
        parseSession(execute("/api/v1/identity/invitations/${path(token)}/accept", "POST", body,
            authenticated = false))
    }

    fun cancelAuthentication() = requestSessions.cancelAuthentication()

    private suspend fun <T> authenticationOperation(
        sessionResult: (T) -> Session? = { null },
        operation: suspend () -> T,
    ): T {
        val attempt = requestSessions.beginAuthentication()
        try {
            val result = operation()
            coroutineContext.ensureActive()
            requestSessions.completeAuthentication(attempt, sessionResult(result))
            return result
        } catch (failure: Exception) {
            requestSessions.ensureAuthenticationCurrent(attempt)
            throw failure
        }
    }

    private fun path(value: String): String = java.net.URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    suspend fun identity(): AccountIdentity {
        val json = JSONObject(execute("/api/v1/identity/me"))
        return AccountIdentity(
            json.getString("id"), json.getString("tenantId"), json.getString("username"),
            json.getString("displayName"), json.getString("status"), json.getString("role"),
            json.getString("tenantCode"), json.getString("tenantName"),
            json.nullable("deviceName"), json.nullable("devicePlatform"),
        )
    }

    suspend fun adminAccess(): AdminAccess {
        val json = JSONObject(execute("/api/v1/admin/access"))
        return AdminAccess(json.optBoolean("enterpriseAdmin"), json.optBoolean("platformOperator"),
            json.optBoolean("operations"), json.optBoolean("securityAuditor"),
            json.optBoolean("trustedDevice"))
    }

    suspend fun enterpriseAdminDashboard(): AdminDashboard =
        parseAdminDashboard(JSONObject(execute("/api/v1/admin/enterprise/dashboard")))

    suspend fun organizationPositions(): List<OrganizationPosition> =
        JSONArray(execute("/api/v1/organization/positions")).objects().map { json ->
            OrganizationPosition(json.getString("id"), json.getString("name"), json.optString("description"),
                json.getString("status"))
        }

    suspend fun organizationRoles(): List<OrganizationRole> =
        JSONArray(execute("/api/v1/organization/roles")).objects().map { json ->
            OrganizationRole(json.getString("id"), json.getString("name"), json.optString("description"),
                json.optJSONArray("permissions")?.let { array ->
                    (0 until array.length()).map(array::getString)
                }.orEmpty())
        }

    suspend fun organizationRoleAssignments(): List<OrganizationRoleAssignment> =
        JSONArray(execute("/api/v1/organization/role-assignments")).objects().map { json ->
            OrganizationRoleAssignment(json.getString("id"), json.getString("roleId"), json.getString("userId"),
                json.getString("scopeType"), json.nullable("scopeDepartmentId"))
        }

    suspend fun adminLoginPolicy(): LoginPolicy {
        val json = JSONObject(execute("/api/v1/identity/admin/login-policy"))
        val identity = identity()
        return LoginPolicy(identity.tenantCode, identity.tenantName, json.optBoolean("passwordEnabled"),
            json.optBoolean("emailCodeEnabled"), json.optBoolean("phoneCodeEnabled"),
            json.optBoolean("invitationRegistrationEnabled"), json.optBoolean("openRegistrationEnabled"))
    }

    suspend fun adminInvitations(): List<AdminInvitation> =
        JSONArray(execute("/api/v1/identity/admin/invitations")).objects().map(::parseAdminInvitation)

    suspend fun lifecycleUsers(): List<LifecycleUser> =
        JSONArray(execute("/api/v1/identity/lifecycle/users")).objects().map(::parseLifecycleUser)

    suspend fun changeLifecycle(userId: String, action: String, reason: String, confirmation: String): LifecycleUser =
        parseLifecycleUser(JSONObject(execute("/api/v1/identity/lifecycle/users/${path(userId)}/transitions",
            "POST", JSONObject().put("action", action).put("reason", reason).put("confirmation", confirmation)
                .put("idempotencyKey", UUID.randomUUID().toString()))))

    suspend fun rtcTenantPolicy(): RtcTenantPolicy =
        parseRtcTenantPolicy(JSONObject(execute("/api/v1/admin/enterprise/rtc/policy")))

    suspend fun updateRtcTenantPolicy(
        current: RtcTenantPolicy,
        enabled: Boolean,
        audioEnabled: Boolean,
        videoEnabled: Boolean,
        weakNetworkAudioFirst: Boolean,
        reason: String,
        confirmation: String,
    ): RtcTenantPolicy = parseRtcTenantPolicy(JSONObject(execute(
        "/api/v1/admin/enterprise/rtc/policy/mobile", "PATCH", JSONObject()
            .put("enabled", enabled).put("mediaEnabled", current.mediaEnabled)
            .put("audioEnabled", audioEnabled).put("videoEnabled", videoEnabled)
            .put("qualityTelemetryEnabled", current.qualityTelemetryEnabled)
            .put("weakNetworkAudioFirst", weakNetworkAudioFirst)
            .put("allowedMemberType", current.allowedMemberType)
            .put("maxConcurrentCalls", current.maxConcurrentCalls)
            .put("maxConcurrentVideoCalls", current.maxConcurrentVideoCalls)
            .put("ringTimeoutSeconds", current.ringTimeoutSeconds)
            .put("reconnectTimeoutSeconds", current.reconnectTimeoutSeconds)
            .put("reason", reason).put("confirmation", confirmation)
            .put("idempotencyKey", UUID.randomUUID().toString()),
    )))

    suspend fun rtcMeetingPolicy(): RtcMeetingPolicy =
        parseRtcMeetingPolicy(JSONObject(execute("/api/v1/admin/enterprise/rtc/meetings/policy")))

    suspend fun mobilePlatformSummary(page: Int = 0, size: Int = 50): MobilePlatformSummary {
        require(page in 0..49 && size in 1..50)
        val json = JSONObject(execute("/api/v1/admin/platform/mobile-summary?page=$page&size=$size"))
        return MobilePlatformSummary(parseAdminDashboard(json.getJSONObject("dashboard")),
            json.getJSONArray("tenants").objects().map { tenant -> PlatformTenant(
                tenant.getString("id"), tenant.getString("code"), tenant.getString("name"),
                tenant.getString("status"), tenant.getInt("userCount"), tenant.getString("createdAt")) },
            json.optInt("page", page), json.optBoolean("hasNext"))
    }

    suspend fun mobileOperationsSummary(page: Int = 0, size: Int = 50): MobileOperationsSummary {
        require(page in 0..49 && size in 1..50)
        val json = JSONObject(execute("/api/v1/admin/operations/mobile-summary?page=$page&size=$size"))
        val readiness = json.getJSONObject("readiness")
        val openPlatform = json.getJSONObject("openPlatform")
        return MobileOperationsSummary(
            parseAdminDashboard(json.getJSONObject("dashboard")),
            OperationsReadiness(readiness.getString("runtimeStatus"), readiness.getString("storageStatus"),
                readiness.getString("backupStatus"), readiness.optionalLong("backupAgeSeconds"),
                readiness.optionalLong("realtimeOutboxPending"), readiness.optionalLong("realtimeOutboxRetrying"),
                readiness.optionalLong("webhookRetryPending"), readiness.optionalLong("webhookDeadLetters"),
                readiness.optionalLong("rtcControlFailures"),
                readiness.getJSONArray("capabilities").objects().map { capability -> CapabilityReadiness(
                    capability.getString("name"), capability.getString("status"), capability.getString("code"),
                    capability.getString("detail")) }, readiness.getString("generatedAt")),
            OpenPlatformOperationsSummary(openPlatform.getLong("applications"),
                openPlatform.getLong("activeApplications"), openPlatform.getLong("webhooks"),
                openPlatform.getLong("activeWebhooks"), openPlatform.getLong("bots"),
                openPlatform.getLong("activeBotInstallations"), openPlatform.getLong("retryingDeliveries"),
                openPlatform.getLong("deadLetters")),
            json.getJSONArray("riskAlerts").objects().map(::parseRiskAlert),
            json.getJSONArray("auditEvents").objects().map(::parseAdminAuditEvent),
            json.optInt("page", page), json.optBoolean("hasNext"),
        )
    }

    suspend fun handleRiskAlert(alertId: String, status: String, resolution: String, confirmation: String): RiskAlert =
        parseRiskAlert(JSONObject(execute("/api/v1/admin/operations/risk-alerts/${path(alertId)}", "PUT",
            JSONObject().put("status", status).put("resolution", resolution)
                .put("confirmation", confirmation).put("idempotencyKey", UUID.randomUUID().toString()))))

    suspend fun createChallenge(tenant: String, username: String, password: String): DeviceChallenge = authenticationOperation {
        val body = JSONObject().put("tenantCode", tenant).put("username", username).put("password", password)
        val json = JSONObject(execute("/api/v1/identity/device-challenges", "POST", body, authenticated = false))
        DeviceChallenge(json.getString("challengeId"), json.nullable("channelHint"),
            json.optBoolean("delivered"), json.nullable("reviewCode"))
    }

    suspend fun verifyChallenge(challengeId: String, code: String): Session = authenticationOperation({ it }) {
        val body = JSONObject().put("code", code)
        parseSession(execute("/api/v1/identity/device-challenges/$challengeId/verify", "POST", body,
            authenticated = false))
    }

    suspend fun conversations(): List<Conversation> = JSONArray(execute("/api/v1/messaging/conversations"))
        .objects().map(::parseConversation)

    suspend fun openConversation(peerUserId: String): Conversation {
        val body = JSONObject().put("peerUserId", peerUserId)
        return parseConversation(JSONObject(execute("/api/v1/messaging/conversations", "POST", body)))
    }

    suspend fun createRtcCall(conversationId: String, mediaKind: String = "AUDIO"): RtcCall = parseRtcCall(JSONObject(execute(
        "/api/v1/rtc/calls", "POST", JSONObject()
            .put("conversationId", conversationId)
            .put("mediaKind", mediaKind)
            .put("idempotencyKey", UUID.randomUUID().toString()),
    )))

    suspend fun rtcCall(callId: String): RtcCall = parseRtcCall(JSONObject(execute("/api/v1/rtc/calls/$callId")))

    suspend fun rtcCallHistory(limit: Int = 50): List<RtcCallHistory> =
        JSONArray(execute("/api/v1/rtc/calls?limit=${limit.coerceIn(1, 50)}")).objects().map { json ->
            RtcCallHistory(
                json.getString("id"), json.getString("conversationId"), json.getString("initiatorUserId"),
                json.getString("calleeUserId"), json.getString("state"), json.nullable("endReason"),
                json.getString("createdAt"), json.nullable("connectedAt"), json.nullable("endedAt"),
            )
        }

    suspend fun rtcTenantQualitySummary(limit: Int = 50): List<RtcQualitySummarySample> =
        JSONArray(execute("/api/v1/admin/enterprise/rtc/quality-audit?limit=${limit.coerceIn(1, 50)}"))
            .objects().map { json ->
                RtcQualitySummarySample(
                    qualityLevel = json.optString("qualityLevel", "UNKNOWN"),
                    networkType = json.optString("networkType", "UNKNOWN"),
                    phase = json.optString("phase", "UNKNOWN"),
                    degradationReason = json.nullable("degradationReason"),
                    failureCode = json.nullable("failureCode"),
                    sampledAt = json.getString("sampledAt"),
                )
            }

    suspend fun rtcCommand(call: RtcCall, command: String, reason: String? = null): RtcCall {
        val body = JSONObject().put("expectedVersion", call.version)
            .put("idempotencyKey", UUID.randomUUID().toString())
        if (reason != null) body.put("reason", reason)
        return parseRtcCall(JSONObject(execute("/api/v1/rtc/calls/${call.id}/$command", "POST", body)))
    }

    suspend fun rtcMediaSession(callId: String): RtcMediaSession {
        val json = JSONObject(execute("/api/v1/rtc/calls/$callId/media-session", "POST", JSONObject()))
        return parseMediaSession(json)
    }

    suspend fun rtcMeetings(groupId: String): List<RtcMeeting> =
        JSONArray(execute("/api/v1/rtc/meetings?groupId=${path(groupId)}&limit=20")).objects().map(::parseRtcMeeting)

    suspend fun createRtcMeeting(groupId: String, title: String, inviteeUserIds: List<String>): RtcMeeting =
        parseRtcMeeting(JSONObject(execute("/api/v1/rtc/meetings", "POST", JSONObject()
            .put("groupId", groupId).put("title", title).put("inviteeUserIds", JSONArray(inviteeUserIds))
            .put("idempotencyKey", UUID.randomUUID().toString()))))

    suspend fun rtcMeetingCommand(meeting: RtcMeeting, command: String, extra: JSONObject = JSONObject()): RtcMeeting {
        val body = JSONObject().put("expectedVersion", meeting.version)
            .put("idempotencyKey", UUID.randomUUID().toString())
        extra.keys().forEach { key -> body.put(key, extra.get(key)) }
        return parseRtcMeeting(JSONObject(execute("/api/v1/rtc/meetings/${meeting.id}/$command", "POST", body)))
    }

    suspend fun updateRtcMeetingSelfMedia(meeting: RtcMeeting, muted: Boolean, camera: Boolean): RtcMeeting =
        parseRtcMeeting(JSONObject(execute("/api/v1/rtc/meetings/${meeting.id}/self-media", "PUT", JSONObject()
            .put("microphoneMuted", muted).put("cameraEnabled", camera).put("expectedVersion", meeting.version)
            .put("idempotencyKey", UUID.randomUUID().toString()))))

    suspend fun rtcMeetingMediaSession(meetingId: String, kind: String) {
        execute("/api/v1/rtc/meetings/$meetingId/media-session", "POST", JSONObject()
            .put("mediaKind", kind).put("idempotencyKey", UUID.randomUUID().toString()))
    }

    suspend fun documentCenter(
        view: String,
        scopeId: String? = null,
        folderId: String? = null,
        query: String? = null,
    ): List<DocumentSummary> {
        val parameters = mutableListOf("view=${path(view)}", "limit=100")
        scopeId?.let { parameters += "scopeId=${path(it)}" }
        folderId?.let { parameters += "folderId=${path(it)}" }
        query?.takeIf(String::isNotBlank)?.let { parameters += "query=${path(it.trim())}" }
        return JSONArray(execute("/api/v1/documents?${parameters.joinToString("&")}"))
            .objects().map(::parseDocumentSummary)
    }

    suspend fun createNativeDocument(
        name: String,
        kind: String,
        content: Map<String, Any?>,
        templateId: String? = null,
        spaceType: String = "PERSONAL",
        spaceId: String? = null,
        folderId: String? = null,
    ): DocumentSummary {
        val body = JSONObject().put("name", name).put("kind", kind).put("content", mapToJson(content))
            .put("spaceType", spaceType).put("sensitivity", "INTERNAL")
            .put("idempotencyKey", UUID.randomUUID().toString())
        body.put("templateId", templateId ?: JSONObject.NULL)
            .put("spaceId", spaceId ?: JSONObject.NULL).put("folderId", folderId ?: JSONObject.NULL)
        return parseDocumentSummary(JSONObject(execute("/api/v1/documents", "POST", body)))
    }

    suspend fun documentFolders(
        spaceType: String = "PERSONAL",
        spaceId: String? = null,
        parentId: String? = null,
    ): List<DocumentFolder> {
        val parameters = mutableListOf("spaceType=${path(spaceType)}")
        spaceId?.let { parameters += "spaceId=${path(it)}" }
        parentId?.let { parameters += "parentId=${path(it)}" }
        return JSONArray(execute("/api/v1/documents/folders?${parameters.joinToString("&")}"))
            .objects().map(::parseDocumentFolder)
    }

    suspend fun createDocumentFolder(
        name: String,
        spaceType: String = "PERSONAL",
        spaceId: String? = null,
        parentId: String? = null,
    ): DocumentFolder {
        val body = JSONObject().put("name", name).put("spaceType", spaceType)
            .put("spaceId", spaceId ?: JSONObject.NULL).put("parentId", parentId ?: JSONObject.NULL)
        return parseDocumentFolder(JSONObject(execute("/api/v1/documents/folders", "POST", body)))
    }

    suspend fun documentTemplates(): List<DocumentTemplate> =
        JSONArray(execute("/api/v1/documents/templates")).objects().map(::parseDocumentTemplate)

    suspend fun createDocumentTemplate(
        name: String,
        kind: String,
        content: Map<String, Any?>,
    ): DocumentTemplate = parseDocumentTemplate(JSONObject(execute(
        "/api/v1/documents/templates", "POST",
        JSONObject().put("name", name).put("kind", kind).put("content", mapToJson(content)),
    )))

    suspend fun documentContent(fileId: String, version: Int? = null): DocumentContent {
        val suffix = version?.let { "?version=$it" }.orEmpty()
        return parseDocumentContent(JSONObject(execute("/api/v1/documents/$fileId/content$suffix")))
    }

    suspend fun documentDraft(fileId: String): Pair<Int, Map<String, Any?>>? =
        readDocumentDraft(fileId)?.let { it.version to it.content }

    internal suspend fun readDocumentDraft(fileId: String): DocumentDraft? = try {
        parseDraft(fileId, JSONObject(execute("/api/v1/documents/$fileId/draft")))
    } catch (failure: ApiException) {
        // A hidden or removed document also returns 404. Only an authorized absence is an empty draft.
        if (failure.status == 404 && failure.code == "RESOURCE_NOT_FOUND" &&
            failure.message.startsWith("DOCUMENT_DRAFT_NOT_FOUND:")) null else throw failure
    }

    suspend fun setDocumentFavorite(fileId: String, favorite: Boolean) {
        execute("/api/v1/documents/$fileId/favorite", "PUT", JSONObject().put("favorite", favorite))
    }

    private fun parseDraft(fileId: String, draft: JSONObject): DocumentDraft {
        require(draft.getString("fileId") == fileId)
        val key = (draft.opt("idempotencyKey") as? String)?.takeIf { it.isNotBlank() && it.length <= 120 }
        return DocumentDraft(draft.getInt("baseVersion"), jsonObjectToMap(draft.getJSONObject("content")), key)
    }

    internal suspend fun saveDocumentDraft(fileId: String, baseVersion: Int, content: Map<String, Any?>,
        commandId: String, expectedDraftKey: String): String {
        val response = execute("/api/v1/documents/$fileId/draft", "PUT", JSONObject().put("baseVersion", baseVersion)
            .put("content", mapToJson(content)).put("saveSource", "AUTO_SAVE")
            .put("idempotencyKey", commandId).put("expectedDraftKey", expectedDraftKey))
        val draft = parseDraft(fileId, JSONObject(response))
        check(draft.version == baseVersion && draft.key == commandId)
        return commandId
    }

    suspend fun saveDocument(fileId: String, baseVersion: Int, content: Map<String, Any?>,
        source: String, commandId: String = UUID.randomUUID().toString(),
        expectedDraftKey: String? = null): DocumentContent = parseDocumentContent(JSONObject(execute(
        "/api/v1/documents/$fileId/save", "POST", JSONObject().put("baseVersion", baseVersion)
            .put("content", mapToJson(content)).put("saveSource", source)
            .put("idempotencyKey", commandId).put("expectedDraftKey", expectedDraftKey),
    )))

    suspend fun documentVersions(fileId: String): List<DocumentVersion> =
        JSONArray(execute("/api/v1/documents/$fileId/versions")).objects().map { json ->
            DocumentVersion(json.getInt("versionNo"), json.optInt("baseVersion"), json.getString("saveSource"),
                json.getLong("sizeBytes"), json.getString("createdAt"))
        }

    suspend fun restoreDocumentVersion(fileId: String, version: Int, commandId: String = UUID.randomUUID().toString(),
        expectedVersion: Int? = null): DocumentContent =
        parseDocumentContent(JSONObject(execute("/api/v1/documents/$fileId/versions/$version/restore", "POST",
            JSONObject().put("idempotencyKey", commandId).put("expectedVersion", expectedVersion))))

    suspend fun groups(): List<GroupConversation> = JSONArray(execute("/api/v1/groups"))
        .objects().map { json ->
            GroupConversation(json.getString("id"), json.getString("name"), json.getString("role"),
                json.optInt("memberCount"), json.optLong("lastSequence"), json.optLong("unreadCount"),
                json.nullable("latestContent"), json.nullable("latestCreatedAt"), json.optBoolean("pinned"),
                json.optBoolean("muted"), json.optString("draft"), json.optString("description"),
                json.optBoolean("muteAll"), json.optString("memberListVisibility", "ALL_MEMBERS"),
                json.optString("groupType", "STANDARD"), json.nullable("templateKey"))
        }

    suspend fun groupTemplates(): List<GroupTemplate> =
        JSONArray(execute("/api/v1/groups/templates")).objects().map { json ->
            GroupTemplate(json.getString("templateKey"), json.getString("name"), json.getString("groupType"),
                json.optString("description"), json.optBoolean("muteAll"),
                json.optString("memberListVisibility", "ALL_MEMBERS"))
        }

    suspend fun createGroup(
        name: String,
        memberIds: List<String>,
        groupType: String = "STANDARD",
        templateKey: String? = null,
    ): GroupConversation {
        val body = JSONObject().put("name", name).put("memberIds", JSONArray(memberIds)).put("groupType", groupType)
        templateKey?.let { body.put("templateKey", it) }
        return parseGroup(JSONObject(execute("/api/v1/groups", "POST", body)))
    }

    suspend fun groupMembers(groupId: String): List<GroupMember> =
        JSONArray(execute("/api/v1/groups/$groupId/members")).objects().map { json ->
            GroupMember(
                json.getString("userId"), json.getString("username"), json.getString("displayName"),
                json.getString("role"), json.nullable("mutedUntil"),
            )
        }

    suspend fun inviteGroupMembers(groupId: String, userIds: List<String>): List<GroupMember> {
        val body = JSONObject().put("userIds", JSONArray(userIds))
        return JSONArray(execute("/api/v1/groups/$groupId/members", "POST", body)).objects().map { json ->
            GroupMember(
                json.getString("userId"), json.getString("username"), json.getString("displayName"),
                    json.getString("role"), json.nullable("mutedUntil"),
            )
        }
    }

    suspend fun removeGroupMember(groupId: String, userId: String) {
        execute("/api/v1/groups/$groupId/members/$userId", "DELETE", JSONObject())
    }

    suspend fun changeGroupMemberRole(groupId: String, userId: String, role: String): GroupMember {
        val json = JSONObject(execute(
            "/api/v1/groups/$groupId/members/$userId/role", "PUT", JSONObject().put("role", role),
        ))
        return GroupMember(json.getString("userId"), json.getString("username"), json.getString("displayName"),
            json.getString("role"), json.nullable("mutedUntil"))
    }

    suspend fun transferGroupOwner(groupId: String, userId: String) {
        execute("/api/v1/groups/$groupId/transfer-owner", "POST", JSONObject().put("newOwnerUserId", userId))
    }

    suspend fun leaveGroup(groupId: String) {
        execute("/api/v1/groups/$groupId/leave", "POST", JSONObject())
    }

    suspend fun dissolveGroup(groupId: String) {
        execute("/api/v1/groups/$groupId/dissolve", "POST", JSONObject().put("confirmation", "DISSOLVE"))
    }

    suspend fun updateGroupMemberMute(groupId: String, userId: String, mutedUntil: String?): GroupMember {
        val body = JSONObject().put("confirmation", "CONFIRM_MEMBER_MUTE")
        body.put("mutedUntil", mutedUntil ?: JSONObject.NULL)
        val json = JSONObject(execute("/api/v1/groups/$groupId/members/$userId/mute", "PUT", body))
        return GroupMember(json.getString("userId"), json.getString("username"), json.getString("displayName"),
            json.getString("role"), json.nullable("mutedUntil"))
    }

    suspend fun updateGroupProfile(groupId: String, name: String, description: String): GroupConversation {
        val body = JSONObject().put("name", name).put("description", description)
        return parseGroup(JSONObject(execute("/api/v1/groups/$groupId/profile", "PUT", body)))
    }

    suspend fun updateGroupPolicy(
        groupId: String,
        muteAll: Boolean,
        memberListVisibility: String,
    ): GroupConversation = parseGroup(JSONObject(execute(
        "/api/v1/groups/$groupId/policy", "PUT",
        JSONObject().put("muteAll", muteAll).put("memberListVisibility", memberListVisibility)
            .put("confirmation", "CONFIRM_GOVERNANCE_CHANGE"),
    )))

    suspend fun updateConversationPreference(conversation: Conversation, pinned: Boolean, muted: Boolean): Conversation {
        val body = JSONObject().put("pinned", pinned).put("muted", muted).put("draft", conversation.draft)
        return parseConversation(JSONObject(execute(
            "/api/v1/messaging/conversations/${conversation.id}/preference", "PUT", body,
        )))
    }

    suspend fun updateGroupPreference(group: GroupConversation, pinned: Boolean, muted: Boolean): GroupConversation {
        val body = JSONObject().put("pinned", pinned).put("muted", muted).put("draft", group.draft)
        val json = JSONObject(execute("/api/v1/groups/${group.id}/preference", "PUT", body))
        return parseGroup(json)
    }

    suspend fun directory(keyword: String? = null, departmentId: String? = null): List<DirectoryMember> {
        val query = buildList {
            keyword?.takeIf(String::isNotBlank)?.let {
                add("keyword=${java.net.URLEncoder.encode(it, "UTF-8")}")
            }
            departmentId?.takeIf(String::isNotBlank)?.let {
                add("departmentId=${java.net.URLEncoder.encode(it, "UTF-8")}")
            }
        }.joinToString("&").let { if (it.isBlank()) "" else "?$it" }
        return JSONArray(execute("/api/v1/organization/directory$query")).objects().map { json ->
            DirectoryMember(json.getString("id"), json.getString("username"), json.getString("displayName"),
                json.nullable("employeeNo"), json.getString("status"), json.nullable("primaryDepartmentId"),
                json.nullable("managerUserId"), json.optString("memberType", "INTERNAL"),
                json.nullable("externalOrganization"), json.optBoolean("favorite"), json.optBoolean("blocked"))
        }
    }

    suspend fun updateContactPreference(userId: String, favorite: Boolean, blocked: Boolean): DirectoryMember {
        val json = JSONObject(execute(
            "/api/v1/organization/contacts/$userId/preference", "PUT",
            JSONObject().put("favorite", favorite).put("blocked", blocked),
        ))
        return DirectoryMember(json.getString("id"), json.getString("username"), json.getString("displayName"),
            json.nullable("employeeNo"), json.getString("status"), json.nullable("primaryDepartmentId"),
            json.nullable("managerUserId"), json.optString("memberType", "INTERNAL"),
            json.nullable("externalOrganization"), json.optBoolean("favorite"), json.optBoolean("blocked"))
    }

    suspend fun departments(): List<OrganizationDepartment> =
        JSONArray(execute("/api/v1/organization/departments")).objects().map { json ->
            OrganizationDepartment(
                json.getString("id"), json.nullable("parentId"), json.getString("name"),
                json.optInt("sortOrder"), json.getString("status"),
            )
        }

    suspend fun messageContext(id: String, group: Boolean, messageId: String): List<ChatMessage> {
        val prefix = if (group) "groups" else "messaging/conversations"
        return decodeMessages(execute("/api/v1/$prefix/${path(id)}/messages/${path(messageId)}/context"))
    }

    suspend fun messages(conversationId: String, afterSequence: Long, limit: Int = 100): List<ChatMessage> =
        JSONArray(execute("/api/v1/messaging/conversations/$conversationId/messages?afterSequence=$afterSequence&limit=$limit"))
            .objects().map(::parseMessage)

    suspend fun groupMessages(groupId: String, afterSequence: Long, limit: Int = 100): List<ChatMessage> =
        JSONArray(execute("/api/v1/groups/$groupId/messages?afterSequence=$afterSequence&limit=$limit"))
            .objects().map { parseMessage(it, groupId) }

    suspend fun sendMessage(
        conversationId: String,
        content: String,
        replyToMessageId: String? = null,
        important: Boolean = false,
        deliveryReason: String? = null,
        clientMessageId: String = UUID.randomUUID().toString(),
    ): ChatMessage {
        val body = JSONObject().put("clientMessageId", clientMessageId).put("content", content)
            .put("important", important)
        replyToMessageId?.let { body.put("replyToMessageId", it) }
        deliveryReason?.takeIf(String::isNotBlank)?.let { body.put("deliveryReason", it) }
        return parseMessage(JSONObject(execute("/api/v1/messaging/conversations/$conversationId/messages", "POST", body)))
    }

    suspend fun sendGroupMessage(
        groupId: String,
        content: String,
        replyToMessageId: String? = null,
        important: Boolean = false,
        mentionedUserIds: List<String> = emptyList(),
        mentionAll: Boolean = false,
        deliveryReason: String? = null,
        clientMessageId: String = UUID.randomUUID().toString(),
    ): ChatMessage {
        val body = JSONObject().put("clientMessageId", clientMessageId).put("content", content)
            .put("mentionAll", mentionAll).put("mentionedUserIds", JSONArray(mentionedUserIds))
            .put("important", important)
        replyToMessageId?.let { body.put("replyToMessageId", it) }
        deliveryReason?.takeIf(String::isNotBlank)?.let { body.put("deliveryReason", it) }
        return parseMessage(JSONObject(execute("/api/v1/groups/$groupId/messages", "POST", body)), groupId)
    }

    suspend fun groupPolls(groupId: String): List<GroupPoll> =
        JSONArray(execute("/api/v1/groups/$groupId/polls")).objects().map(::parseGroupPoll)

    suspend fun createGroupPoll(
        groupId: String,
        title: String,
        description: String,
        pollType: String,
        maxChoices: Int,
        anonymous: Boolean,
        closesAt: String,
        options: List<String>,
        resultVisibility: String = "ALWAYS",
    ): GroupPoll = parseGroupPoll(JSONObject(execute("/api/${if (resultVisibility == "ALWAYS") "v1" else "v2"}/groups/$groupId/polls", "POST",
        JSONObject().put("title", title).put("description", description).put("pollType", pollType)
            .put("maxChoices", maxChoices).put("anonymous", anonymous).put("closesAt", closesAt)
            .put("options", JSONArray(options)).put("resultVisibility", resultVisibility))))

    suspend fun voteGroupPoll(groupId: String, pollId: String, optionIds: List<String>): GroupPoll =
        parseGroupPoll(JSONObject(execute("/api/v1/groups/$groupId/polls/$pollId/vote", "PUT",
            JSONObject().put("optionIds", JSONArray(optionIds)))))

    suspend fun closeGroupPoll(groupId: String, pollId: String): GroupPoll =
        parseGroupPoll(JSONObject(execute("/api/v1/groups/$groupId/polls/$pollId/close", "POST",
            JSONObject().put("confirmation", "CLOSE_GROUP_POLL"))))

    suspend fun groupCheckIns(groupId: String): List<GroupCheckIn> =
        JSONArray(execute("/api/v1/groups/$groupId/check-ins")).objects().map(::parseGroupCheckIn)

    suspend fun createGroupCheckIn(
        groupId: String, title: String, purposeNotice: String, latitude: Double, longitude: Double,
        radiusMeters: Int, startsAt: String, endsAt: String,
    ): GroupCheckIn = parseGroupCheckIn(JSONObject(execute("/api/v1/groups/$groupId/check-ins", "POST",
        JSONObject().put("title", title).put("purposeNotice", purposeNotice).put("latitude", latitude)
            .put("longitude", longitude).put("radiusMeters", radiusMeters).put("startsAt", startsAt)
            .put("endsAt", endsAt))))

    suspend fun submitGroupCheckIn(
        groupId: String, checkInId: String, latitude: Double, longitude: Double, accuracyMeters: Double,
    ): GroupCheckIn = parseGroupCheckIn(JSONObject(execute(
        "/api/v1/groups/$groupId/check-ins/$checkInId/submit", "POST",
        JSONObject().put("latitude", latitude).put("longitude", longitude).put("accuracyMeters", accuracyMeters)
            .put("purposeAcknowledged", true),
    )))

    suspend fun requestGroupCheckInMakeup(groupId: String, checkInId: String, reason: String): GroupCheckIn =
        parseGroupCheckIn(JSONObject(execute(
            "/api/v1/groups/$groupId/check-ins/$checkInId/makeup-requests", "POST",
            JSONObject().put("reason", reason),
        )))

    suspend fun decideGroupCheckInMakeup(
        groupId: String, checkInId: String, requestId: String, approve: Boolean, decisionNote: String,
    ): GroupCheckIn = parseGroupCheckIn(JSONObject(execute(
        "/api/v1/groups/$groupId/check-ins/$checkInId/makeup-requests/$requestId/decision", "POST",
        JSONObject().put("approve", approve).put("decisionNote", decisionNote),
    )))

    suspend fun closeGroupCheckIn(groupId: String, checkInId: String): GroupCheckIn =
        parseGroupCheckIn(JSONObject(execute("/api/v1/groups/$groupId/check-ins/$checkInId/close", "POST",
            JSONObject().put("confirmation", "CLOSE_GROUP_CHECK_IN"))))

    suspend fun collectionTasks(groupId: String): List<CollectionTask> =
        JSONArray(execute("/api/v1/groups/$groupId/collection-tasks")).objects().map(::parseCollectionTask)

    suspend fun groupWorkspaceSummary(groupId: String): com.haochat.mobile.group.GroupWorkspaceSummary {
        val json = JSONObject(execute("/api/v1/groups/$groupId/workspace-summary"))
        fun section(name: String): com.haochat.mobile.group.GroupTaskSummary {
            val value = json.getJSONObject(name)
            val active = value.getInt("activeCount")
            val pending = value.getInt("pendingForMeCount")
            require(active >= 0 && pending in 0..active) { "Invalid workspace counts" }
            val latest = value.optJSONObject("latest")?.let {
                com.haochat.mobile.group.GroupTaskLink(it.getString("id"), it.getString("title"), it.getString("endsAt"))
            }
            return com.haochat.mobile.group.GroupTaskSummary(active, pending, latest)
        }
        return com.haochat.mobile.group.GroupWorkspaceSummary(json.getString("groupId"), section("polls"),
            section("checkIns"), section("collections"))
    }

    suspend fun createCollectionTask(
        groupId: String, title: String, description: String, dueAt: String,
        fields: List<CollectionFieldDefinition>,
    ): CollectionTask = parseCollectionTask(JSONObject(execute("/api/v1/groups/$groupId/collection-tasks", "POST",
        JSONObject().put("title", title).put("description", description).put("dueAt", dueAt)
            .put("fields", JSONArray(fields.map { field ->
                JSONObject().put("fieldKey", field.fieldKey).put("label", field.label.trim()).put("fieldType", field.fieldType)
                    .put("required", field.required)
            })))))

    suspend fun submitCollectionTask(groupId: String, taskId: String, values: Map<String, String>): CollectionTask =
        parseCollectionTask(JSONObject(execute(
            "/api/v1/groups/$groupId/collection-tasks/$taskId/submission", "PUT",
            JSONObject().put("values", JSONObject(values)),
        )))

    suspend fun closeCollectionTask(groupId: String, taskId: String): CollectionTask =
        parseCollectionTask(JSONObject(execute("/api/v1/groups/$groupId/collection-tasks/$taskId/close", "POST",
            JSONObject().put("confirmation", "CLOSE_GROUP_COLLECTION"))))

    suspend fun sendFileMessage(
        targetId: String, group: Boolean, fileId: String, clientMessageId: String = UUID.randomUUID().toString(),
    ): ChatMessage {
        val body = JSONObject().put("clientMessageId", clientMessageId).put("fileId", fileId)
        val path = if (group) "/api/v1/groups/$targetId/file-messages"
            else "/api/v1/messaging/conversations/$targetId/file-messages"
        return parseMessage(JSONObject(execute(path, "POST", body)), targetId)
    }

    suspend fun sendVoiceMessage(
        targetId: String,
        group: Boolean,
        fileId: String,
        durationSeconds: Int,
        clientMessageId: String,
    ): ChatMessage {
        val body = JSONObject().put("clientMessageId", clientMessageId).put("fileId", fileId)
            .put("durationSeconds", durationSeconds)
        val path = if (group) "/api/v1/groups/$targetId/voice-messages"
            else "/api/v1/messaging/conversations/$targetId/voice-messages"
        return parseMessage(JSONObject(execute(path, "POST", body)), targetId)
    }

    suspend fun markVoiceHeard(targetId: String, group: Boolean, messageId: String) {
        val path = if (group) "/api/v1/groups/$targetId/messages/$messageId/heard"
            else "/api/v1/messaging/conversations/$targetId/messages/$messageId/heard"
        execute(path, "POST", JSONObject())
    }

    suspend fun favoriteMessage(targetId: String, messageId: String, group: Boolean) {
        val path = if (group) "/api/v1/groups/$targetId/messages/$messageId/favorite"
            else "/api/v1/messaging/conversations/$targetId/messages/$messageId/favorite"
        execute(path, "POST", JSONObject())
    }

    suspend fun unfavoriteMessage(targetId: String, messageId: String, group: Boolean) {
        val path = if (group) "/api/v1/groups/$targetId/messages/$messageId/favorite"
            else "/api/v1/messaging/conversations/$targetId/messages/$messageId/favorite"
        execute(path, "DELETE")
    }

    suspend fun confirmImportant(targetId: String, messageId: String, group: Boolean): MessageConfirmation {
        val path = if (group) "/api/v1/groups/$targetId/messages/$messageId/confirm"
            else "/api/v1/messaging/conversations/$targetId/messages/$messageId/confirm"
        return parseConfirmation(JSONObject(execute(path, "POST", JSONObject())))
    }

    suspend fun messageConfirmation(targetId: String, messageId: String, group: Boolean): MessageConfirmation {
        val path = if (group) "/api/v1/groups/$targetId/messages/$messageId/confirmations"
            else "/api/v1/messaging/conversations/$targetId/messages/$messageId/confirmations"
        return parseConfirmation(JSONObject(execute(path)))
    }

    suspend fun editMessage(targetId: String, messageId: String, content: String, group: Boolean): ChatMessage {
        val path = if (group) "/api/v1/groups/$targetId/messages/$messageId"
            else "/api/v1/messaging/conversations/$targetId/messages/$messageId"
        return parseMessage(JSONObject(execute(path, "PATCH", JSONObject().put("content", content))), targetId)
    }

    suspend fun recallMessage(targetId: String, messageId: String, group: Boolean): ChatMessage {
        val path = if (group) "/api/v1/groups/$targetId/messages/$messageId/recall"
            else "/api/v1/messaging/conversations/$targetId/messages/$messageId/recall"
        return parseMessage(JSONObject(execute(path, "POST", JSONObject())), targetId)
    }

    suspend fun forwardMessage(
        sourceId: String,
        sourceGroup: Boolean,
        messageId: String,
        targetId: String,
        targetGroup: Boolean,
    ): MessageForwardResult = forwardMessages(
        sourceId = sourceId,
        sourceGroup = sourceGroup,
        messageIds = listOf(messageId),
        targetId = targetId,
        targetGroup = targetGroup,
        merged = false,
    )

    suspend fun forwardMessages(
        sourceId: String,
        sourceGroup: Boolean,
        messageIds: List<String>,
        targetId: String,
        targetGroup: Boolean,
        merged: Boolean,
        clientMessageId: String = UUID.randomUUID().toString(),
    ): MessageForwardResult {
        require(messageIds.isNotEmpty()) { "至少选择一条消息" }
        require(messageIds.size <= 50) { "一次最多转发 50 条消息" }
        val body = JSONObject()
            .put("sourceType", if (sourceGroup) "GROUP" else "DIRECT")
            .put("sourceConversationId", sourceId)
            .put("messageIds", JSONArray(messageIds))
            .put("targetType", if (targetGroup) "GROUP" else "DIRECT")
            .put("targetConversationId", targetId)
            .put("clientMessageId", clientMessageId)
            .put("mode", if (merged) "MERGED" else "SINGLE")
        val json = JSONObject(execute("/api/v1/message-forwards", "POST", body))
        return MessageForwardResult(json.getString("messageId"), json.optInt("sourceCount"), json.getString("mode"))
    }

    suspend fun markGroupRead(groupId: String, sequence: Long) {
        execute("/api/v1/groups/$groupId/read", "POST", JSONObject().put("sequence", sequence))
    }

    suspend fun uploadFile(
        name: String,
        mediaType: String,
        bytes: ByteArray,
        canRefresh: Boolean = true,
    ): SecureFile = uploadMultipart("/api/v1/files", name, mediaType, bytes, canRefresh, requestSessions.capture())

    private suspend fun uploadMultipart(
        path: String, name: String, mediaType: String, bytes: ByteArray, canRefresh: Boolean,
        lease: RequestSessionScopes.Lease, requestId: String = UUID.randomUUID().toString(),
    ): SecureFile {
        return scopedIo(lease) {
            val session = requestSessions.session(lease)
            val multipart = MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("file", name, bytes.toRequestBody(mediaType.toMediaType())).build()
            val request = Request.Builder().url(root + path)
                .header("Accept", "application/json").header("Authorization", "Bearer ${session.accessToken}")
                .header("X-HaoChat-Device-Id", deviceId).header("X-HaoChat-Device-Name", deviceName)
                .header("X-HaoChat-Device-Platform", "ANDROID").header("X-Request-Id", requestId)
                .post(multipart).build()
            client.newCall(request).execute().use { response ->
                requestSessions.session(lease)
                val content = response.body?.string().orEmpty()
                requestSessions.session(lease)
                if (response.code == 401 && canRefresh) {
                    refreshSession(lease, session)
                    return@scopedIo uploadMultipart(path, name, mediaType, bytes, false, lease, requestId)
                }
                if (!response.isSuccessful) throw apiException(response.code, content)
                parseFile(JSONObject(content))
            }
        }
    }

    suspend fun fileMetadata(fileId: String): SecureFile = parseFile(JSONObject(execute("/api/v1/files/$fileId")))

    suspend fun writeFileContent(
        fileId: String,
        action: String,
        output: OutputStream,
        maximumBytes: Long,
        canRefresh: Boolean = true,
    ): FileTransfer = writeScopedFileContent(fileId, action, output, maximumBytes, canRefresh, requestSessions.capture())

    suspend fun writeExternalFileContent(fileId: String, output: OutputStream, maximumBytes: Long): FileTransfer =
        writeScopedFileContent(fileId, "DOWNLOAD", output, maximumBytes, true, requestSessions.capture(), externalOpen = true)

    private suspend fun writeScopedFileContent(
        fileId: String, action: String, output: OutputStream, maximumBytes: Long, canRefresh: Boolean,
        lease: RequestSessionScopes.Lease,
        externalOpen: Boolean = false,
    ): FileTransfer {
        require(action == "PREVIEW" || action == "DOWNLOAD") { "不支持的文件动作" }
        require(maximumBytes >= 0) { "无效的文件大小限制" }
        return scopedIo(lease) {
            requestSessions.session(lease)
            val ticketBody = JSONObject().put("action", action)
            val ticketPath = if (externalOpen) "/api/v1/documents/$fileId/open-with" else "/api/v1/files/$fileId/access-ticket"
            val ticket = JSONObject(execute(ticketPath, "POST", ticketBody, lease = lease)).getString("ticket")
            val session = requestSessions.session(lease)
            val url = "$root/api/v1/files/$fileId/content?action=$action&ticket=${java.net.URLEncoder.encode(ticket, "UTF-8")}" // short-lived ticket, never access token.
            val request = Request.Builder().url(url).header("Authorization", "Bearer ${session.accessToken}")
                .header("X-HaoChat-Device-Id", deviceId).header("Cache-Control", "no-store").build()
            client.newCall(request).execute().use { response ->
                requestSessions.session(lease)
                if (response.code == 401 && canRefresh) {
                    refreshSession(lease, session)
                    return@scopedIo writeScopedFileContent(fileId, action, output, maximumBytes, false, lease, externalOpen)
                }
                if (!response.isSuccessful) throw ApiException(response.code, null, "文件访问被拒绝（${response.code}）")
                val body = response.body ?: throw ApiException(502, "EMPTY_FILE_RESPONSE", "服务端未返回文件内容")
                if (body.contentLength() > maximumBytes) throw ApiException(413, "FILE_TOO_LARGE", "文件超过本机允许的大小")
                val rawName = response.header("Content-Disposition")?.substringAfter("filename*=UTF-8''", "")
                    ?.substringBefore(';')?.takeIf(String::isNotBlank)
                val transferContext = coroutineContext
                val guardedOutput = object : OutputStream() {
                    override fun write(value: Int) {
                        transferContext.ensureActive()
                        requestSessions.session(lease)
                        output.write(value)
                    }
                    override fun write(bytes: ByteArray, offset: Int, length: Int) {
                        transferContext.ensureActive()
                        requestSessions.session(lease)
                        output.write(bytes, offset, length)
                    }
                }
                val transferred = try {
                    copyLimited(body.byteStream(), guardedOutput, maximumBytes)
                } catch (_: StreamLimitExceededException) {
                    throw ApiException(413, "FILE_TOO_LARGE", "文件超过本机允许的大小")
                }
                requestSessions.session(lease)
                transferContext.ensureActive()
                output.flush()
                FileTransfer(rawName?.let { java.net.URLDecoder.decode(it, "UTF-8") } ?: "haochat-file",
                    response.header("Content-Type") ?: "application/octet-stream", transferred)
            }
        }
    }

    suspend fun notifications(unreadOnly: Boolean = false): List<AppNotification> =
        JSONArray(execute("/api/v1/notifications?unreadOnly=$unreadOnly&limit=100")).objects().map { json ->
            AppNotification(json.getString("id"), json.getString("type"), json.nullable("actorDisplayName"),
                json.getString("resourceType"), json.getString("resourceId"),
                json.nullable("bodyPreview"), json.nullable("readAt"), json.getString("createdAt"), json.nullable("groupId"))
        }

    suspend fun notificationPreference(): NotificationPreference = parseNotificationPreference(
        JSONObject(execute("/api/v1/notifications/preference")),
    )

    suspend fun updateNotificationPreference(
        quietHoursEnabled: Boolean,
        quietStart: String?,
        quietEnd: String?,
        previewEnabled: Boolean,
        mutedCategories: List<String>,
    ): NotificationPreference {
        val body = JSONObject().put("quietHoursEnabled", quietHoursEnabled)
            .put("previewEnabled", previewEnabled).put("mutedCategories", JSONArray(mutedCategories))
        body.put("quietStart", quietStart ?: JSONObject.NULL).put("quietEnd", quietEnd ?: JSONObject.NULL)
        return parseNotificationPreference(JSONObject(execute("/api/v1/notifications/preference", "PUT", body)))
    }

    suspend fun markAllNotificationsRead() { execute("/api/v1/notifications/read-all", "POST", JSONObject()) }

    suspend fun markNotificationRead(notificationId: String) {
        execute("/api/v1/notifications/$notificationId/read", "POST", JSONObject())
    }

    suspend fun businessSpaces(): List<BusinessSpace> =
        JSONArray(execute("/api/v1/organization/business-spaces")).objects().map(::parseBusinessSpace)

    suspend fun applyToBusinessSpace(spaceId: String, reason: String): BusinessSpace =
        parseBusinessSpace(JSONObject(execute("/api/v1/organization/business-spaces/$spaceId/join-requests", "POST",
            JSONObject().put("reason", reason.takeIf(String::isNotBlank) ?: JSONObject.NULL))))

    suspend fun decideBusinessSpace(spaceId: String, requestId: String, approve: Boolean): BusinessSpace =
        parseBusinessSpace(JSONObject(execute(
            "/api/v1/organization/business-spaces/$spaceId/join-requests/$requestId/decision", "POST",
            JSONObject().put("approve", approve),
        )))

    suspend fun cancelBusinessSpaceRequest(spaceId: String): BusinessSpace =
        parseBusinessSpace(JSONObject(execute(
            "/api/v1/organization/business-spaces/$spaceId/join-requests/cancel", "POST", JSONObject(),
        )))

    suspend fun leaveBusinessSpace(spaceId: String): BusinessSpace =
        parseBusinessSpace(JSONObject(execute(
            "/api/v1/organization/business-spaces/$spaceId/members/me", "DELETE",
        )))

    suspend fun approvalTasks(): List<ApprovalTask> =
        JSONArray(execute("/api/v1/approvals/tasks")).objects().map(::parseApprovalTask)

    suspend fun approvalInstances(view: String = "MINE"): List<ApprovalSummary> =
        JSONArray(execute("/api/v1/approvals/instances?view=${java.net.URLEncoder.encode(view, "UTF-8")}"))
            .objects().map(::parseApprovalSummary)

    suspend fun approvalDefinitions(): List<ApprovalDefinitionSummary> =
        JSONArray(execute("/api/v1/approvals/definitions")).objects().map { json ->
            ApprovalDefinitionSummary(
                json.getString("id"), json.getString("name"), json.optString("description"),
                json.getString("status"), json.optInt("currentVersion"), json.nullable("templateCode"),
            )
        }

    suspend fun approvalDefinition(definitionId: String): ApprovalDefinition {
        val json = JSONObject(execute("/api/v1/approvals/definitions/$definitionId"))
        return ApprovalDefinition(
            json.getString("id"), json.getString("name"), json.optString("description"),
            json.getString("status"), json.optJSONArray("fields")?.objects()?.map { field ->
                ApprovalFormField(
                    field.getString("key"), field.getString("label"), field.getString("type"),
                    field.optBoolean("required"), field.optJSONArray("options")?.let { options ->
                        (0 until options.length()).map(options::getString)
                    } ?: emptyList(),
                )
            } ?: emptyList(),
        )
    }

    suspend fun submitApproval(
        definitionId: String,
        title: String,
        formData: Map<String, String>,
        fileIds: List<String> = emptyList(),
    ): ApprovalInstance {
        val values = JSONObject().apply { formData.forEach(::put) }
        val body = JSONObject().put("definitionId", definitionId).put("title", title)
            .put("formData", values).put("fileIds", JSONArray(fileIds))
        return parseApprovalInstance(JSONObject(execute("/api/v1/approvals/instances", "POST", body)))
    }

    suspend fun approvalInstance(instanceId: String): ApprovalInstance =
        parseApprovalInstance(JSONObject(execute("/api/v1/approvals/instances/$instanceId")))

    suspend fun decideApproval(taskId: String, decision: String, opinion: String): ApprovalInstance =
        parseApprovalInstance(JSONObject(execute(
            "/api/v1/approvals/tasks/$taskId/decision", "POST",
            JSONObject().put("decision", decision).put("opinion", opinion),
        )))

    suspend fun withdrawApproval(instanceId: String, reason: String): ApprovalInstance =
        parseApprovalInstance(JSONObject(execute(
            "/api/v1/approvals/instances/$instanceId/withdraw", "POST",
            JSONObject().put("reason", reason).put("confirmation", "WITHDRAW_APPROVAL"),
        )))

    suspend fun remindApproval(instanceId: String): ApprovalInstance =
        parseApprovalInstance(JSONObject(execute(
            "/api/v1/approvals/instances/$instanceId/remind", "POST", JSONObject(),
        )))

    suspend fun transferApproval(taskId: String, toUserId: String, reason: String): ApprovalInstance =
        parseApprovalInstance(JSONObject(execute(
            "/api/v1/approvals/tasks/$taskId/transfer", "POST",
            JSONObject().put("toUserId", toUserId).put("reason", reason),
        )))

    suspend fun returnApproval(taskId: String, reason: String): ApprovalInstance =
        parseApprovalInstance(JSONObject(execute(
            "/api/v1/approvals/tasks/$taskId/return", "POST",
            JSONObject().put("reason", reason).put("confirmation", "RETURN_APPROVAL_TASK"),
        )))

    suspend fun countersignApproval(taskId: String, userId: String, reason: String): ApprovalInstance =
        parseApprovalInstance(JSONObject(execute(
            "/api/v1/approvals/tasks/$taskId/countersign", "POST",
            JSONObject().put("userId", userId).put("reason", reason),
        )))

    suspend fun attendanceToday(): AttendanceToday =
        parseAttendanceToday(JSONObject(execute("/api/v1/attendance/today")))

    suspend fun attendanceResults(from: LocalDate, to: LocalDate): List<AttendanceDailyResult> =
        JSONArray(execute("/api/v1/attendance/results?from=$from&to=$to")).objects().map { json ->
            AttendanceDailyResult(
                date = json.getString("date"),
                statusCode = json.getString("statusCode"),
                statusDescription = json.optString("statusDescription"),
                shiftName = json.nullable("shiftName"),
                clockCount = json.optJSONArray("clocks")?.length() ?: 0,
                corrected = (json.optJSONArray("corrections")?.length() ?: 0) > 0,
            )
        }

    suspend fun attendanceSummary(from: LocalDate, to: LocalDate): AttendanceResultSummary? =
        JSONArray(execute("/api/v1/attendance/summary?from=$from&to=$to")).objects().firstOrNull()?.let { json ->
            AttendanceResultSummary(
                json.getString("from"), json.getString("to"), json.optInt("totalDays"),
                json.optInt("workingDays"), json.optInt("normalDays"), json.optInt("abnormalDays"),
                json.optInt("leaveDays"), json.optInt("nonWorkingDays"), json.optInt("unassignedDays"),
                json.optInt("correctedDays"),
            )
        }

    suspend fun clockAttendance(
        clockType: String,
        method: String,
        wifiIdentifier: String? = null,
        latitude: Double? = null,
        longitude: Double? = null,
        locationLabel: String? = null,
        note: String = "",
        privacyAcknowledged: Boolean = false,
    ): AttendanceToday {
        val body = JSONObject().put("clockType", clockType).put("method", method)
            .put("wifiIdentifier", wifiIdentifier ?: JSONObject.NULL)
            .put("latitude", latitude ?: JSONObject.NULL).put("longitude", longitude ?: JSONObject.NULL)
            .put("locationLabel", locationLabel ?: JSONObject.NULL).put("note", note)
            .put("privacyAcknowledged", privacyAcknowledged)
        return parseAttendanceToday(JSONObject(execute("/api/v1/attendance/clock-records", "POST", body)))
    }

    suspend fun leaveBalances(year: Int = Year.now().value): List<LeaveBalance> =
        JSONArray(execute("/api/v1/attendance/leave-balances?year=$year")).objects().map { json ->
            LeaveBalance(
                json.getString("leaveTypeId"), json.getString("name"), json.getInt("year"),
                json.getInt("allocatedMinutes"), json.getInt("usedMinutes"), json.getInt("remainingMinutes"),
                json.optBoolean("allowOverdraft"),
            )
        }

    suspend fun leaveRequests(): List<LeaveRequestSummary> =
        JSONArray(execute("/api/v1/attendance/leave-requests")).objects().map { json ->
            LeaveRequestSummary(
                json.getString("id"), json.getString("leaveTypeName"), json.getString("startDate"),
                json.getString("endDate"), json.optInt("requestedMinutes"), json.optString("reason"),
                json.getString("status"), json.getString("appliedAt"), json.getString("approvalInstanceId"),
            )
        }

    suspend fun cancelApprovedLeave(leaveRequestId: String, reason: String): LeaveRequestSummary =
        parseLeaveRequest(JSONObject(execute(
            "/api/v1/attendance/leave-requests/$leaveRequestId/cancel", "POST",
            JSONObject().put("reason", reason).put("confirmation", "CANCEL_APPROVED_LEAVE"),
        )))

    suspend fun leaveTypes(): List<LeaveType> =
        JSONArray(execute("/api/v1/attendance/leave-types")).objects().map { json ->
            LeaveType(
                json.getString("id"), json.getString("code"), json.getString("name"),
                json.optInt("minimumUnitMinutes"), json.optBoolean("proofRequired"), json.getString("status"),
            )
        }

    suspend fun applyLeave(
        leaveTypeId: String,
        startDate: String,
        endDate: String,
        durationUnit: String,
        requestedMinutes: Int?,
        reason: String,
        approvalDefinitionId: String,
    ): LeaveRequestSummary {
        val body = JSONObject().put("leaveTypeId", leaveTypeId).put("startDate", startDate)
            .put("endDate", endDate).put("durationUnit", durationUnit).put("reason", reason)
            .put("approvalDefinitionId", approvalDefinitionId)
        if (requestedMinutes != null) body.put("requestedMinutes", requestedMinutes)
        return parseLeaveRequest(JSONObject(execute("/api/v1/attendance/leave-requests", "POST", body)))
    }

    suspend fun correctionRequests(): List<AttendanceCorrectionRequest> =
        JSONArray(execute("/api/v1/attendance/correction-requests")).objects().map(::parseCorrectionRequest)

    suspend fun attendanceRequestPolicy(): AttendanceRequestPolicy {
        val json = JSONObject(execute("/api/v1/attendance/request-policy"))
        return AttendanceRequestPolicy(json.optInt("windowDays"), json.optInt("monthlyLimit"))
    }

    suspend fun applyAttendanceCorrection(
        date: String,
        requestType: String,
        requestedStatusCode: String,
        reason: String,
        approvalDefinitionId: String,
    ): AttendanceCorrectionRequest {
        val body = JSONObject().put("date", date).put("requestType", requestType)
            .put("requestedStatusCode", requestedStatusCode).put("reason", reason)
            .put("approvalDefinitionId", approvalDefinitionId)
        return parseCorrectionRequest(JSONObject(execute("/api/v1/attendance/correction-requests", "POST", body)))
    }

    suspend fun devices(): List<AccountDevice> =
        JSONArray(execute("/api/v1/identity/devices")).objects().map { json ->
            AccountDevice(
                json.getString("id"), json.getString("name"), json.getString("platform"),
                json.getString("trustStatus"), json.getString("riskStatus"),
                json.getString("firstSeenAt"), json.getString("lastActiveAt"),
                json.optBoolean("current"), json.optInt("activeSessionCount"),
            )
        }

    suspend fun remoteLogoutDevice(deviceId: String) {
        execute(
            "/api/v1/identity/devices/$deviceId/remote-logout", "POST",
            JSONObject().put("confirmation", "REMOTE_LOGOUT"),
        )
    }

    suspend fun changeDeviceStatus(deviceId: String, disabled: Boolean) {
        execute(
            "/api/v1/identity/devices/$deviceId", "PATCH",
            JSONObject().put("disabled", disabled)
                .put("confirmation", if (disabled) "DISABLE_DEVICE" else "RESTORE_DEVICE"),
        )
    }

    suspend fun renameFile(fileId: String, displayName: String): SecureFile =
        parseFile(JSONObject(execute(
            "/api/v1/files/$fileId/name", "PUT", JSONObject().put("displayName", displayName),
        )))

    suspend fun moveFile(fileId: String, locationCode: String): SecureFile =
        parseFile(JSONObject(execute(
            "/api/v1/files/$fileId/location", "PUT", JSONObject().put("locationCode", locationCode),
        )))

    suspend fun copyFile(fileId: String, displayName: String, locationCode: String): SecureFile =
        parseFile(JSONObject(execute(
            "/api/v1/files/$fileId/copies", "POST",
            JSONObject().put("displayName", displayName).put("locationCode", locationCode),
        )))

    suspend fun deleteFile(fileId: String) {
        execute("/api/v1/files/$fileId", "DELETE", JSONObject().put("confirmation", "DELETE"))
    }

    suspend fun restoreFile(fileId: String): SecureFile =
        parseFile(JSONObject(execute("/api/v1/files/$fileId/restore", "POST", JSONObject())))

    suspend fun fileVersions(fileId: String): List<FileVersion> =
        JSONArray(execute("/api/v1/files/$fileId/versions")).objects().map { json ->
            FileVersion(
                json.getInt("versionNo"), json.getString("mediaType"), json.getLong("sizeBytes"),
                json.getString("sha256"), json.getString("createdBy"),
                if (json.isNull("sourceVersion")) null else json.getInt("sourceVersion"),
                json.getString("createdAt"),
            )
        }

    suspend fun uploadFileVersion(
        fileId: String,
        name: String,
        mediaType: String,
        bytes: ByteArray,
        canRefresh: Boolean = true,
    ): SecureFile = uploadMultipart("/api/v1/files/$fileId/versions", name, mediaType, bytes,
        canRefresh, requestSessions.capture())

    suspend fun restoreFileVersion(fileId: String, versionNo: Int): SecureFile =
        parseFile(JSONObject(execute("/api/v1/files/$fileId/versions/$versionNo/restore", "POST", JSONObject())))

    suspend fun fileLibrary(status: String = "AVAILABLE"): List<FileLibraryItem> =
        JSONArray(execute("/api/v1/files?status=${java.net.URLEncoder.encode(status, "UTF-8")}"))
            .objects().map { json ->
                FileLibraryItem(
                    json.getString("id"), json.getString("displayName"), json.getString("mediaType"),
                    json.getLong("sizeBytes"), json.getString("status"), json.optInt("currentVersion"),
                    json.getString("locationCode"), json.getString("createdAt"), json.optBoolean("canRestore"),
                )
            }

    suspend fun searchFiles(query: String): List<FileLibraryItem> =
        JSONArray(execute("/api/v1/files/search?query=${java.net.URLEncoder.encode(query, "UTF-8")}"))
            .objects().map { json ->
                FileLibraryItem(
                    json.getString("id"), json.getString("displayName"), json.getString("mediaType"),
                    json.getLong("sizeBytes"), json.getString("status"), json.optInt("currentVersion"),
                    json.getString("locationCode"), json.getString("createdAt"), json.optBoolean("canRestore"),
                )
            }

    suspend fun latestAnnouncement(groupId: String, groupName: String): GroupAnnouncement? {
        val content = execute("/api/v1/groups/$groupId/announcements/latest")
        if (content.isBlank()) return null
        return parseAnnouncement(JSONObject(content), groupName)
    }

    suspend fun confirmAnnouncement(groupId: String, groupName: String, announcementId: String): GroupAnnouncement =
        parseAnnouncement(JSONObject(execute(
            "/api/v1/groups/$groupId/announcements/$announcementId/confirm", "POST", JSONObject(),
        )), groupName)

    suspend fun publishAnnouncement(groupId: String, groupName: String, content: String): GroupAnnouncement =
        parseAnnouncement(JSONObject(execute(
            "/api/v1/groups/$groupId/announcements", "POST", JSONObject().put("content", content),
        )), groupName)

    private fun scopeParam(name: String, id: String?): String =
        id?.let { "&$name=${java.net.URLEncoder.encode(it, "UTF-8")}" }.orEmpty()

    suspend fun searchDirectMessages(query: String, conversationId: String? = null): List<MessageDiscoveryItem> =
        JSONArray(execute("/api/v1/messaging/search?query=${java.net.URLEncoder.encode(query, "UTF-8")}&limit=50" +
            scopeParam("conversationId", conversationId)))
            .objects().map { json ->
                MessageDiscoveryItem(
                    json.getString("messageId"), json.getString("conversationId"), false,
                    json.getString("senderUserId"), json.optString("content"), "TEXT", null, false,
                    json.getString("createdAt"),
                )
            }

    suspend fun searchGroupMessages(query: String, groupId: String? = null): List<MessageDiscoveryItem> =
        JSONArray(execute("/api/v1/groups/search/messages?query=${java.net.URLEncoder.encode(query, "UTF-8")}&limit=50" +
            scopeParam("groupId", groupId)))
            .objects().map { json ->
                MessageDiscoveryItem(
                    json.getString("messageId"), json.getString("groupId"), true,
                    json.getString("senderUserId"), json.optString("content"), "TEXT", null, false,
                    json.getString("createdAt"),
                )
            }

    suspend fun directFavorites(conversationId: String? = null): List<MessageDiscoveryItem> =
        JSONArray(execute("/api/v1/messaging/favorites?limit=100" + scopeParam("conversationId", conversationId)))
            .objects().map { json ->
            MessageDiscoveryItem(
                json.getString("messageId"), json.getString("conversationId"), false,
                json.getString("senderUserId"), json.optString("content"), json.getString("messageType"),
                json.nullable("fileId"), json.optBoolean("recalled"), json.getString("favoritedAt"),
            )
        }

    suspend fun groupFavorites(groupId: String? = null): List<MessageDiscoveryItem> =
        JSONArray(execute("/api/v1/groups/favorites?limit=100" + scopeParam("groupId", groupId))).objects().map { json ->
            MessageDiscoveryItem(
                json.getString("messageId"), json.getString("groupId"), true,
                json.getString("senderUserId"), json.optString("content"), json.getString("messageType"),
                json.nullable("fileId"), json.optBoolean("recalled"), json.getString("favoritedAt"),
            )
        }

    suspend fun markRead(conversationId: String, sequence: Long) {
        execute("/api/v1/messaging/conversations/$conversationId/read", "POST", JSONObject().put("sequence", sequence))
    }

    suspend fun realtimeTicket(): String = JSONObject(execute("/api/v1/messaging/realtime-ticket", "POST", JSONObject()))
        .getString("ticket")

    fun webSocketUrl(ticket: String): String = root
        .replaceFirst("https://", "wss://").replaceFirst("http://", "ws://") +
        "/ws/chat?ticket=${java.net.URLEncoder.encode(ticket, "UTF-8")}" // ticket is short-lived and one-time.

    fun httpClient(): OkHttpClient = client

    suspend fun logout() {
        val lease = runCatching { requestSessions.capture() }.getOrNull() ?: return
        runCatching { execute("/api/v1/identity/logout", "POST", JSONObject(), canRefresh = false, lease = lease) }
        runCatching { requestSessions.session(lease) }.getOrNull()?.let { requestSessions.clear(lease, it) }
    }

    private suspend fun <T> scopedIo(lease: RequestSessionScopes.Lease?, action: suspend () -> T): T {
        try {
            val result = withContext(Dispatchers.IO) { action() }
            lease?.let(requestSessions::session)
            return result
        } catch (failure: Exception) {
            lease?.let { requestSessions.ensureFailureOwned(it, failure is ApiException && failure.status == 401) }
            throw failure
        }
    }

    private suspend fun execute(
        path: String,
        method: String = "GET",
        body: JSONObject? = null,
        authenticated: Boolean = true,
        canRefresh: Boolean = true,
        lease: RequestSessionScopes.Lease? = if (authenticated) requestSessions.capture() else null,
        requestId: String = UUID.randomUUID().toString(),
    ): String {
        return scopedIo(lease) {
            val session = lease?.let(requestSessions::session)
            val request = request(path, method, body, session?.accessToken, requestId)
            client.newCall(request).execute().use { response ->
                lease?.let(requestSessions::session)
                val content = response.body?.string().orEmpty()
                lease?.let(requestSessions::session)
                if (response.code == 401 && lease != null && canRefresh) {
                    refreshSession(lease, requireNotNull(session))
                    return@scopedIo execute(path, method, body, authenticated, canRefresh = false,
                        lease = lease, requestId = requestId)
                }
                if (!response.isSuccessful) throw apiException(response.code, content)
                content
            }
        }
    }

    private suspend fun refreshSession(lease: RequestSessionScopes.Lease, rejected: Session) = lease.refreshGate.run(
        rejectedAccessToken = rejected.accessToken,
        currentAccessToken = { requestSessions.session(lease).accessToken },
    ) {
        val old = requestSessions.session(lease)
        val body = JSONObject().put("refreshToken", old.refreshToken)
        try {
            val replacement = parseSession(execute("/api/v1/identity/refresh", "POST", body, authenticated = false, canRefresh = false))
            requestSessions.refreshed(lease, old, replacement)
        } catch (failure: Exception) {
            val status = (failure as? ApiException)?.status
            if (SessionLifecyclePolicy.shouldClearSessionAfterRefreshFailure(status)) {
                if (!requestSessions.clear(lease, old)) throw SessionContextChanged()
            } else requestSessions.session(lease)
            throw failure
        }
    }

    private fun request(path: String, method: String, body: JSONObject?, accessToken: String?, requestId: String): Request {
        val builder = Request.Builder().url(root + path)
            .header("Accept", "application/json")
            .header("X-HaoChat-Device-Id", deviceId)
            .header("X-HaoChat-Device-Name", deviceName)
            .header("X-HaoChat-Device-Platform", "ANDROID")
            .header("X-Request-Id", requestId)
        if (!accessToken.isNullOrBlank()) builder.header("Authorization", "Bearer $accessToken")
        val requestBody = body?.toString()?.toRequestBody(jsonType)
        return when (method) {
            "POST" -> builder.post(requestBody ?: ByteArray(0).toRequestBody(null)).build()
            "PUT" -> builder.put(requestBody ?: ByteArray(0).toRequestBody(null)).build()
            "PATCH" -> builder.patch(requestBody ?: ByteArray(0).toRequestBody(null)).build()
            "DELETE" -> builder.delete(requestBody).build()
            else -> builder.get().build()
        }
    }

    private fun parseSession(text: String): Session {
        val json = JSONObject(text)
        return Session(json.getString("tenantId"), json.getString("userId"), json.getString("displayName"),
            json.getString("role"), json.getString("accessToken"), json.getString("refreshToken"),
            json.getString("accessExpiresAt"), json.getString("refreshExpiresAt"))
    }

    private fun parseAdminDashboard(json: JSONObject) = AdminDashboard(
        json.getString("domain"), json.getLong("tenantCount"), json.getLong("activeUsers"),
        json.getLong("messages"), json.getLong("files"), json.getLong("approvals"),
        json.getLong("clockRecords"), json.getLong("openAlerts"), json.getString("generatedAt"),
    )

    private fun parseAdminInvitation(json: JSONObject) = AdminInvitation(
        json.getString("id"), json.nullable("username"), json.nullable("displayName"),
        json.nullable("email"), json.nullable("phone"), json.getInt("maxUses"), json.getInt("usedCount"),
        json.getString("expiresAt"), json.nullable("revokedAt"),
    )

    private fun parseLifecycleUser(json: JSONObject) = LifecycleUser(
        json.getString("id"), json.getString("username"), json.getString("displayName"),
        json.getString("status"), json.getString("role"), json.getString("updatedAt"),
    )

    private fun parseRtcTenantPolicy(json: JSONObject) = RtcTenantPolicy(
        json.optBoolean("enabled"), json.optBoolean("mediaEnabled"), json.optBoolean("audioEnabled"),
        json.optBoolean("videoEnabled"), json.optBoolean("qualityTelemetryEnabled"),
        json.optBoolean("weakNetworkAudioFirst"), json.optString("allowedMemberType", "INTERNAL_ONLY"),
        json.optInt("maxConcurrentCalls"), json.optInt("maxConcurrentVideoCalls"),
        json.optInt("ringTimeoutSeconds"), json.optInt("reconnectTimeoutSeconds"),
    )

    private fun parseRtcMeetingPolicy(json: JSONObject) = RtcMeetingPolicy(
        json.optBoolean("enabled"), json.optInt("maxParticipants"), json.optBoolean("memberVideoEnabled"),
        json.optBoolean("screenShareEnabled"), json.optBoolean("recordingEnabled"),
    )

    private fun parseRiskAlert(json: JSONObject) = RiskAlert(
        json.getString("id"), json.getString("tenantId"), json.getString("type"), json.getString("severity"),
        json.getString("title"), json.getString("summary"), json.getString("status"),
        json.getInt("occurrenceCount"), json.getString("lastSeenAt"),
    )

    private fun parseAdminAuditEvent(json: JSONObject) = AdminAuditEvent(
        json.getString("id"), json.getString("tenantId"), json.nullable("actorUserId"),
        json.getString("eventType"), json.getString("targetType"), json.getString("targetId"),
        json.nullable("requestId"), json.getString("createdAt"),
    )

    private fun parseConversation(json: JSONObject) = Conversation(
        json.getString("id"), json.getString("peerUserId"), json.getString("peerDisplayName"),
        json.optLong("lastSequence"), json.optLong("unreadCount"), json.nullable("latestContent"),
        json.nullable("latestCreatedAt"), json.optBoolean("pinned"), json.optBoolean("muted"), json.optString("draft"),
        json.optString("peerMemberType", "INTERNAL"), json.nullable("peerExternalOrganization"),
        json.optBoolean("peerBlocked"),
    )

    private fun parseRtcCall(json: JSONObject) = RtcCall(
        json.getString("id"), json.getString("conversationId"), json.getString("initiatorUserId"),
        json.getString("calleeUserId"), json.getString("state"), json.nullable("endReason"),
        json.getLong("version"), json.getLong("sequence"), json.getString("expiresAt"), json.optString("mediaKind", "AUDIO"),
    )

    private fun parseRtcMeeting(json: JSONObject) = RtcMeeting(
        json.getString("id"), json.getString("groupId"), json.getString("title"), json.getString("state"),
        json.optBoolean("locked"), json.getLong("version"), json.getLong("sequence"),
        json.optString("recordingState", "DISABLED"),
        json.optJSONArray("participants")?.objects().orEmpty().map { participant ->
            RtcMeetingParticipant(participant.getString("userId"), participant.getString("displayName"),
                participant.getString("role"), participant.getString("status"), participant.nullable("activeDeviceId"),
                participant.optBoolean("microphoneMuted"), participant.optBoolean("speakingAllowed", true),
                participant.optBoolean("cameraEnabled"), participant.optBoolean("screenSharing"))
        },
    )

    private fun parseDocumentSummary(json: JSONObject) = DocumentSummary(
        json.getString("id"), json.getString("displayName"), json.getString("kind"), json.getString("status"),
        json.getInt("currentVersion"), json.getString("sensitivity"), json.getString("spaceType"),
        json.nullable("spaceId"), json.nullable("folderId"), json.optBoolean("favorite"),
        json.optJSONArray("permissions")?.let { array ->
            (0 until array.length()).map(array::getString).toSet()
        } ?: emptySet(),
    )

    private fun parseDocumentFolder(json: JSONObject) = DocumentFolder(
        json.getString("id"), json.nullable("parentId"), json.getString("spaceType"),
        json.nullable("spaceId"), json.getString("name"), json.getString("status"),
    )

    private fun parseDocumentTemplate(json: JSONObject) = DocumentTemplate(
        json.getString("id"), json.getString("name"), json.getString("kind"),
        jsonObjectToMap(json.getJSONObject("content")), json.optBoolean("active", true),
    )

    private fun parseDocumentContent(json: JSONObject) = DocumentContent(
        json.getString("fileId"), json.getInt("version"), json.getString("kind"),
        jsonObjectToMap(json.getJSONObject("content")), json.getString("etag"), json.getString("savedAt"),
    )

    private fun parseGroup(json: JSONObject) = GroupConversation(
        json.getString("id"), json.getString("name"), json.getString("role"), json.optInt("memberCount"),
        json.optLong("lastSequence"), json.optLong("unreadCount"), json.nullable("latestContent"),
        json.nullable("latestCreatedAt"), json.optBoolean("pinned"), json.optBoolean("muted"),
        json.optString("draft"), json.optString("description"), json.optBoolean("muteAll"),
        json.optString("memberListVisibility", "ALL_MEMBERS"), json.optString("groupType", "STANDARD"),
        json.nullable("templateKey"),
    )

    internal fun decodeMessages(raw: String) = JSONArray(raw).objects().map { parseMessage(it) }
    internal fun decodeDirectIndex(raw: String) = JSONArray(raw).objects().map(::parseConversation)
    internal fun decodeGroupIndex(raw: String) = JSONArray(raw).objects().map(::parseGroup)

    private fun parseMessage(json: JSONObject, fallbackConversationId: String? = null) = ChatMessage(json.getString("id"),
        json.nullable("conversationId") ?: json.nullable("groupId") ?: fallbackConversationId.orEmpty(),
        json.getString("senderUserId"), json.getLong("sequence"), json.optString("content"),
        json.getString("messageType"), json.getString("createdAt"), json.nullable("recalledAt"),
        json.nullable("fileId"), json.nullable("senderDisplayName"), json.nullable("replyToMessageId"),
        json.optBoolean("important"), json.nullable("editedAt"),
        json.optJSONArray("mentionedUserIds")?.let { array ->
            (0 until array.length()).map(array::getString)
        } ?: emptyList(), json.optBoolean("mentionAll"),
        json.takeIf { it.has("voiceDurationSeconds") && !it.isNull("voiceDurationSeconds") }
            ?.optInt("voiceDurationSeconds"),
        json.optBoolean("heardByMe", true))

    private fun parseConfirmation(json: JSONObject) = MessageConfirmation(
        json.getString("messageId"), json.optInt("confirmedCount"), json.optInt("requiredCount"),
        json.optBoolean("confirmedByMe"),
    )

    private fun parseNotificationPreference(json: JSONObject) = NotificationPreference(
        json.optBoolean("quietHoursEnabled"), json.nullable("quietStart"), json.nullable("quietEnd"),
        json.optBoolean("requestedPreviewEnabled"), json.optBoolean("effectivePreviewEnabled"),
        json.optJSONArray("mutedCategories")?.let { array ->
            (0 until array.length()).map(array::getString)
        } ?: emptyList(), json.optBoolean("enterprisePreviewEnabled"),
        json.optBoolean("sensitiveScreenCaptureBlocked", true),
        json.optBoolean("dynamicWatermarkEnabled", true),
    )

    private fun parseBusinessSpace(json: JSONObject) = BusinessSpace(
        json.getString("id"), json.getString("name"), json.optString("description"),
        json.getString("visibility"), json.nullable("visibilityDepartmentId"), json.getString("joinRule"),
        json.getString("status"), json.getString("membershipStatus"), json.nullable("memberRole"),
        json.optJSONArray("regions")?.objects()?.map { BusinessSpaceRegion(
            it.getString("id"), it.getString("name"), it.optInt("sortOrder"),
        ) } ?: emptyList(),
        json.optJSONArray("pendingRequests")?.objects()?.map { BusinessSpaceJoinRequest(
            it.getString("id"), it.getString("requesterUserId"), it.getString("requesterDisplayName"),
            it.getString("status"), it.nullable("reason"), it.getString("createdAt"),
        ) } ?: emptyList(),
    )

    private fun parseGroupPoll(json: JSONObject): GroupPoll {
        val rule = json.optString("resultVisibility", "ALWAYS")
        val visible = json.optBoolean("resultsVisible", rule == "ALWAYS")
        return GroupPoll(
            json.getString("id"), json.getString("groupId"), json.getString("createdBy"),
            json.getString("createdByDisplayName"), json.getString("title"), json.optString("description"),
            json.getString("pollType"), json.getInt("maxChoices"), json.optBoolean("anonymous"),
            json.getString("status"), json.getString("closesAt"), json.nullable("closedAt"),
            json.optInt("participantCount"), json.optBoolean("canManage"),
            json.getJSONArray("options").objects().map {
                GroupPollOption(it.getString("id"), it.getString("label"), it.optInt("sortOrder"),
                    if (!visible || it.isNull("voteCount")) null else it.getInt("voteCount"), it.optBoolean("selectedByMe"))
            }, resultVisibility = rule, resultsVisible = visible,
        )
    }

    private fun parseGroupCheckIn(json: JSONObject) = GroupCheckIn(
        json.getString("id"), json.getString("groupId"), json.getString("createdBy"),
        json.getString("createdByDisplayName"), json.getString("title"), json.getString("purposeNotice"),
        if (!json.optBoolean("canManage") || json.isNull("latitude")) null else json.getDouble("latitude"),
        if (!json.optBoolean("canManage") || json.isNull("longitude")) null else json.getDouble("longitude"), json.getInt("radiusMeters"),
        json.getString("status"), json.getString("startsAt"), json.getString("endsAt"),
        json.nullable("closedAt"), json.optInt("signedCount"), json.optInt("memberCount"),
        json.optBoolean("signedByMe"), json.nullable("myMethod"), json.nullable("mySignedAt"),
        json.nullable("myMakeupStatus"), json.optBoolean("canManage"),
        json.optJSONArray("records")?.takeIf { json.optBoolean("canManage") }?.objects()?.map { GroupCheckInRecord(
            it.getString("userId"), it.getString("displayName"), it.getString("method"),
            it.getString("signedAt"), if (it.isNull("distanceMeters")) null else it.getDouble("distanceMeters"),
        ) } ?: emptyList(),
        json.optJSONArray("makeupRequests")?.takeIf { json.optBoolean("canManage") }?.objects()?.map { GroupCheckInMakeupRequest(
            it.getString("id"), it.getString("requesterUserId"), it.getString("requesterDisplayName"),
            it.getString("reason"), it.getString("status"), it.nullable("decisionNote"),
            it.getString("createdAt"), it.nullable("decidedAt"),
        ) } ?: emptyList(),
    )

    private fun parseCollectionSubmission(json: JSONObject) = CollectionSubmission(
        json.getString("id"), json.getString("submitterUserId"), json.getString("submitterDisplayName"),
        json.getJSONObject("values").let { values -> values.keys().asSequence().associateWith(values::getString) },
        json.getString("submittedAt"), json.getString("updatedAt"),
    )

    private fun parseCollectionTask(json: JSONObject) = CollectionTask(
        json.getString("id"), json.getString("groupId"), json.getString("createdBy"),
        json.getString("createdByDisplayName"), json.getString("title"), json.optString("description"),
        json.getString("status"), json.getString("dueAt"), json.nullable("closedAt"),
        json.optInt("submittedCount"), json.optInt("memberCount"), json.optBoolean("canManage"),
        json.optJSONObject("mySubmission")?.let(::parseCollectionSubmission),
        json.getJSONArray("fields").objects().map { CollectionField(
            it.getString("id"), it.getString("fieldKey"), it.getString("label"), it.getString("fieldType"),
            it.optBoolean("required"), it.optInt("sortOrder"),
        ) },
        json.optJSONArray("submissions")?.takeIf { json.optBoolean("canManage") }?.objects()?.map(::parseCollectionSubmission) ?: emptyList(),
    )

    private fun parseFile(json: JSONObject) = SecureFile(json.getString("id"), json.getString("displayName"),
        json.getString("mediaType"), json.getLong("sizeBytes"), json.optBoolean("previewSupported"),
        json.optJSONArray("permissions")?.let { array -> (0 until array.length()).map(array::getString).toSet() } ?: emptySet(),
        json.optInt("currentVersion", 1), json.optString("locationCode"))

    private fun parseApprovalTask(json: JSONObject) = ApprovalTask(
        json.getString("id"), json.getString("instanceId"), json.getString("title"),
        json.getString("applicantName"), json.getString("stepName"), json.getString("mode"),
        json.getString("status"), json.getString("createdAt"),
    )

    private fun parseApprovalSummary(json: JSONObject) = ApprovalSummary(
        json.getString("id"), json.getString("title"), json.getString("definitionName"),
        json.getString("applicantName"), json.getString("status"), json.optInt("currentStep"),
        json.getString("submittedAt"),
    )

    private fun parseApprovalInstance(json: JSONObject): ApprovalInstance {
        val form = json.optJSONObject("formData") ?: JSONObject()
        val fields = form.keys().asSequence().sorted().map { key ->
            key to when (val value = form.opt(key)) {
                null, JSONObject.NULL -> "—"
                is JSONArray -> (0 until value.length()).joinToString("、") { value.opt(it).toString() }
                else -> value.toString()
            }
        }.toList()
        val traces = json.optJSONArray("traces")?.objects().orEmpty().map { trace ->
            ApprovalTrace(trace.getString("action"), trace.getString("actorName"), trace.nullable("opinion"),
                trace.getString("createdAt"))
        }
        val attachments = json.optJSONArray("attachments")?.objects().orEmpty().map { file ->
            ApprovalAttachment(
                file.getString("fileId"), file.getString("displayName"), file.getString("mediaType"),
                file.getLong("sizeBytes"), file.optBoolean("previewSupported"),
                file.optJSONArray("permissions")?.let { array ->
                    (0 until array.length()).map(array::getString).toSet()
                } ?: emptySet(),
            )
        }
        val tasks = json.optJSONArray("tasks")?.objects().orEmpty().map { task ->
            ApprovalTaskDetail(
                task.getString("id"), task.optInt("stepIndex"), task.getString("stepName"),
                task.getString("mode"), task.optInt("roundNo", 1), task.getString("assigneeName"),
                task.getString("status"), task.nullable("decision"), task.nullable("opinion"),
                task.getString("createdAt"), task.nullable("decidedAt"),
            )
        }
        return ApprovalInstance(
            json.getString("id"), json.getString("applicantUserId"), json.getString("title"),
            json.getString("definitionName"),
            json.getString("applicantName"), json.getString("status"), json.optInt("currentStep"),
            json.getString("submittedAt"), json.nullable("completedAt"), fields, traces, attachments, tasks,
        )
    }

    private fun parseAttendanceToday(json: JSONObject): AttendanceToday {
        val calendar = json.optJSONObject("calendarDay")
        val assignment = json.optJSONObject("assignment")
        val records = json.optJSONArray("records")?.objects().orEmpty().map { record ->
            AttendanceClockRecord(
                record.getString("id"), record.getString("clockType"), record.getString("method"),
                record.getString("clockedAt"),
            )
        }
        return AttendanceToday(
            date = json.getString("date"),
            calendarName = calendar?.nullable("name"),
            dayType = calendar?.nullable("dayType"),
            nonWorking = calendar?.optBoolean("nonWorking") ?: false,
            assignmentReason = json.nullable("assignmentReason"),
            groupName = assignment?.nullable("groupName"),
            shiftName = assignment?.nullable("shiftName"),
            startTime = assignment?.nullable("startTime"),
            endTime = assignment?.nullable("endTime"),
            records = records,
        )
    }

    private fun parseLeaveRequest(json: JSONObject) = LeaveRequestSummary(
        json.getString("id"), json.getString("leaveTypeName"), json.getString("startDate"),
        json.getString("endDate"), json.optInt("requestedMinutes"), json.optString("reason"),
        json.getString("status"), json.getString("appliedAt"), json.getString("approvalInstanceId"),
    )

    private fun parseCorrectionRequest(json: JSONObject) = AttendanceCorrectionRequest(
        json.getString("id"), json.getString("date"), json.getString("requestType"),
        json.getString("originalStatusCode"), json.getString("requestedStatusCode"), json.getString("reason"),
        json.getString("status"), json.getString("appliedAt"), json.getString("approvalInstanceId"),
    )

    private fun parseAnnouncement(json: JSONObject, groupName: String) = GroupAnnouncement(
        json.getString("id"), json.getString("groupId"), groupName, json.getString("content"),
        json.getString("publishedByDisplayName"), json.getString("publishedAt"),
        json.optInt("confirmedCount"), json.optBoolean("confirmedByMe"),
    )

    private fun apiException(status: Int, content: String): ApiException {
        val json = runCatching { JSONObject(content) }.getOrNull()
        return ApiException(status, json?.nullable("code"), json?.nullable("message") ?: "请求失败（$status）")
    }

    companion object {
        private fun defaultClient() = OkHttpClient.Builder()
            .followRedirects(false).followSslRedirects(false)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
    }
}

private fun JSONObject.nullable(name: String): String? = if (isNull(name)) null else optString(name).takeIf { it.isNotBlank() }
private fun JSONObject.optionalLong(name: String): Long? = if (!has(name) || isNull(name)) null else getLong(name)
private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map(::getJSONObject)
internal fun mapToJson(value: Map<String, Any?>): JSONObject = JSONObject().also { target ->
    value.forEach { (key, item) -> target.put(key, when (item) {
        is Map<*, *> -> mapToJson(item.entries.associate { it.key.toString() to it.value })
        is List<*> -> JSONArray(item)
        null -> JSONObject.NULL
        else -> item
    }) }
}
internal fun jsonObjectToMap(value: JSONObject): Map<String, Any?> = value.keys().asSequence().associateWith { key ->
    when (val item = value.get(key)) {
        is JSONObject -> jsonObjectToMap(item)
        is JSONArray -> (0 until item.length()).map { index ->
            when (val child = item.get(index)) {
                is JSONObject -> jsonObjectToMap(child)
                is JSONArray -> (0 until child.length()).map(child::get)
                JSONObject.NULL -> null
                else -> child
            }
        }
        JSONObject.NULL -> null
        else -> item
    }
}
