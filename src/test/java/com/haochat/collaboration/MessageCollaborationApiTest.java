package com.haochat.collaboration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "management.health.redis.enabled=false")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MessageCollaborationApiTest {
    @Container @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.7-alpine");
    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired JdbcTemplate jdbc;
    @Autowired MessageRetentionService retentionService;

    @BeforeEach
    void clean() {
        for (String table : new String[]{"message_retention_runs", "tenant_message_policies",
                "important_message_confirmations", "message_favorites", "message_edit_history",
                "in_app_notifications", "group_message_mentions", "group_announcement_confirmations",
                "group_announcements", "group_messages", "group_members", "group_chats", "direct_messages",
                "direct_conversation_members", "direct_conversations", "conversation_preferences",
                "organization_role_assignments", "organization_role_permissions", "organization_roles",
                "department_memberships", "positions", "departments", "audit_events", "auth_sessions",
                "invitations", "users", "login_attempts", "tenants"}) jdbc.execute("DELETE FROM " + table);
    }

    @Test
    void forwardChecksSourceAndTargetMembershipAndRetentionRequiresAdminConfirmation() throws Exception {
        Accounts accounts = accounts();
        String first = open(accounts.adminToken(), accounts.memberId());
        String second = open(accounts.adminToken(), accounts.otherId());
        String sent = mockMvc.perform(post("/api/v1/messaging/conversations/{id}/messages", first)
                        .header("Authorization", bearer(accounts.adminToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("clientMessageId", UUID.randomUUID(), "content", "可转发内容"))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String messageId = objectMapper.readTree(sent).get("id").asText();
        Map<String, Object> forward = Map.of("sourceType", "DIRECT", "sourceConversationId", first,
                "messageIds", java.util.List.of(messageId), "targetType", "DIRECT",
                "targetConversationId", second, "clientMessageId", UUID.randomUUID(), "mode", "SINGLE");

        mockMvc.perform(post("/api/v1/message-forwards").header("Authorization", bearer(accounts.memberToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(json(forward)))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/message-forwards").header("Authorization", bearer(accounts.adminToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(json(forward)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.sourceCount").value(1));
        mockMvc.perform(get("/api/v1/messaging/conversations/{id}/messages", second)
                        .header("Authorization", bearer(accounts.otherToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].content").value("[转发] 可转发内容"));

        mockMvc.perform(put("/api/v1/message-policy").header("Authorization", bearer(accounts.memberToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("recallMinutes", 5,
                                "editEnabled", true, "editMinutes", 15, "retentionDays", 30,
                                "notificationPreviewEnabled", false, "sensitiveScreenCaptureBlocked", true,
                                "dynamicWatermarkEnabled", true, "confirmation", "CONFIRM_PRIVACY_POLICY"))))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/message-policy")
                        .header("Authorization", bearer(accounts.memberToken())))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/message-policy")
                        .header("Authorization", bearer(accounts.adminToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.retentionDays").value(365))
                .andExpect(jsonPath("$.sensitiveScreenCaptureBlocked").value(true))
                .andExpect(jsonPath("$.dynamicWatermarkEnabled").value(true));
        mockMvc.perform(put("/api/v1/message-policy").header("Authorization", bearer(accounts.adminToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("recallMinutes", 5,
                                "editEnabled", true, "editMinutes", 15, "retentionDays", 365,
                                "notificationPreviewEnabled", true, "sensitiveScreenCaptureBlocked", false,
                                "dynamicWatermarkEnabled", true, "confirmation", "WRONG"))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/message-policy/retention-runs")
                        .header("Authorization", bearer(accounts.adminToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmation\":\"WRONG\"}"))
                .andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE event_type = 'MESSAGE_POLICY_UPDATED'",
                Integer.class)).isZero();
    }

    @Test
    void mergedForwardPreservesServerOrderAndStillRejectsInvisibleSources() throws Exception {
        Accounts accounts = accounts();
        String source = open(accounts.adminToken(), accounts.memberId());
        String target = open(accounts.adminToken(), accounts.otherId());
        String first = send(accounts.adminToken(), source, "第一条");
        String second = send(accounts.adminToken(), source, "第二条");
        Map<String, Object> merged = Map.of(
                "sourceType", "DIRECT", "sourceConversationId", source,
                "messageIds", java.util.List.of(first, second), "targetType", "DIRECT",
                "targetConversationId", target, "clientMessageId", UUID.randomUUID(), "mode", "MERGED");

        mockMvc.perform(post("/api/v1/message-forwards").header("Authorization", bearer(accounts.memberToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(json(merged)))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/message-forwards").header("Authorization", bearer(accounts.adminToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(json(merged)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.sourceCount").value(2))
                .andExpect(jsonPath("$.mode").value("MERGED"));
        mockMvc.perform(get("/api/v1/messaging/conversations/{id}/messages", target)
                        .header("Authorization", bearer(accounts.otherToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].content").value(org.hamcrest.Matchers.containsString("第一条")))
                .andExpect(jsonPath("$[0].content").value(org.hamcrest.Matchers.containsString("第二条")));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE event_type = 'MESSAGE_FORWARDED' "
                + "AND metadata->>'mode' = 'MERGED' AND (metadata->>'sourceCount')::int = 2", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void scheduledRetentionRunsOncePerTenantAndDayWithoutForgingUserIdentity() throws Exception {
        Accounts accounts = accounts();

        retentionService.runScheduled();
        retentionService.runScheduled();

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM message_retention_runs WHERE trigger_type = 'SCHEDULED'",
                Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM message_retention_runs WHERE trigger_type = 'SCHEDULED' "
                + "AND requested_by IS NULL AND status = 'COMPLETED'", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE event_type = "
                + "'MESSAGE_RETENTION_COMPLETED' AND actor_user_id IS NULL", Integer.class)).isEqualTo(1);
        assertThat(accounts.adminToken()).isNotBlank();
    }

    private Accounts accounts() throws Exception {
        String tenant = "collab-" + UUID.randomUUID().toString().substring(0, 8);
        mockMvc.perform(post("/api/v1/identity/bootstrap").contentType(MediaType.APPLICATION_JSON).content(json(
                Map.of("tenantCode", tenant, "tenantName", tenant, "username", "admin", "displayName", "管理员",
                        "password", "strong-password-1")))).andExpect(status().isCreated());
        String adminToken = login(tenant, "admin", "strong-password-1");
        UUID member = createUser(adminToken, "member", "成员", "strong-password-2");
        UUID other = createUser(adminToken, "other", "其他成员", "strong-password-3");
        return new Accounts(adminToken, login(tenant, "member", "strong-password-2"),
                login(tenant, "other", "strong-password-3"), member, other);
    }
    private UUID createUser(String token, String username, String name, String password) throws Exception {
        String body = mockMvc.perform(post("/api/v1/identity/users").header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("username", username,
                        "displayName", name, "password", password)))).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(objectMapper.readTree(body).get("id").asText());
    }
    private String open(String token, UUID peer) throws Exception {
        String body = mockMvc.perform(post("/api/v1/messaging/conversations").header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("peerUserId", peer))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("id").asText();
    }
    private String send(String token, String conversationId, String content) throws Exception {
        String body = mockMvc.perform(post("/api/v1/messaging/conversations/{id}/messages", conversationId)
                .header("Authorization", bearer(token)).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("clientMessageId", UUID.randomUUID(), "content", content))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("id").asText();
    }
    private String login(String tenant, String username, String password) throws Exception {
        String body = mockMvc.perform(post("/api/v1/identity/login").contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("tenantCode", tenant, "username", username, "password", password))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("accessToken").asText();
    }
    private String json(Object value) throws Exception { return objectMapper.writeValueAsString(value); }
    private String bearer(String token) { return "Bearer " + token; }
    record Accounts(String adminToken, String memberToken, String otherToken, UUID memberId, UUID otherId) { }
}
