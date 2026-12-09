package com.haochat.mobile.network

import com.haochat.mobile.model.*
import com.haochat.mobile.security.DeviceIdentity
import com.haochat.mobile.security.SecureSessionStore
import com.haochat.mobile.security.SessionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit
import okhttp3.MultipartBody
import com.haochat.sync.SingleFlightRefresh
import com.haochat.sync.SessionLifecyclePolicy
import com.haochat.sync.StreamLimitExceededException
import com.haochat.sync.copyLimited
import java.io.OutputStream
import java.time.Year
import java.time.LocalDate

class HaoChatApi internal constructor(
    baseUrl: String,
    private val deviceId: String,
    private val deviceName: String,
    private val sessions: SessionStore,
    private val client: OkHttpClient,
) {
    private val root = baseUrl.trimEnd('/')
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val refreshGate = SingleFlightRefresh()

    constructor(baseUrl: String, device: DeviceIdentity, sessions: SecureSessionStore) : this(
        baseUrl = baseUrl,
        deviceId = device.id,
        deviceName = device.name,
        sessions = sessions,
        client = defaultClient(),
    )

    suspend fun login(tenant: String, username: String, password: String): Session {
        val body = JSONObject().put("tenantCode", tenant).put("username", username).put("password", password)
        return parseSession(execute("/api/v1/identity/login", "POST", body, authenticated = false))
            .also(sessions::save)
    }

    suspend fun identity(): AccountIdentity {
        val json = JSONObject(execute("/api/v1/identity/me"))
        return AccountIdentity(
            json.getString("id"), json.getString("tenantId"), json.getString("username"),
            json.getString("displayName"), json.getString("status"), json.getString("role"),
            json.getString("tenantCode"), json.getString("tenantName"),
            json.nullable("deviceName"), json.nullable("devicePlatform"),
        )
    }

    suspend fun createChallenge(tenant: String, username: String, password: String): DeviceChallenge {
        val body = JSONObject().put("tenantCode", tenant).put("username", username).put("password", password)
        val json = JSONObject(execute("/api/v1/identity/device-challenges", "POST", body, authenticated = false))
        return DeviceChallenge(json.getString("challengeId"), json.nullable("channelHint"),
            json.optBoolean("delivered"), json.nullable("reviewCode"))
    }

    suspend fun verifyChallenge(challengeId: String, code: String): Session {
        val body = JSONObject().put("code", code)
        return parseSession(execute("/api/v1/identity/device-challenges/$challengeId/verify", "POST", body,
            authenticated = false)).also(sessions::save)
    }

    suspend fun conversations(): List<Conversation> = JSONArray(execute("/api/v1/messaging/conversations"))
        .objects().map(::parseConversation)

    suspend fun openConversation(peerUserId: String): Conversation {
        val body = JSONObject().put("peerUserId", peerUserId)
        return parseConversation(JSONObject(execute("/api/v1/messaging/conversations", "POST", body)))
    }

    suspend fun groups(): List<GroupConversation> = JSONArray(execute("/api/v1/groups"))
        .objects().map { json ->
            GroupConversation(json.getString("id"), json.getString("name"), json.getString("role"),
                json.optInt("memberCount"), json.optLong("lastSequence"), json.optLong("unreadCount"),
                json.nullable("latestContent"), json.nullable("latestCreatedAt"), json.optBoolean("pinned"),
                json.optBoolean("muted"), json.optString("draft"), json.optString("description"),
                json.optBoolean("muteAll"), json.optString("memberListVisibility", "ALL_MEMBERS"))
        }

    suspend fun createGroup(name: String, memberIds: List<String>): GroupConversation {
        val body = JSONObject().put("name", name).put("memberIds", JSONArray(memberIds))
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
                json.nullable("managerUserId"))
        }
    }

    suspend fun departments(): List<OrganizationDepartment> =
        JSONArray(execute("/api/v1/organization/departments")).objects().map { json ->
            OrganizationDepartment(
                json.getString("id"), json.nullable("parentId"), json.getString("name"),
                json.optInt("sortOrder"), json.getString("status"),
            )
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
    ): ChatMessage {
        val body = JSONObject().put("clientMessageId", UUID.randomUUID().toString()).put("content", content)
            .put("important", important)
        replyToMessageId?.let { body.put("replyToMessageId", it) }
        return parseMessage(JSONObject(execute("/api/v1/messaging/conversations/$conversationId/messages", "POST", body)))
    }

    suspend fun sendGroupMessage(
        groupId: String,
        content: String,
        replyToMessageId: String? = null,
        important: Boolean = false,
        mentionedUserIds: List<String> = emptyList(),
        mentionAll: Boolean = false,
    ): ChatMessage {
        val body = JSONObject().put("clientMessageId", UUID.randomUUID().toString()).put("content", content)
            .put("mentionAll", mentionAll).put("mentionedUserIds", JSONArray(mentionedUserIds))
            .put("important", important)
        replyToMessageId?.let { body.put("replyToMessageId", it) }
        return parseMessage(JSONObject(execute("/api/v1/groups/$groupId/messages", "POST", body)), groupId)
    }

    suspend fun sendFileMessage(targetId: String, group: Boolean, fileId: String): ChatMessage {
        val body = JSONObject().put("clientMessageId", UUID.randomUUID().toString()).put("fileId", fileId)
        val path = if (group) "/api/v1/groups/$targetId/file-messages"
            else "/api/v1/messaging/conversations/$targetId/file-messages"
        return parseMessage(JSONObject(execute(path, "POST", body)), targetId)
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
    ): MessageForwardResult {
        val body = JSONObject()
            .put("sourceType", if (sourceGroup) "GROUP" else "DIRECT")
            .put("sourceConversationId", sourceId)
            .put("messageIds", JSONArray().put(messageId))
            .put("targetType", if (targetGroup) "GROUP" else "DIRECT")
            .put("targetConversationId", targetId)
            .put("clientMessageId", UUID.randomUUID().toString())
            .put("mode", "SINGLE")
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
    ): SecureFile = withContext(Dispatchers.IO) {
        val session = sessions.load() ?: throw ApiException(401, "SESSION_MISSING", "登录状态已失效")
        val multipart = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("file", name, bytes.toRequestBody(mediaType.toMediaType())).build()
        val request = Request.Builder().url("$root/api/v1/files")
            .header("Accept", "application/json").header("Authorization", "Bearer ${session.accessToken}")
            .header("X-HaoChat-Device-Id", deviceId).header("X-HaoChat-Device-Name", deviceName)
            .header("X-HaoChat-Device-Platform", "ANDROID").header("X-Request-Id", UUID.randomUUID().toString())
            .post(multipart).build()
        client.newCall(request).execute().use { response ->
            val content = response.body?.string().orEmpty()
            if (response.code == 401 && canRefresh) {
                refreshSession(session.accessToken)
                return@withContext uploadFile(name, mediaType, bytes, canRefresh = false)
            }
            if (!response.isSuccessful) throw apiException(response.code, content)
            parseFile(JSONObject(content))
        }
    }

    suspend fun fileMetadata(fileId: String): SecureFile = parseFile(JSONObject(execute("/api/v1/files/$fileId")))

    suspend fun writeFileContent(
        fileId: String,
        action: String,
        output: OutputStream,
        maximumBytes: Long,
        canRefresh: Boolean = true,
    ): FileTransfer = withContext(Dispatchers.IO) {
        require(action == "PREVIEW" || action == "DOWNLOAD") { "不支持的文件动作" }
        val ticketBody = JSONObject().put("action", action)
        val ticket = JSONObject(execute("/api/v1/files/$fileId/access-ticket", "POST", ticketBody)).getString("ticket")
        val session = sessions.load() ?: throw ApiException(401, "SESSION_MISSING", "登录状态已失效")
        val url = "$root/api/v1/files/$fileId/content?action=$action&ticket=${java.net.URLEncoder.encode(ticket, "UTF-8")}" // short-lived ticket, never access token.
        val request = Request.Builder().url(url).header("Authorization", "Bearer ${session.accessToken}")
            .header("X-HaoChat-Device-Id", deviceId).header("Cache-Control", "no-store").build()
        client.newCall(request).execute().use { response ->
            if (response.code == 401 && canRefresh) {
                refreshSession(session.accessToken)
                return@withContext writeFileContent(fileId, action, output, maximumBytes, canRefresh = false)
            }
            if (!response.isSuccessful) throw ApiException(response.code, null, "文件访问被拒绝（${response.code}）")
            val body = response.body ?: throw ApiException(502, "EMPTY_FILE_RESPONSE", "服务端未返回文件内容")
            if (body.contentLength() > maximumBytes) {
                throw ApiException(413, "FILE_TOO_LARGE", "文件超过本机允许的大小")
            }
            val rawName = response.header("Content-Disposition")?.substringAfter("filename*=UTF-8''", "")
                ?.substringBefore(';')?.takeIf(String::isNotBlank)
            val transferred = try {
                copyLimited(body.byteStream(), output, maximumBytes)
            } catch (_: StreamLimitExceededException) {
                throw ApiException(413, "FILE_TOO_LARGE", "文件超过本机允许的大小")
            }
            output.flush()
            FileTransfer(
                rawName?.let { java.net.URLDecoder.decode(it, "UTF-8") } ?: "haochat-file",
                response.header("Content-Type") ?: "application/octet-stream",
                transferred,
            )
        }
    }

    suspend fun notifications(unreadOnly: Boolean = false): List<AppNotification> =
        JSONArray(execute("/api/v1/notifications?unreadOnly=$unreadOnly&limit=100")).objects().map { json ->
            AppNotification(json.getString("id"), json.getString("type"), json.nullable("actorDisplayName"),
                json.getString("resourceType"), json.getString("resourceId"),
                json.nullable("bodyPreview"), json.nullable("readAt"), json.getString("createdAt"))
        }

    suspend fun markAllNotificationsRead() { execute("/api/v1/notifications/read-all", "POST", JSONObject()) }

    suspend fun markNotificationRead(notificationId: String) {
        execute("/api/v1/notifications/$notificationId/read", "POST", JSONObject())
    }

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
    ): SecureFile = withContext(Dispatchers.IO) {
        val session = sessions.load() ?: throw ApiException(401, "SESSION_MISSING", "登录状态已失效")
        val multipart = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("file", name, bytes.toRequestBody(mediaType.toMediaType())).build()
        val request = Request.Builder().url("$root/api/v1/files/$fileId/versions")
            .header("Accept", "application/json").header("Authorization", "Bearer ${session.accessToken}")
            .header("X-HaoChat-Device-Id", deviceId).header("X-HaoChat-Device-Name", deviceName)
            .header("X-HaoChat-Device-Platform", "ANDROID").header("X-Request-Id", UUID.randomUUID().toString())
            .post(multipart).build()
        client.newCall(request).execute().use { response ->
            val content = response.body?.string().orEmpty()
            if (response.code == 401 && canRefresh) {
                refreshSession(session.accessToken)
                return@withContext uploadFileVersion(fileId, name, mediaType, bytes, canRefresh = false)
            }
            if (!response.isSuccessful) throw apiException(response.code, content)
            parseFile(JSONObject(content))
        }
    }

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

    suspend fun searchDirectMessages(query: String): List<MessageDiscoveryItem> =
        JSONArray(execute("/api/v1/messaging/search?query=${java.net.URLEncoder.encode(query, "UTF-8")}&limit=50"))
            .objects().map { json ->
                MessageDiscoveryItem(
                    json.getString("messageId"), json.getString("conversationId"), false,
                    json.getString("senderUserId"), json.optString("content"), "TEXT", null, false,
                    json.getString("createdAt"),
                )
            }

    suspend fun searchGroupMessages(query: String): List<MessageDiscoveryItem> =
        JSONArray(execute("/api/v1/groups/search/messages?query=${java.net.URLEncoder.encode(query, "UTF-8")}&limit=50"))
            .objects().map { json ->
                MessageDiscoveryItem(
                    json.getString("messageId"), json.getString("groupId"), true,
                    json.getString("senderUserId"), json.optString("content"), "TEXT", null, false,
                    json.getString("createdAt"),
                )
            }

    suspend fun directFavorites(): List<MessageDiscoveryItem> =
        JSONArray(execute("/api/v1/messaging/favorites?limit=100")).objects().map { json ->
            MessageDiscoveryItem(
                json.getString("messageId"), json.getString("conversationId"), false,
                json.getString("senderUserId"), json.optString("content"), json.getString("messageType"),
                json.nullable("fileId"), json.optBoolean("recalled"), json.getString("favoritedAt"),
            )
        }

    suspend fun groupFavorites(): List<MessageDiscoveryItem> =
        JSONArray(execute("/api/v1/groups/favorites?limit=100")).objects().map { json ->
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
        runCatching { execute("/api/v1/identity/logout", "POST", JSONObject()) }
        sessions.clear()
    }

    private suspend fun execute(
        path: String,
        method: String = "GET",
        body: JSONObject? = null,
        authenticated: Boolean = true,
        canRefresh: Boolean = true,
    ): String = withContext(Dispatchers.IO) {
        val accessToken = if (authenticated) sessions.load()?.accessToken else null
        val request = request(path, method, body, accessToken)
        client.newCall(request).execute().use { response ->
            val content = response.body?.string().orEmpty()
            if (response.code == 401 && authenticated && canRefresh) {
                refreshSession(accessToken)
                return@withContext execute(path, method, body, authenticated, canRefresh = false)
            }
            if (!response.isSuccessful) throw apiException(response.code, content)
            content
        }
    }

    private suspend fun refreshSession(rejectedAccessToken: String?) = refreshGate.run(
        rejectedAccessToken = rejectedAccessToken,
        currentAccessToken = { sessions.load()?.accessToken },
    ) {
        val old = sessions.load() ?: throw ApiException(401, "SESSION_MISSING", "登录状态已失效")
        val body = JSONObject().put("refreshToken", old.refreshToken)
        try {
            parseSession(execute("/api/v1/identity/refresh", "POST", body, authenticated = false, canRefresh = false))
                .also(sessions::save)
        } catch (failure: Exception) {
            val status = (failure as? ApiException)?.status
            if (SessionLifecyclePolicy.shouldClearSessionAfterRefreshFailure(status)) sessions.clear()
            throw failure
        }
    }

    private fun request(path: String, method: String, body: JSONObject?, accessToken: String?): Request {
        val builder = Request.Builder().url(root + path)
            .header("Accept", "application/json")
            .header("X-HaoChat-Device-Id", deviceId)
            .header("X-HaoChat-Device-Name", deviceName)
            .header("X-HaoChat-Device-Platform", "ANDROID")
            .header("X-Request-Id", UUID.randomUUID().toString())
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

    private fun parseConversation(json: JSONObject) = Conversation(
        json.getString("id"), json.getString("peerUserId"), json.getString("peerDisplayName"),
        json.optLong("lastSequence"), json.optLong("unreadCount"), json.nullable("latestContent"),
        json.nullable("latestCreatedAt"), json.optBoolean("pinned"), json.optBoolean("muted"), json.optString("draft"),
    )

    private fun parseGroup(json: JSONObject) = GroupConversation(
        json.getString("id"), json.getString("name"), json.getString("role"), json.optInt("memberCount"),
        json.optLong("lastSequence"), json.optLong("unreadCount"), json.nullable("latestContent"),
        json.nullable("latestCreatedAt"), json.optBoolean("pinned"), json.optBoolean("muted"),
        json.optString("draft"), json.optString("description"), json.optBoolean("muteAll"),
        json.optString("memberListVisibility", "ALL_MEMBERS"),
    )

    private fun parseMessage(json: JSONObject, fallbackConversationId: String? = null) = ChatMessage(json.getString("id"),
        json.nullable("conversationId") ?: json.nullable("groupId") ?: fallbackConversationId.orEmpty(),
        json.getString("senderUserId"), json.getLong("sequence"), json.optString("content"),
        json.getString("messageType"), json.getString("createdAt"), json.nullable("recalledAt"),
        json.nullable("fileId"), json.nullable("senderDisplayName"), json.nullable("replyToMessageId"),
        json.optBoolean("important"), json.nullable("editedAt"),
        json.optJSONArray("mentionedUserIds")?.let { array ->
            (0 until array.length()).map(array::getString)
        } ?: emptyList(), json.optBoolean("mentionAll"))

    private fun parseConfirmation(json: JSONObject) = MessageConfirmation(
        json.getString("messageId"), json.optInt("confirmedCount"), json.optInt("requiredCount"),
        json.optBoolean("confirmedByMe"),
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
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
    }
}

private fun JSONObject.nullable(name: String): String? = if (isNull(name)) null else optString(name).takeIf { it.isNotBlank() }
private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map(::getJSONObject)
