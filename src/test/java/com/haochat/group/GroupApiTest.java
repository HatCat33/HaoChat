package com.haochat.group;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "management.health.redis.enabled=false")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GroupApiTest {
    @Test
    void administratorTemplateAppliesSnapshotAndMemberCannotManageTemplates() throws Exception {
        Accounts accounts = accounts("api-group-template");
        String templateBody = """
                {"name":"项目协作模板","groupType":"PROJECT","description":"项目资料集中协作",
                 "muteAll":true,"memberListVisibility":"MANAGERS_ONLY","active":true}
                """;
        mockMvc.perform(put("/api/v1/groups/templates/project-default")
                        .header("Authorization", bearer(accounts.memberToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(templateBody))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/v1/groups/templates/project-default")
                        .header("Authorization", bearer(accounts.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(templateBody))
                .andExpect(status().isOk()).andExpect(jsonPath("$.groupType").value("PROJECT"));
        String create = json(Map.of(
                "name", "北区项目群", "memberIds", java.util.List.of(accounts.memberId()),
                "groupType", "STANDARD", "templateKey", "project-default"));
        mockMvc.perform(post("/api/v1/groups").header("Authorization", bearer(accounts.adminToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(create))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.groupType").value("PROJECT"))
                .andExpect(jsonPath("$.templateKey").value("project-default"))
                .andExpect(jsonPath("$.description").value("项目资料集中协作"))
                .andExpect(jsonPath("$.muteAll").value(true))
                .andExpect(jsonPath("$.memberListVisibility").value("MANAGERS_ONLY"));
        mockMvc.perform(put("/api/v1/groups/templates/project-default")
                        .header("Authorization", bearer(accounts.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(templateBody.replace("项目资料集中协作", "新模板说明").replace("true", "false")))
                .andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT description FROM group_chats WHERE name = '北区项目群'", String.class))
                .isEqualTo("项目资料集中协作");
        assertThat(jdbc.queryForObject("SELECT mute_all FROM group_chats WHERE name = '北区项目群'", Boolean.class))
                .isTrue();
    }


    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.7-alpine");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbc;

    @LocalServerPort
    private int port;

    @BeforeEach
    void cleanDatabase() {
        jdbc.execute("DELETE FROM group_collection_submissions");
        jdbc.execute("DELETE FROM group_collection_fields");
        jdbc.execute("DELETE FROM group_collection_tasks");
        jdbc.execute("DELETE FROM group_check_in_records");
        jdbc.execute("DELETE FROM group_check_in_makeup_requests");
        jdbc.execute("DELETE FROM group_check_ins");
        jdbc.execute("DELETE FROM group_poll_votes");
        jdbc.execute("DELETE FROM group_poll_options");
        jdbc.execute("DELETE FROM group_polls");
        jdbc.execute("DELETE FROM message_retention_runs");
        jdbc.execute("DELETE FROM tenant_message_policies");
        jdbc.execute("DELETE FROM important_message_confirmations");
        jdbc.execute("DELETE FROM message_favorites");
        jdbc.execute("DELETE FROM message_edit_history");
        jdbc.execute("DELETE FROM in_app_notifications");
        jdbc.execute("DELETE FROM group_messages");
        jdbc.execute("DELETE FROM group_members");
        jdbc.execute("DELETE FROM group_chats");
        jdbc.execute("DELETE FROM realtime_connection_tickets");
        jdbc.execute("DELETE FROM direct_messages");
        jdbc.execute("DELETE FROM direct_conversation_members");
        jdbc.execute("DELETE FROM direct_conversations");
        jdbc.execute("DELETE FROM organization_role_assignments");
        jdbc.execute("DELETE FROM organization_role_permissions");
        jdbc.execute("DELETE FROM organization_roles");
        jdbc.execute("DELETE FROM department_memberships");
        jdbc.execute("DELETE FROM positions");
        jdbc.execute("DELETE FROM departments");
        jdbc.execute("DELETE FROM audit_events");
        jdbc.execute("DELETE FROM auth_sessions");
        jdbc.execute("DELETE FROM identity_verification_challenges");
        jdbc.execute("DELETE FROM invitations");
        jdbc.execute("DELETE FROM users");
        jdbc.execute("DELETE FROM login_attempts");
        jdbc.execute("DELETE FROM tenants");
    }

    @Test
    void groupCollectionRestrictsSubmissionVisibilityAndManagerExport() throws Exception {
        Accounts accounts = accounts("group-collection-api");
        String groupId = createGroup(accounts);
        String createBody = json(Map.of(
                "title", "项目资料收集", "description", "请填写项目资料字段",
                "dueAt", Instant.now().plusSeconds(3600).toString(),
                "fields", List.of(
                        Map.of("fieldKey", "project_name", "label", "项目名称", "fieldType", "TEXT",
                                "required", true),
                        Map.of("fieldKey", "headcount", "label", "人数", "fieldType", "NUMBER",
                                "required", false))));
        mockMvc.perform(post("/api/v1/groups/{id}/collection-tasks", groupId)
                        .header("Authorization", bearer(accounts.memberToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(createBody)).andExpect(status().isForbidden());
        String created = mockMvc.perform(post("/api/v1/groups/{id}/collection-tasks", groupId)
                        .header("Authorization", bearer(accounts.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(createBody)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.submittedCount").value(0)).andReturn().getResponse().getContentAsString();
        String taskId = objectMapper.readTree(created).get("id").asText();
        mockMvc.perform(put("/api/v1/groups/{groupId}/collection-tasks/{taskId}/submission", groupId, taskId)
                        .header("Authorization", bearer(accounts.outsiderToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"values\":{\"project_name\":\"越权提交\"}}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(put("/api/v1/groups/{groupId}/collection-tasks/{taskId}/submission", groupId, taskId)
                        .header("Authorization", bearer(accounts.memberToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"values\":{\"project_name\":\"华东项目\",\"headcount\":\"12\"}}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.mySubmission.values.project_name").value("华东项目"))
                .andExpect(jsonPath("$.submissions.length()").value(0));
        mockMvc.perform(get("/api/v1/groups/{groupId}/collection-tasks", groupId)
                        .header("Authorization", bearer(accounts.ownerToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].submissions.length()").value(1));
        mockMvc.perform(get("/api/v1/groups/{groupId}/collection-tasks/{taskId}/export", groupId, taskId)
                        .header("Authorization", bearer(accounts.memberToken())))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/groups/{groupId}/collection-tasks/{taskId}/export", groupId, taskId)
                        .header("Authorization", bearer(accounts.ownerToken())))
                .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("华东项目")));
        mockMvc.perform(get("/api/v1/groups/{groupId}/collection-tasks", groupId)
                        .header("Authorization", bearer(accounts.outsiderToken())))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/groups/{groupId}/collection-tasks/{taskId}/close", groupId, taskId)
                        .header("Authorization", bearer(accounts.memberToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmation\":\"CLOSE_GROUP_COLLECTION\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/groups/{groupId}/collection-tasks/{taskId}/close", groupId, taskId)
                        .header("Authorization", bearer(accounts.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmation\":\"CLOSE_GROUP_COLLECTION\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CLOSED"));
        mockMvc.perform(put("/api/v1/groups/{groupId}/collection-tasks/{taskId}/submission", groupId, taskId)
                        .header("Authorization", bearer(accounts.memberToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"values\":{\"project_name\":\"关闭后提交\"}}"))
                .andExpect(status().isConflict());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE event_type LIKE 'GROUP_COLLECTION_%'",
                Integer.class)).isGreaterThanOrEqualTo(3);
    }

    @Test
    void groupPollEnforcesManagerMembershipAndChoiceRules() throws Exception {
        Accounts accounts = accounts("group-poll-api");
        String groupId = createGroup(accounts);
        String createBody = json(Map.of(
                "title", "发布日期", "description", "选择发布日期", "pollType", "SINGLE", "maxChoices", 1,
                "anonymous", true, "closesAt", java.time.Instant.now().plusSeconds(3600).toString(),
                "options", List.of("周一", "周二")));
        mockMvc.perform(post("/api/v1/groups/{id}/polls", groupId)
                        .header("Authorization", bearer(accounts.memberToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isForbidden());
        String created = mockMvc.perform(post("/api/v1/groups/{id}/polls", groupId)
                        .header("Authorization", bearer(accounts.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.resultVisibility").value("ALWAYS"))
                .andExpect(jsonPath("$.resultsVisible").value(true))
                .andReturn().getResponse().getContentAsString();
        JsonNode poll = objectMapper.readTree(created);
        String pollId = poll.get("id").asText();
        String firstOption = poll.get("options").get(0).get("id").asText();
        String secondOption = poll.get("options").get(1).get("id").asText();
        mockMvc.perform(put("/api/v1/groups/{groupId}/polls/{pollId}/vote", groupId, pollId)
                        .header("Authorization", bearer(accounts.memberToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("optionIds", List.of(firstOption, secondOption)))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/v1/groups/{groupId}/polls/{pollId}/vote", groupId, pollId)
                        .header("Authorization", bearer(accounts.memberToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("optionIds", List.of(firstOption)))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.participantCount").value(1))
                .andExpect(jsonPath("$.options[0].selectedByMe").value(true));
        mockMvc.perform(post("/api/v1/groups/{groupId}/polls/{pollId}/close", groupId, pollId)
                        .header("Authorization", bearer(accounts.memberToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmation\":\"CLOSE_GROUP_POLL\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/groups/{id}/polls", groupId)
                        .header("Authorization", bearer(accounts.outsiderToken())))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/groups/{groupId}/polls/{pollId}/close", groupId, pollId)
                        .header("Authorization", bearer(accounts.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmation\":\"CLOSE_GROUP_POLL\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CLOSED"));
        mockMvc.perform(put("/api/v1/groups/{groupId}/polls/{pollId}/vote", groupId, pollId)
                        .header("Authorization", bearer(accounts.memberToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("optionIds", List.of(secondOption)))))
                .andExpect(status().isConflict());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE event_type LIKE 'GROUP_POLL_%'",
                Integer.class)).isGreaterThanOrEqualTo(3);
    }

    @Test
    void groupCollaborationRejectsNullCollectionElementsAsValidationErrors() throws Exception {
        Accounts accounts = accounts("group-null-elements");
        String groupId = createGroup(accounts);
        mockMvc.perform(post("/api/v1/groups/{id}/polls", groupId)
                        .header("Authorization", bearer(accounts.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"空选项","description":"校验空选项","pollType":"SINGLE",
                                 "maxChoices":1,"anonymous":false,"closesAt":"2099-01-01T00:00:00Z",
                                 "options":["有效选项",null]}
                                """))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REQUEST_VALIDATION_FAILED"));
        mockMvc.perform(post("/api/v1/groups/{id}/collection-tasks", groupId)
                        .header("Authorization", bearer(accounts.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"空字段","description":"校验空字段", "dueAt":"2099-01-01T00:00:00Z",
                                 "fields":[null]}
                                """))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REQUEST_VALIDATION_FAILED"));

        mockMvc.perform(put("/api/v1/groups/{groupId}/collection-tasks/{taskId}/submission",
                        groupId, UUID.randomUUID())
                        .header("Authorization", bearer(accounts.memberToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"values\":{\"project_code\":null}}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REQUEST_VALIDATION_FAILED"));

        mockMvc.perform(put("/api/v1/groups/{groupId}/collection-tasks/{taskId}/submission",
                        groupId, UUID.randomUUID())
                        .header("Authorization", bearer(accounts.memberToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"values\":{}}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REQUEST_VALIDATION_FAILED"));
    }

    @Test
    void groupCheckInEnforcesLocationPurposeMinimumVisibilityAndMakeupApproval() throws Exception {
        Accounts accounts = accounts("group-check-in-api");
        String groupId = createGroup(accounts);
        mockMvc.perform(post("/api/v1/groups/{id}/members", groupId)
                        .header("Authorization", bearer(accounts.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("userIds", List.of(accounts.adminId())))))
                .andExpect(status().isOk());
        Instant startsAt = Instant.now().minusSeconds(30);
        Instant endsAt = Instant.now().plusSeconds(3600);
        String createBody = json(Map.of(
                "title", "项目现场签到", "purposeNotice", "仅用于核验本次群签到是否在项目现场范围内",
                "latitude", 31.2304, "longitude", 121.4737, "radiusMeters", 200,
                "startsAt", startsAt.toString(), "endsAt", endsAt.toString()));
        mockMvc.perform(post("/api/v1/groups/{id}/check-ins", groupId)
                        .header("Authorization", bearer(accounts.memberToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isForbidden());
        String created = mockMvc.perform(post("/api/v1/groups/{id}/check-ins", groupId)
                        .header("Authorization", bearer(accounts.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.purposeNotice").value("仅用于核验本次群签到是否在项目现场范围内"))
                .andReturn().getResponse().getContentAsString();
        String checkInId = objectMapper.readTree(created).get("id").asText();
        mockMvc.perform(post("/api/v1/groups/{groupId}/check-ins/{checkInId}/submit", groupId, checkInId)
                        .header("Authorization", bearer(accounts.memberToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("latitude", 31.2305, "longitude", 121.4738, "accuracyMeters", 15,
                                "purposeAcknowledged", false))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/groups/{groupId}/check-ins/{checkInId}/submit", groupId, checkInId)
                        .header("Authorization", bearer(accounts.memberToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("latitude", 31.2305, "longitude", 121.4738, "accuracyMeters", 15,
                                "purposeAcknowledged", true))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.signedByMe").value(true))
                .andExpect(jsonPath("$.records.length()").value(0));
        mockMvc.perform(get("/api/v1/groups/{groupId}/check-ins", groupId)
                        .header("Authorization", bearer(accounts.ownerToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].records.length()").value(1));
        mockMvc.perform(get("/api/v1/groups/{groupId}/check-ins", groupId)
                        .header("Authorization", bearer(accounts.outsiderToken())))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/groups/{groupId}/check-ins/{checkInId}/close", groupId, checkInId)
                        .header("Authorization", bearer(accounts.memberToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmation\":\"CLOSE_GROUP_CHECK_IN\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/groups/{groupId}/check-ins/{checkInId}/close", groupId, checkInId)
                        .header("Authorization", bearer(accounts.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmation\":\"CLOSE_GROUP_CHECK_IN\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CLOSED"));
        mockMvc.perform(post("/api/v1/groups/{groupId}/check-ins/{checkInId}/makeup-requests", groupId, checkInId)
                        .header("Authorization", bearer(accounts.adminToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"提前关闭但原结束时间未到\"}"))
                .andExpect(status().isConflict());
        jdbc.update("""
                UPDATE group_check_ins SET starts_at = CURRENT_TIMESTAMP - INTERVAL '2 minutes',
                    ends_at = CURRENT_TIMESTAMP - INTERVAL '1 minute' WHERE id = ?::uuid
                """, checkInId);
        String makeup = mockMvc.perform(post("/api/v1/groups/{groupId}/check-ins/{checkInId}/makeup-requests",
                        groupId, checkInId).header("Authorization", bearer(accounts.adminToken()))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"定位服务异常\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(objectMapper.readTree(makeup).get("myMakeupStatus").asText()).isEqualTo("PENDING");
        String makeupRequestId = jdbc.queryForObject("""
                SELECT id::text FROM group_check_in_makeup_requests
                WHERE check_in_id = ?::uuid AND requester_user_id = ?::uuid
                """, String.class, checkInId, accounts.adminId().toString());
        mockMvc.perform(post("/api/v1/groups/{groupId}/check-ins/{checkInId}/makeup-requests/{requestId}/decision",
                        groupId, checkInId, makeupRequestId).header("Authorization", bearer(accounts.memberToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approve\":true,\"decisionNote\":\"普通成员越权\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/groups/{groupId}/check-ins/{checkInId}/makeup-requests/{requestId}/decision",
                        groupId, checkInId, makeupRequestId).header("Authorization", bearer(accounts.ownerToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approve\":true,\"decisionNote\":\"现场负责人已确认\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.signedCount").value(2));
        mockMvc.perform(post("/api/v1/groups/{groupId}/check-ins/{checkInId}/makeup-requests/{requestId}/decision",
                        groupId, checkInId, makeupRequestId).header("Authorization", bearer(accounts.ownerToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approve\":false,\"decisionNote\":\"不能重复处置\"}"))
                .andExpect(status().isConflict());
        mockMvc.perform(get("/api/v1/groups/{groupId}/check-ins", groupId)
                        .header("Authorization", bearer(accounts.adminToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].myMethod").value("MAKEUP"))
                .andExpect(jsonPath("$[0].myMakeupStatus").value("APPROVED"))
                .andExpect(jsonPath("$[0].records.length()").value(0))
                .andExpect(jsonPath("$[0].makeupRequests.length()").value(0))
                .andExpect(jsonPath("$[0].latitude").doesNotExist());
        mockMvc.perform(get("/api/v1/groups/{groupId}/check-ins/{checkInId}/export", groupId, checkInId)
                        .header("Authorization", bearer(accounts.memberToken())))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/groups/{groupId}/check-ins/{checkInId}/export", groupId, checkInId)
                        .header("Authorization", bearer(accounts.ownerToken())))
                .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("成员")));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE event_type LIKE 'GROUP_CHECK_IN_%'",
                Integer.class)).isGreaterThanOrEqualTo(5);
    }

    @Test
    void restApiSupportsGroupLifecycleRolesReliableMessagesAndRead() throws Exception {
        Accounts accounts = accounts("group-api-flow");
        String group = mockMvc.perform(post("/api/v1/groups")
                        .header("Authorization", bearer(accounts.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", "交付项目群", "memberIds", List.of(accounts.adminId(),
                                accounts.memberId())))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.role").value("OWNER"))
                .andExpect(jsonPath("$.memberCount").value(3)).andReturn().getResponse().getContentAsString();
        String groupId = objectMapper.readTree(group).get("id").asText();

        mockMvc.perform(put("/api/v1/groups/{id}/members/{userId}/role", groupId, accounts.adminId())
                        .header("Authorization", bearer(accounts.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"ADMIN\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.role").value("ADMIN"));
        mockMvc.perform(post("/api/v1/groups/{id}/members", groupId)
                        .header("Authorization", bearer(accounts.adminToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("userIds", List.of(accounts.outsiderId())))))
                .andExpect(status().isOk()).andExpect(jsonPath("$[3].userId").value(accounts.outsiderId().toString()));

        UUID clientMessageId = UUID.randomUUID();
        String body = json(Map.of("clientMessageId", clientMessageId, "content", "群内可靠消息"));
        String first = mockMvc.perform(post("/api/v1/groups/{id}/messages", groupId)
                        .header("Authorization", bearer(accounts.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(body)).andExpect(status().isCreated()).andExpect(jsonPath("$.sequence").value(1))
                .andReturn().getResponse().getContentAsString();
        String duplicate = mockMvc.perform(post("/api/v1/groups/{id}/messages", groupId)
                        .header("Authorization", bearer(accounts.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(body)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        assertThat(objectMapper.readTree(duplicate).get("id").asText())
                .isEqualTo(objectMapper.readTree(first).get("id").asText());
        mockMvc.perform(get("/api/v1/groups").header("Authorization", bearer(accounts.memberToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].unreadCount").value(1));
        mockMvc.perform(post("/api/v1/groups/{id}/read", groupId)
                        .header("Authorization", bearer(accounts.memberToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sequence\":1}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.sequence").value(1));

        mockMvc.perform(delete("/api/v1/groups/{id}/members/{userId}", groupId, accounts.outsiderId())
                        .header("Authorization", bearer(accounts.adminToken())))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/groups/{id}/messages", groupId)
                        .header("Authorization", bearer(accounts.outsiderToken())))
                .andExpect(status().isNotFound());
    }

    @Test
    void apiRejectsUnauthenticatedInvalidAndUnauthorizedOperations() throws Exception {
        Accounts accounts = accounts("group-api-security");
        String groupId = createGroup(accounts);

        mockMvc.perform(get("/api/v1/groups")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/groups/{id}/members", groupId)
                        .header("Authorization", bearer(accounts.memberToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("userIds", List.of(accounts.outsiderId())))))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/groups/{id}/messages", groupId)
                        .header("Authorization", bearer(accounts.memberToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("clientMessageId", UUID.randomUUID(), "content", " "))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REQUEST_VALIDATION_FAILED"));
        mockMvc.perform(post("/api/v1/groups/{id}/dissolve", groupId)
                        .header("Authorization", bearer(accounts.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmation\":\"wrong\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void controlledImportantMessageRequiresManagerReasonAndHidesPendingMemberDetails() throws Exception {
        Accounts accounts = accounts("group-important-boundary");
        String groupId = createGroup(accounts);
        mockMvc.perform(post("/api/v1/groups/{id}/messages", groupId)
                        .header("Authorization", bearer(accounts.memberToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("clientMessageId", UUID.randomUUID(), "content", "成员发送的重要消息",
                                "important", true))))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/groups/{id}/messages", groupId)
                        .header("Authorization", bearer(accounts.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("clientMessageId", UUID.randomUUID(), "content", "缺少原因",
                                "important", true))))
                .andExpect(status().isBadRequest());
        String sent = mockMvc.perform(post("/api/v1/groups/{id}/messages", groupId)
                        .header("Authorization", bearer(accounts.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("clientMessageId", UUID.randomUUID(), "content", "紧急制度确认",
                                "important", true, "deliveryReason", "合规制度紧急确认"))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String messageId = objectMapper.readTree(sent).get("id").asText();

        mockMvc.perform(post("/api/v1/groups/{groupId}/messages/{messageId}/confirm", groupId, messageId)
                        .header("Authorization", bearer(accounts.ownerToken())))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/groups/{groupId}/messages/{messageId}/confirmations", groupId, messageId)
                        .header("Authorization", bearer(accounts.memberToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.confirmedCount").value(0))
                .andExpect(jsonPath("$.requiredCount").value(1))
                .andExpect(jsonPath("$.confirmedByMe").value(false))
                .andExpect(jsonPath("$.pendingUserIds.length()").value(0));
        mockMvc.perform(get("/api/v1/groups/{groupId}/messages/{messageId}/confirmations", groupId, messageId)
                        .header("Authorization", bearer(accounts.ownerToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.pendingUserIds.length()").value(1));
        mockMvc.perform(post("/api/v1/groups/{groupId}/messages/{messageId}/confirm", groupId, messageId)
                        .header("Authorization", bearer(accounts.memberToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.confirmedByMe").value(true));

        jdbc.update("UPDATE users SET role = 'TENANT_ADMIN' WHERE id = ?", accounts.memberId());
        String tenantAdminToken = login("group-important-boundary", "member", "strong-password-3");
        String tenantAdminSent = mockMvc.perform(post("/api/v1/groups/{id}/messages", groupId)
                        .header("Authorization", bearer(tenantAdminToken)).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("clientMessageId", UUID.randomUUID(), "content", "企业管理员紧急通知",
                                "important", true, "deliveryReason", "企业级事故处置"))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String tenantAdminMessageId = objectMapper.readTree(tenantAdminSent).get("id").asText();
        mockMvc.perform(get("/api/v1/groups/{groupId}/messages/{messageId}/confirmations", groupId,
                        tenantAdminMessageId).header("Authorization", bearer(tenantAdminToken)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.pendingUserIds.length()").value(1));
        for (int index = 0; index < 2; index++) {
            mockMvc.perform(post("/api/v1/groups/{id}/messages", groupId)
                            .header("Authorization", bearer(accounts.ownerToken()))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("clientMessageId", UUID.randomUUID(), "content", "补充通知" + index,
                                    "important", true, "deliveryReason", "同一事故补充说明"))))
                    .andExpect(status().isCreated());
        }
        mockMvc.perform(post("/api/v1/groups/{id}/messages", groupId)
                        .header("Authorization", bearer(accounts.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("clientMessageId", UUID.randomUUID(), "content", "超限通知",
                                "important", true, "deliveryReason", "同一事故继续补充"))))
                .andExpect(status().isTooManyRequests());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE event_type = "
                + "'GROUP_CONTROLLED_IMPORTANT_SENT'", Integer.class)).isEqualTo(4);
    }

    @Test
    void collaborationResourcesRemainInvisibleAcrossTenants() throws Exception {
        Accounts first = accounts("group-cross-tenant-a");
        Accounts second = accounts("group-cross-tenant-b");
        String groupId = createGroup(first);

        mockMvc.perform(get("/api/v1/groups/{id}/polls", groupId)
                        .header("Authorization", bearer(second.ownerToken())))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/groups/{id}/check-ins", groupId)
                        .header("Authorization", bearer(second.ownerToken())))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/groups/{id}/collection-tasks", groupId)
                        .header("Authorization", bearer(second.ownerToken())))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/groups/{id}/messages", groupId)
                        .header("Authorization", bearer(second.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("clientMessageId", UUID.randomUUID(), "content", "跨租户受控通知",
                                "important", true, "deliveryReason", "跨租户伪造发送"))))
                .andExpect(status().isNotFound());
    }

    @Test
    void websocketDeliversGroupMessageAndChatPageContainsGroupFlow() throws Exception {
        Accounts accounts = accounts("group-api-realtime");
        String groupId = createGroup(accounts);
        String ticketResponse = mockMvc.perform(post("/api/v1/messaging/realtime-ticket")
                        .header("Authorization", bearer(accounts.memberToken())))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String ticket = objectMapper.readTree(ticketResponse).get("ticket").asText();
        ArrayBlockingQueue<String> events = new ArrayBlockingQueue<>(4);
        StandardWebSocketClient client = new StandardWebSocketClient();
        WebSocketSession session = client.execute(new TextWebSocketHandler() {
            @Override
            protected void handleTextMessage(WebSocketSession session, TextMessage message) {
                events.offer(message.getPayload());
            }
        }, new WebSocketHttpHeaders(), URI.create("ws://127.0.0.1:" + port + "/ws/chat?ticket=" + ticket))
                .get(10, TimeUnit.SECONDS);

        String sent = mockMvc.perform(post("/api/v1/groups/{id}/messages", groupId)
                        .header("Authorization", bearer(accounts.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("clientMessageId", UUID.randomUUID(), "content", "群实时消息"))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String messageId = objectMapper.readTree(sent).get("id").asText();
        JsonNode event = objectMapper.readTree(events.poll(10, TimeUnit.SECONDS));
        assertThat(event.get("type").asText()).isEqualTo("group.message.created");
        assertThat(event.get("payload").get("content").asText()).isEqualTo("群实时消息");
        mockMvc.perform(patch("/api/v1/groups/{id}/messages/{messageId}", groupId, messageId)
                        .header("Authorization", bearer(accounts.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"群实时编辑\"}"))
                .andExpect(status().isOk());
        event = objectMapper.readTree(events.poll(10, TimeUnit.SECONDS));
        assertThat(event.get("type").asText()).isEqualTo("group.message.updated");
        mockMvc.perform(post("/api/v1/groups/{id}/messages/{messageId}/recall", groupId, messageId)
                        .header("Authorization", bearer(accounts.ownerToken())))
                .andExpect(status().isOk());
        event = objectMapper.readTree(events.poll(10, TimeUnit.SECONDS));
        assertThat(event.get("type").asText()).isEqualTo("group.message.recalled");
        session.close(CloseStatus.NORMAL);

        String page = mockMvc.perform(get("/chat/index.html")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(page).contains("创建群聊", "直接勾选成员", "已选择 0 人", "账号：",
                        "发起单聊", "群管理", "邀请成员", "设为管理员", "取消管理员",
                        "转让群主", "退出群聊", "解散群聊", "/api/v1/groups", "group.message.created",
                        "bubble.textContent=message.content")
                .doesNotContain("innerHTML", "localStorage", "prompt(");
    }

    @Test
    void websocketNotifiesInvitedAndRemovedMemberImmediately() throws Exception {
        Accounts accounts = accounts("group-api-membership-realtime");
        String groupId = createGroup(accounts);
        String ticketResponse = mockMvc.perform(post("/api/v1/messaging/realtime-ticket")
                        .header("Authorization", bearer(accounts.outsiderToken())))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String ticket = objectMapper.readTree(ticketResponse).get("ticket").asText();
        ArrayBlockingQueue<String> events = new ArrayBlockingQueue<>(4);
        StandardWebSocketClient client = new StandardWebSocketClient();
        WebSocketSession session = client.execute(new TextWebSocketHandler() {
            @Override
            protected void handleTextMessage(WebSocketSession session, TextMessage message) {
                events.offer(message.getPayload());
            }
        }, new WebSocketHttpHeaders(), URI.create("ws://127.0.0.1:" + port + "/ws/chat?ticket=" + ticket))
                .get(10, TimeUnit.SECONDS);

        mockMvc.perform(post("/api/v1/groups/{id}/members", groupId)
                        .header("Authorization", bearer(accounts.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("userIds", List.of(accounts.outsiderId())))))
                .andExpect(status().isOk());
        JsonNode invited = nextEvent(events, "group.membership.added");
        assertThat(invited.get("payload").get("groupId").asText()).isEqualTo(groupId);

        mockMvc.perform(delete("/api/v1/groups/{id}/members/{userId}", groupId, accounts.outsiderId())
                        .header("Authorization", bearer(accounts.ownerToken())))
                .andExpect(status().isNoContent());
        JsonNode removed = nextEvent(events, "group.membership.removed");
        assertThat(removed.get("payload").get("groupId").asText()).isEqualTo(groupId);
        session.close(CloseStatus.NORMAL);
    }

    private JsonNode nextEvent(ArrayBlockingQueue<String> events, String expectedType) throws Exception {
        for (int attempt = 0; attempt < 4; attempt++) {
            String payload = events.poll(10, TimeUnit.SECONDS);
            assertThat(payload).isNotNull();
            JsonNode event = objectMapper.readTree(payload);
            if (expectedType.equals(event.get("type").asText())) {
                return event;
            }
        }
        throw new AssertionError("未收到实时事件：" + expectedType);
    }

    @Test
    void groupNotificationResolvesOnlyForCurrentMembersAndNeverReplaysAnObsoletePreview() throws Exception {
        Accounts local = accounts("notify-group");
        String group = createGroup(local);
        String sent = mockMvc.perform(post("/api/v1/groups/{id}/messages", group)
                        .header("Authorization", bearer(local.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("clientMessageId", UUID.randomUUID(), "content", "原预览",
                                "mentionedUserIds", List.of(local.memberId())))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String message = objectMapper.readTree(sent).get("id").asText();
        String mine = bearer(local.memberToken());
        String path = "/api/v1/notifications";
        mockMvc.perform(get(path).header("Authorization", mine))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].resourceId").value(message))
                .andExpect(jsonPath("$[0].groupId").value(group)).andExpect(jsonPath("$[0].bodyPreview").doesNotExist());
        jdbc.update("INSERT INTO tenant_message_policies (tenant_id, notification_preview_enabled, updated_by) "
                + "SELECT tenant_id, TRUE, id FROM users WHERE id=?", local.memberId());
        mockMvc.perform(put(path + "/preference").header("Authorization", mine).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("quietHoursEnabled", false, "previewEnabled", true, "mutedCategories", List.of()))))
                .andExpect(status().isOk());
        mockMvc.perform(get(path).header("Authorization", mine)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].bodyPreview").value("原预览"));
        mockMvc.perform(patch("/api/v1/groups/{id}/messages/{messageId}", group, message)
                        .header("Authorization", bearer(local.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("content", "新正文")))).andExpect(status().isOk());
        mockMvc.perform(get(path).header("Authorization", mine)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].groupId").value(group)).andExpect(jsonPath("$[0].bodyPreview").doesNotExist());
        mockMvc.perform(post("/api/v1/groups/{id}/messages/{messageId}/recall", group, message)
                        .header("Authorization", bearer(local.ownerToken()))).andExpect(status().isOk());
        mockMvc.perform(get(path).header("Authorization", mine)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].bodyPreview").doesNotExist());
        mockMvc.perform(delete("/api/v1/groups/{id}/members/{userId}", group, local.memberId())
                        .header("Authorization", bearer(local.ownerToken()))).andExpect(status().isNoContent());
        mockMvc.perform(get(path).header("Authorization", mine)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].resourceId").value(message))
                .andExpect(jsonPath("$[0].groupId").doesNotExist()).andExpect(jsonPath("$[0].bodyPreview").doesNotExist());
    }

    @Test
    void groupMessageContextRequiresMembershipAndTheExactGroup() throws Exception {
        Accounts local = accounts("context-group");
        String group = createGroup(local);
        String sent = mockMvc.perform(post("/api/v1/groups/{id}/messages", group)
                        .header("Authorization", bearer(local.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("clientMessageId", UUID.randomUUID(), "content", "群定位"))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String message = objectMapper.readTree(sent).get("id").asText();
        String path = "/api/v1/groups/{id}/messages/{messageId}/context";
        jdbc.update("""
                INSERT INTO group_messages(id, tenant_id, group_id, sender_user_id, client_message_id,
                    sequence, message_type, content)
                SELECT gen_random_uuid(), tenant_id, group_id, sender_user_id, gen_random_uuid(),
                    n, 'TEXT', 'fixture'
                FROM group_messages CROSS JOIN generate_series(2, 10101) AS n
                WHERE id=? AND n NOT BETWEEN 9900 AND 9999
                """, UUID.fromString(message));
        UUID anchor = jdbc.queryForObject("SELECT id FROM group_messages WHERE group_id=? AND sequence=10000",
                UUID.class, UUID.fromString(group));
        mockMvc.perform(get(path, group, anchor).header("Authorization", bearer(local.memberToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(61))
                .andExpect(jsonPath("$[0].sequence").value(9870))
                .andExpect(jsonPath("$[30].id").value(anchor.toString()))
                .andExpect(jsonPath("$[60].sequence").value(10030));
        mockMvc.perform(get(path, group, message).header("Authorization", bearer(local.memberToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(message));
        mockMvc.perform(get(path, group, message).header("Authorization", bearer(local.outsiderToken())))
                .andExpect(status().isNotFound());
        String other = createGroup(local);
        mockMvc.perform(get(path, other, message).header("Authorization", bearer(local.ownerToken())))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/groups/search/messages").param("groupId", other).param("query", "群定位")
                        .header("Authorization", bearer(local.ownerToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        mockMvc.perform(get("/api/v1/groups/search/messages").param("groupId", group).param("query", "群定位")
                        .header("Authorization", bearer(local.memberToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].messageId").value(message));
        mockMvc.perform(get("/api/v1/groups/search/messages").param("groupId", group).param("query", "群定位")
                        .header("Authorization", bearer(local.outsiderToken())))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/groups/{group}/messages/{message}/favorite", group, message)
                        .header("Authorization", bearer(local.memberToken())))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/groups/favorites").param("groupId", other)
                        .header("Authorization", bearer(local.memberToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        mockMvc.perform(get("/api/v1/groups/favorites").param("groupId", group)
                        .header("Authorization", bearer(local.memberToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].messageId").value(message));
        mockMvc.perform(get("/api/v1/groups/favorites").param("groupId", group)
                        .header("Authorization", bearer(local.outsiderToken())))
                .andExpect(status().isNotFound());
    }

    @Test
    void pollAfterVoteMasksCountsForNonVotersIncludingGroupAdministrators() throws Exception {
        Accounts users = accounts("poll-after-vote");
        String group = createGroup(users);
        mockMvc.perform(post("/api/v1/groups/{id}/members", group)
                        .header("Authorization", bearer(users.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("userIds", List.of(users.adminId())))))
                .andExpect(status().isOk());
        mockMvc.perform(put("/api/v1/groups/{id}/members/{user}/role", group, users.adminId())
                        .header("Authorization", bearer(users.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"ADMIN\"}"))
                .andExpect(status().isOk());
        JsonNode poll = createVisibilityPoll(users, group, "AFTER_VOTE");
        assertThat(poll.get("resultsVisible").asBoolean()).isFalse();
        assertThat(poll.get("options").get(0).get("voteCount").isNull()).isTrue();
        String id = poll.get("id").asText();
        String option = poll.get("options").get(0).get("id").asText();
        mockMvc.perform(put("/api/v1/groups/{group}/polls/{id}/vote", group, id)
                        .header("Authorization", bearer(users.memberToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("optionIds", List.of(option)))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.resultsVisible").value(true))
                .andExpect(jsonPath("$.options[0].voteCount").value(1))
                .andExpect(jsonPath("$.options[0].selectedByMe").value(true));
        for (String token : List.of(users.ownerToken(), users.adminToken())) {
            mockMvc.perform(get("/api/v1/groups/{id}/polls", group).header("Authorization", bearer(token)))
                    .andExpect(status().isOk()).andExpect(jsonPath("$[0].resultsVisible").value(false))
                    .andExpect(jsonPath("$[0].participantCount").value(1))
                    .andExpect(jsonPath("$[0].options[0].voteCount").value(org.hamcrest.Matchers.nullValue()))
                    .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(users.memberId().toString()))));
        }
    }

    @Test
    void pollAfterCloseRemainsMaskedAfterVotingAndRevealsOnlyAfterConfirmation() throws Exception {
        Accounts users = accounts("poll-after-close");
        String group = createGroup(users);
        JsonNode poll = createVisibilityPoll(users, group, "AFTER_CLOSE", false);
        String id = poll.get("id").asText();
        String option = poll.get("options").get(0).get("id").asText();
        mockMvc.perform(put("/api/v1/groups/{group}/polls/{id}/vote", group, id)
                        .header("Authorization", bearer(users.memberToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("optionIds", List.of(option)))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.resultsVisible").value(false))
                .andExpect(jsonPath("$.options[0].voteCount").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.options[0].selectedByMe").value(true));
        mockMvc.perform(post("/api/v1/groups/{group}/polls/{id}/close", group, id)
                        .header("Authorization", bearer(users.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmation\":\"wrong\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/groups/{group}/polls/{id}/close", group, id)
                        .header("Authorization", bearer(users.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmation\":\"CLOSE_GROUP_POLL\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.resultsVisible").value(true))
                .andExpect(jsonPath("$.options[0].voteCount").value(1));
        mockMvc.perform(get("/api/v1/groups/{id}/polls", group).header("Authorization", bearer(users.memberToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].resultsVisible").value(true));
    }

    @Test
    void expiredPollResultsRemainMemberAndTenantScoped() throws Exception {
        Accounts users = accounts("poll-expired");
        String group = createGroup(users);
        JsonNode poll = createVisibilityPoll(users, group, "AFTER_CLOSE");
        jdbc.update("UPDATE group_polls SET closes_at = CURRENT_TIMESTAMP - INTERVAL '1 second' WHERE id = ?",
                UUID.fromString(poll.get("id").asText()));
        mockMvc.perform(get("/api/v1/groups/{id}/polls", group).header("Authorization", bearer(users.memberToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].status").value("EXPIRED"))
                .andExpect(jsonPath("$[0].resultsVisible").value(true))
                .andExpect(jsonPath("$[0].options[0].voteCount").value(0));
        mockMvc.perform(get("/api/v1/groups/{id}/polls", group).header("Authorization", bearer(users.outsiderToken())))
                .andExpect(status().isNotFound());
        Accounts other = accounts("poll-other-tenant");
        mockMvc.perform(get("/api/v1/groups/{id}/polls", group).header("Authorization", bearer(other.ownerToken())))
                .andExpect(status().isNotFound());
    }

    @Test
    void unknownResultVisibilityCannotCreateAPoll() throws Exception {
        Accounts users = accounts("poll-invalid-rule");
        String group = createGroup(users);
        mockMvc.perform(post("/api/v1/groups/{group}/polls", group)
                        .header("Authorization", bearer(users.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "未知规则", "description", "校验", "pollType", "SINGLE", "maxChoices", 1,
                                "anonymous", true, "closesAt", Instant.now().plusSeconds(3600).toString(),
                                "options", List.of("甲", "乙"), "resultVisibility", "MANAGERS_BYPASS"))))
                .andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM group_polls", Integer.class)).isZero();
    }

    private JsonNode createVisibilityPoll(Accounts users, String group, String visibility) throws Exception {
        return createVisibilityPoll(users, group, visibility, true);
    }

    private JsonNode createVisibilityPoll(Accounts users, String group, String visibility, boolean anonymous) throws Exception {
        String response = mockMvc.perform(post("/api/v2/groups/{group}/polls", group)
                        .header("Authorization", bearer(users.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "结果规则", "description", "规则校验", "pollType", "SINGLE", "maxChoices", 1,
                                "anonymous", anonymous, "closesAt", Instant.now().plusSeconds(3600).toString(),
                                "options", List.of("甲", "乙"), "resultVisibility", visibility))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.resultVisibility").value(visibility))
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response);
    }

    @Test
    void versionTwoPollCreationUsesTheSameAuthenticationAndTenantBoundary() throws Exception {
        Accounts users = accounts("poll-v2-security");
        String group = createGroup(users);
        String body = json(Map.of("title", "受限结果", "description", "权限校验", "pollType", "SINGLE", "maxChoices", 1,
                "anonymous", true, "closesAt", Instant.now().plusSeconds(3600).toString(),
                "options", List.of("甲", "乙"), "resultVisibility", "AFTER_CLOSE"));
        String path = "/api/v2/groups/{group}/polls";
        mockMvc.perform(post(path, group).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post(path, group).header("Authorization", bearer(users.memberToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        mockMvc.perform(post(path, group).header("Authorization", bearer(users.outsiderToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isNotFound());
        Accounts other = accounts("poll-v2-other");
        mockMvc.perform(post(path, group).header("Authorization", bearer(other.ownerToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM group_polls", Integer.class)).isZero();
    }

    @Test
    void typedCollectionFieldsAndClosedOwnMaterialsRespectCurrentManagerRole() throws Exception {
        Accounts users = accounts("collection-types-current-role");
        String group = createGroup(users);
        mockMvc.perform(post("/api/v1/groups/{id}/members", group)
                        .header("Authorization", bearer(users.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("userIds", List.of(users.adminId())))))
                .andExpect(status().isOk());
        String created = mockMvc.perform(post("/api/v1/groups/{id}/collection-tasks", group)
                        .header("Authorization", bearer(users.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "Typed collection", "description", "Fixture",
                                "dueAt", Instant.now().plusSeconds(3600).toString(), "fields", List.of(
                                        Map.of("fieldKey", "notes", "label", "说明", "fieldType", "LONG_TEXT", "required", false),
                                        Map.of("fieldKey", "count", "label", "数量", "fieldType", "NUMBER", "required", true),
                                        Map.of("fieldKey", "date", "label", "日期", "fieldType", "DATE", "required", true))))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.fields[0].fieldType").value("LONG_TEXT"))
                .andReturn().getResponse().getContentAsString();
        String task = objectMapper.readTree(created).get("id").asText();
        for (Map<String, String> invalid : List.of(
                Map.of("count", "NaN", "date", "2026-12-18"),
                Map.of("count", "12", "date", "2026-02-29"),
                Map.of("count", "", "date", "2026-12-18"),
                Map.of("count", "12", "date", "2026-12-18", "unknown", "not-defined"))) {
            mockMvc.perform(put("/api/v1/groups/{group}/collection-tasks/{task}/submission", group, task)
                            .header("Authorization", bearer(users.memberToken())).contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("values", invalid))))
                    .andExpect(status().isBadRequest());
        }
        mockMvc.perform(put("/api/v1/groups/{group}/collection-tasks/{task}/submission", group, task)
                        .header("Authorization", bearer(users.memberToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("values", Map.of("count", "12.5", "date", "2026-12-18")))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.mySubmission.values.notes").value(""))
                .andExpect(jsonPath("$.submissions.length()").value(0));
        mockMvc.perform(get("/api/v1/groups/{id}/collection-tasks", group)
                        .header("Authorization", bearer(users.adminToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].submissions.length()").value(0))
                .andExpect(jsonPath("$[0].mySubmission").doesNotExist());
        mockMvc.perform(put("/api/v1/groups/{id}/members/{user}/role", group, users.adminId())
                        .header("Authorization", bearer(users.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"ADMIN\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/groups/{id}/collection-tasks", group)
                        .header("Authorization", bearer(users.adminToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].canManage").value(true))
                .andExpect(jsonPath("$[0].submissions[0].values.count").value("12.5"));
        mockMvc.perform(put("/api/v1/groups/{id}/members/{user}/role", group, users.adminId())
                        .header("Authorization", bearer(users.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"MEMBER\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/groups/{id}/collection-tasks", group)
                        .header("Authorization", bearer(users.adminToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].canManage").value(false))
                .andExpect(jsonPath("$[0].submissions.length()").value(0));
        mockMvc.perform(get("/api/v1/groups/{group}/collection-tasks/{task}/export", group, task)
                        .header("Authorization", bearer(users.adminToken())))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/groups/{group}/collection-tasks/{task}/close", group, task)
                        .header("Authorization", bearer(users.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmation\":\"CLOSE_GROUP_COLLECTION\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/groups/{id}/collection-tasks", group)
                        .header("Authorization", bearer(users.memberToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].status").value("CLOSED"))
                .andExpect(jsonPath("$[0].mySubmission.values.date").value("2026-12-18"))
                .andExpect(jsonPath("$[0].submissions.length()").value(0));
        mockMvc.perform(delete("/api/v1/groups/{id}/members/{user}", group, users.memberId())
                        .header("Authorization", bearer(users.ownerToken())))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/groups/{id}/collection-tasks", group)
                        .header("Authorization", bearer(users.memberToken())))
                .andExpect(status().isNotFound());
    }

    @Test
    void workspaceSummaryUsesOnlyActiveTasksAndPersonalPendingStateWithoutMaterials() throws Exception {
        Accounts users = accounts("group-workspace-summary");
        Accounts other = accounts("group-workspace-other");
        String group = createGroup(users);
        mockMvc.perform(get("/api/v1/groups/{id}/workspace-summary", group)).andExpect(status().isUnauthorized());
        for (String token : List.of(users.outsiderToken(), other.ownerToken())) {
            mockMvc.perform(get("/api/v1/groups/{id}/workspace-summary", group).header("Authorization", bearer(token)))
                    .andExpect(status().isNotFound());
        }
        mockMvc.perform(get("/api/v1/groups/{id}/workspace-summary", group)
                        .header("Authorization", bearer(users.memberToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.polls.activeCount").value(0))
                .andExpect(jsonPath("$.polls.latest").doesNotExist());
        java.util.ArrayList<String> polls = new java.util.ArrayList<>();
        String option = null;
        for (int index = 0; index < 2; index++) {
            String created = mockMvc.perform(post("/api/v2/groups/{id}/polls", group)
                            .header("Authorization", bearer(users.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("title", "安排 " + index, "description", "Private poll description",
                                    "pollType", "SINGLE", "maxChoices", 1, "anonymous", true,
                                    "closesAt", Instant.now().plusSeconds(3600).toString(), "options", List.of("甲", "乙"),
                                    "resultVisibility", "AFTER_CLOSE"))))
                    .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
            var body = objectMapper.readTree(created);
            polls.add(body.get("id").asText());
            option = body.get("options").get(0).get("id").asText();
        }
        mockMvc.perform(put("/api/v1/groups/{group}/polls/{poll}/vote", group, polls.get(1))
                        .header("Authorization", bearer(users.memberToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("optionIds", List.of(option)))))
                .andExpect(status().isOk());
        String check = null;
        for (int index = 0; index < 2; index++) {
            String created = mockMvc.perform(post("/api/v1/groups/{id}/check-ins", group)
                            .header("Authorization", bearer(users.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("title", "签到 " + index, "purposeNotice", "Private location purpose",
                                    "latitude", 30.0, "longitude", 120.0, "radiusMeters", 200,
                                    "startsAt", Instant.now().plusSeconds(index == 0 ? -30 : 1800).toString(),
                                    "endsAt", Instant.now().plusSeconds(3600).toString()))))
                    .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
            if (index == 0) check = objectMapper.readTree(created).get("id").asText();
        }
        mockMvc.perform(post("/api/v1/groups/{group}/check-ins/{check}/submit", group, check)
                        .header("Authorization", bearer(users.memberToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("latitude", 30.0, "longitude", 120.0, "accuracyMeters", 10.0,
                                "purposeAcknowledged", true))))
                .andExpect(status().isOk());
        String created = mockMvc.perform(post("/api/v1/groups/{id}/collection-tasks", group)
                        .header("Authorization", bearer(users.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "收集", "description", "Private collection description",
                                "dueAt", Instant.now().plusSeconds(3600).toString(), "fields", List.of(
                                        Map.of("fieldKey", "name", "label", "名称", "fieldType", "TEXT", "required", true))))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String task = objectMapper.readTree(created).get("id").asText();
        mockMvc.perform(put("/api/v1/groups/{group}/collection-tasks/{task}/submission", group, task)
                        .header("Authorization", bearer(users.memberToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("values", Map.of("name", "Private submitted material")))))
                .andExpect(status().isOk());
        String summary = mockMvc.perform(get("/api/v1/groups/{id}/workspace-summary", group)
                        .header("Authorization", bearer(users.memberToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.groupId").value(group))
                .andExpect(jsonPath("$.polls.activeCount").value(2)).andExpect(jsonPath("$.polls.pendingForMeCount").value(1))
                .andExpect(jsonPath("$.polls.latest.id").value(polls.getFirst()))
                .andExpect(jsonPath("$.checkIns.activeCount").value(1)).andExpect(jsonPath("$.checkIns.pendingForMeCount").value(0))
                .andExpect(jsonPath("$.collections.activeCount").value(1)).andExpect(jsonPath("$.collections.pendingForMeCount").value(0))
                .andReturn().getResponse().getContentAsString();
        assertThat(summary).doesNotContain("Private", "latitude", "longitude", "voteCount", "participantCount",
                "submissions", "records", "makeupRequests", "createdBy", "userId");
        mockMvc.perform(get("/api/v1/groups/{id}/workspace-summary", group)
                        .header("Authorization", bearer(users.ownerToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.polls.pendingForMeCount").value(2))
                .andExpect(jsonPath("$.checkIns.pendingForMeCount").value(1))
                .andExpect(jsonPath("$.collections.pendingForMeCount").value(1));
        jdbc.update("UPDATE group_polls SET closes_at=CURRENT_TIMESTAMP - INTERVAL '1 second' WHERE id=?::uuid", polls.getFirst());
        mockMvc.perform(post("/api/v1/groups/{group}/polls/{poll}/close", group, polls.get(1))
                        .header("Authorization", bearer(users.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmation\":\"CLOSE_GROUP_POLL\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/groups/{id}/workspace-summary", group)
                        .header("Authorization", bearer(users.memberToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.polls.activeCount").value(0))
                .andExpect(jsonPath("$.polls.pendingForMeCount").value(0)).andExpect(jsonPath("$.polls.latest").doesNotExist());
        mockMvc.perform(delete("/api/v1/groups/{id}/members/{user}", group, users.memberId())
                        .header("Authorization", bearer(users.ownerToken())))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/groups/{id}/workspace-summary", group)
                        .header("Authorization", bearer(users.memberToken())))
                .andExpect(status().isNotFound());
    }

    private String createGroup(Accounts accounts) throws Exception {
        String response = mockMvc.perform(post("/api/v1/groups")
                        .header("Authorization", bearer(accounts.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", "实时群", "memberIds", List.of(accounts.memberId())))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("id").asText();
    }

    @Test
    void collectionCsvNeutralizesFormulaNamesLabelsAndValuesWithoutChangingJson() throws Exception {
        String tenant = "group-csv-collection";
        Accounts accounts = accounts(tenant);
        String group = createGroup(accounts);
        CreatedAccount participant = formulaNamedMember(accounts, tenant, group);
        String created = mockMvc.perform(post("/api/v1/groups/{id}/collection-tasks", group)
                        .header("Authorization", bearer(accounts.ownerToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of(
                                "title", "导出安全回归", "description", "仅合成测试资料",
                                "dueAt", Instant.now().plusSeconds(3600).toString(),
                                "fields", List.of(
                                        Map.of("fieldKey", "value", "label", "=1+1", "fieldType", "TEXT",
                                                "required", true),
                                        Map.of("fieldKey", "count", "label", "数量", "fieldType", "NUMBER",
                                                "required", false))))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String task = objectMapper.readTree(created).get("id").asText();
        mockMvc.perform(put("/api/v1/groups/{group}/collection-tasks/{task}/submission", group, task)
                        .header("Authorization", bearer(participant.token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("values", Map.of("value", "=2+2", "count", "-12")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mySubmission.values.value").value("=2+2"))
                .andExpect(jsonPath("$.mySubmission.values.count").value("-12"));
        String path = "/api/v1/groups/{group}/collection-tasks/{task}/export";
        mockMvc.perform(get(path, group, task).header("Authorization", bearer(participant.token())))
                .andExpect(status().isForbidden());
        mockMvc.perform(get(path, group, task).header("Authorization", bearer(accounts.outsiderToken())))
                .andExpect(status().isNotFound());
        Accounts anotherTenant = accounts("group-csv-other");
        mockMvc.perform(get(path, group, task).header("Authorization", bearer(anotherTenant.ownerToken())))
                .andExpect(status().isNotFound());
        String csv = mockMvc.perform(get(path, group, task)
                        .header("Authorization", bearer(accounts.ownerToken())))
                .andExpect(status().isOk()).andExpect(content().contentTypeCompatibleWith("text/csv"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(csv).contains("\"文本：=1+1\"", "\"文本：=2+2\"", "\"文本：-12\"", "\"文本：+1+1\"")
                .doesNotContain("\"=1+1\"", "\"=2+2\"", "\"+1+1\"");
        mockMvc.perform(get("/api/v1/groups/{group}/collection-tasks", group)
                        .header("Authorization", bearer(accounts.ownerToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].fields[0].label").value("=1+1"))
                .andExpect(jsonPath("$[0].submissions[0].values.value").value("=2+2"))
                .andExpect(jsonPath("$[0].submissions[0].submitterDisplayName").value("+1+1"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE event_type = 'GROUP_COLLECTION_EXPORTED'",
                Integer.class)).isEqualTo(1);
    }

    @Test
    void checkInCsvNeutralizesMemberNameAndRetainsExportAuthorization() throws Exception {
        String tenant = "group-csv-checkin";
        Accounts accounts = accounts(tenant);
        String group = createGroup(accounts);
        CreatedAccount participant = formulaNamedMember(accounts, tenant, group);
        String created = mockMvc.perform(post("/api/v1/groups/{id}/check-ins", group)
                        .header("Authorization", bearer(accounts.ownerToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of(
                                "title", "签到导出安全", "purposeNotice", "仅用于合成测试签到",
                                "latitude", 31.2304, "longitude", 121.4737, "radiusMeters", 200,
                                "startsAt", Instant.now().minusSeconds(30).toString(),
                                "endsAt", Instant.now().plusSeconds(3600).toString()))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String checkIn = objectMapper.readTree(created).get("id").asText();
        mockMvc.perform(post("/api/v1/groups/{group}/check-ins/{checkIn}/submit", group, checkIn)
                        .header("Authorization", bearer(participant.token()))
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of(
                                "latitude", 31.2305, "longitude", 121.4738, "accuracyMeters", 15,
                                "purposeAcknowledged", true))))
                .andExpect(status().isOk());
        String path = "/api/v1/groups/{group}/check-ins/{checkIn}/export";
        mockMvc.perform(get(path, group, checkIn).header("Authorization", bearer(participant.token())))
                .andExpect(status().isForbidden());
        mockMvc.perform(get(path, group, checkIn).header("Authorization", bearer(accounts.outsiderToken())))
                .andExpect(status().isNotFound());
        String csv = mockMvc.perform(get(path, group, checkIn)
                        .header("Authorization", bearer(accounts.ownerToken())))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(csv).contains("\"文本：+1+1\"", "定位签到").doesNotContain("\"+1+1\"");
        mockMvc.perform(get("/api/v1/groups/{group}/check-ins", group)
                        .header("Authorization", bearer(accounts.ownerToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].records[0].displayName").value("+1+1"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE event_type = 'GROUP_CHECK_IN_EXPORTED'",
                Integer.class)).isEqualTo(1);
    }

    private CreatedAccount formulaNamedMember(Accounts accounts, String tenant, String group) throws Exception {
        CreatedAccount participant = createAccount(accounts.ownerToken(), tenant, "csv-member", "+1+1",
                "synthetic-password-5");
        mockMvc.perform(post("/api/v1/groups/{id}/members", group)
                        .header("Authorization", bearer(accounts.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("userIds", List.of(participant.id())))))
                .andExpect(status().isOk());
        return participant;
    }

    private Accounts accounts(String tenantCode) throws Exception {
        mockMvc.perform(post("/api/v1/identity/bootstrap").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("tenantCode", tenantCode, "tenantName", tenantCode, "username", "owner",
                                "displayName", "群主", "password", "strong-password-1"))))
                .andExpect(status().isCreated());
        String ownerToken = login(tenantCode, "owner", "strong-password-1");
        CreatedAccount admin = createAccount(ownerToken, tenantCode, "admin", "管理员", "strong-password-2");
        CreatedAccount member = createAccount(ownerToken, tenantCode, "member", "成员", "strong-password-3");
        CreatedAccount outsider = createAccount(ownerToken, tenantCode, "outsider", "群外成员", "strong-password-4");
        return new Accounts(ownerToken, admin.token(), member.token(), outsider.token(), admin.id(), member.id(),
                outsider.id());
    }

    private CreatedAccount createAccount(String ownerToken, String tenantCode, String username, String displayName,
            String password) throws Exception {
        String response = mockMvc.perform(post("/api/v1/identity/users")
                        .header("Authorization", bearer(ownerToken)).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", username, "displayName", displayName, "password", password))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(objectMapper.readTree(response).get("id").asText());
        return new CreatedAccount(id, login(tenantCode, username, password));
    }

    private String login(String tenantCode, String username, String password) throws Exception {
        String response = mockMvc.perform(post("/api/v1/identity/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("tenantCode", tenantCode, "username", username, "password", password))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("accessToken").asText();
    }

    private String json(Object value) {
        return objectMapper.writeValueAsString(value);
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }

    private record CreatedAccount(UUID id, String token) { }
    private record Accounts(String ownerToken, String adminToken, String memberToken, String outsiderToken,
            UUID adminId, UUID memberId, UUID outsiderId) { }
}
