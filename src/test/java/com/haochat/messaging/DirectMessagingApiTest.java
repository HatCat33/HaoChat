package com.haochat.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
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
class DirectMessagingApiTest {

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
    void collaborationFlowProtectsReferencesHistoryAndFavoritesAndRejectsForcedDirectDelivery() throws Exception {
        Accounts accounts = accounts("api-collaboration-flow");
        String conversation = mockMvc.perform(post("/api/v1/messaging/conversations")
                        .header("Authorization", bearer(accounts.adminToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("peerUserId", accounts.memberId()))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String conversationId = objectMapper.readTree(conversation).get("id").asText();
        mockMvc.perform(post("/api/v1/messaging/conversations/{id}/messages", conversationId)
                        .header("Authorization", bearer(accounts.adminToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("clientMessageId", UUID.randomUUID(), "content", "需确认的重要原文",
                                "important", true))))
                .andExpect(status().isForbidden());
        String sent = mockMvc.perform(post("/api/v1/messaging/conversations/{id}/messages", conversationId)
                        .header("Authorization", bearer(accounts.adminToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("clientMessageId", UUID.randomUUID(), "content", "普通协作原文"))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.important").value(false))
                .andReturn().getResponse().getContentAsString();
        String messageId = objectMapper.readTree(sent).get("id").asText();

        mockMvc.perform(post("/api/v1/messaging/conversations/{conversationId}/messages/{messageId}/confirm",
                        conversationId, messageId).header("Authorization", bearer(accounts.adminToken())))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/api/v1/messaging/conversations/{conversationId}/messages/{messageId}/favorite",
                        conversationId, messageId).header("Authorization", bearer(accounts.memberToken())))
                .andExpect(status().isNoContent());
        mockMvc.perform(post("/api/v1/messaging/conversations/{conversationId}/messages/{messageId}/favorite",
                        conversationId, messageId).header("Authorization", bearer(accounts.memberToken())))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/messaging/favorites").header("Authorization", bearer(accounts.memberToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].content").value("普通协作原文"));

        mockMvc.perform(patch("/api/v1/messaging/conversations/{conversationId}/messages/{messageId}",
                        conversationId, messageId).header("Authorization", bearer(accounts.memberToken()))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"越权编辑\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/messaging/conversations/{conversationId}/messages/{messageId}/confirm",
                        conversationId, messageId).header("Authorization", bearer(accounts.memberToken())))
                .andExpect(status().isConflict());

        mockMvc.perform(patch("/api/v1/messaging/conversations/{conversationId}/messages/{messageId}",
                        conversationId, messageId).header("Authorization", bearer(accounts.adminToken()))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"编辑后内容\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.editedAt").exists())
                .andExpect(jsonPath("$.content").value("编辑后内容"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM message_edit_history WHERE message_id = ?",
                Integer.class, UUID.fromString(messageId))).isEqualTo(1);
        mockMvc.perform(post("/api/v1/messaging/conversations/{conversationId}/messages/{messageId}/recall",
                        conversationId, messageId).header("Authorization", bearer(accounts.adminToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.recalledAt").exists())
                .andExpect(jsonPath("$.content").doesNotExist());
        mockMvc.perform(get("/api/v1/messaging/favorites").header("Authorization", bearer(accounts.memberToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].recalled").value(true))
                .andExpect(jsonPath("$[0].content").doesNotExist());
    }

    @Test
    void restFlowSupportsReliableSendSyncAndRead() throws Exception {
        Accounts accounts = accounts("api-message-flow");
        String conversationResponse = mockMvc.perform(post("/api/v1/messaging/conversations")
                        .header("Authorization", bearer(accounts.adminToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("peerUserId", accounts.memberId()))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String conversationId = objectMapper.readTree(conversationResponse).get("id").asText();
        UUID clientMessageId = UUID.randomUUID();
        String messageBody = json(Map.of("clientMessageId", clientMessageId, "content", "HTTP 可靠消息"));

        String first = mockMvc.perform(post("/api/v1/messaging/conversations/{id}/messages", conversationId)
                        .header("Authorization", bearer(accounts.adminToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(messageBody))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.sequence").value(1))
                .andReturn().getResponse().getContentAsString();
        String duplicate = mockMvc.perform(post("/api/v1/messaging/conversations/{id}/messages", conversationId)
                        .header("Authorization", bearer(accounts.adminToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(messageBody))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();

        assertThat(objectMapper.readTree(duplicate).get("id").asText())
                .isEqualTo(objectMapper.readTree(first).get("id").asText());
        mockMvc.perform(get("/api/v1/messaging/conversations/{id}/messages", conversationId)
                        .param("afterSequence", "0").header("Authorization", bearer(accounts.memberToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].content").value("HTTP 可靠消息"));
        mockMvc.perform(post("/api/v1/messaging/conversations/{id}/read", conversationId)
                        .header("Authorization", bearer(accounts.memberToken()))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"sequence\":1}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.sequence").value(1));
    }

    @Test
    void messagingApiRejectsUnauthenticatedBlankAndOversizedMessages() throws Exception {
        Accounts accounts = accounts("api-message-validation");
        String conversation = mockMvc.perform(post("/api/v1/messaging/conversations")
                        .header("Authorization", bearer(accounts.adminToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("peerUserId", accounts.memberId()))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String conversationId = objectMapper.readTree(conversation).get("id").asText();

        mockMvc.perform(get("/api/v1/messaging/conversations"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
        mockMvc.perform(post("/api/v1/messaging/conversations/{id}/messages", conversationId)
                        .header("Authorization", bearer(accounts.adminToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("clientMessageId", UUID.randomUUID(), "content", "   "))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REQUEST_VALIDATION_FAILED"));
        mockMvc.perform(post("/api/v1/messaging/conversations/{id}/messages", conversationId)
                        .header("Authorization", bearer(accounts.adminToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("clientMessageId", UUID.randomUUID(), "content", "x".repeat(4001)))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REQUEST_VALIDATION_FAILED"));
    }

    @Test
    void externalBlacklistRejectsNewMessagesButPreservesHistory() throws Exception {
        Accounts accounts = accounts("api-message-blacklist");
        mockMvc.perform(put("/api/v1/organization/members/{userId}/classification", accounts.memberId())
                        .header("Authorization", bearer(accounts.adminToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberType\":\"EXTERNAL\",\"externalOrganization\":\"供应商乙\"}"))
                .andExpect(status().isOk());
        String conversation = mockMvc.perform(post("/api/v1/messaging/conversations")
                        .header("Authorization", bearer(accounts.adminToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("peerUserId", accounts.memberId()))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String conversationId = objectMapper.readTree(conversation).get("id").asText();
        mockMvc.perform(post("/api/v1/messaging/conversations/{id}/messages", conversationId)
                        .header("Authorization", bearer(accounts.adminToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("clientMessageId", UUID.randomUUID(), "content", "拉黑前合规记录"))))
                .andExpect(status().isCreated());

        mockMvc.perform(put("/api/v1/organization/contacts/{userId}/preference", accounts.memberId())
                        .header("Authorization", bearer(accounts.adminToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"favorite\":false,\"blocked\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.blocked").value(true));
        mockMvc.perform(post("/api/v1/messaging/conversations/{id}/messages", conversationId)
                        .header("Authorization", bearer(accounts.adminToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("clientMessageId", UUID.randomUUID(), "content", "应拒绝"))))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/messaging/conversations/{id}/messages", conversationId)
                        .header("Authorization", bearer(accounts.memberToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("clientMessageId", UUID.randomUUID(), "content", "反向也拒绝"))))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/messaging/conversations/{id}/messages", conversationId)
                        .header("Authorization", bearer(accounts.memberToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].content").value("拉黑前合规记录"));
        mockMvc.perform(get("/api/v1/messaging/conversations").header("Authorization", bearer(accounts.adminToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].peerMemberType").value("EXTERNAL"))
                .andExpect(jsonPath("$[0].peerExternalOrganization").value("供应商乙"))
                .andExpect(jsonPath("$[0].peerBlocked").value(true));
    }

    @Test
    void websocketTicketDeliversRealtimeMessageAndCannotBeReused() throws Exception {
        Accounts accounts = accounts("api-message-realtime");
        String conversation = mockMvc.perform(post("/api/v1/messaging/conversations")
                        .header("Authorization", bearer(accounts.adminToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("peerUserId", accounts.memberId()))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String conversationId = objectMapper.readTree(conversation).get("id").asText();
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

        String sent = mockMvc.perform(post("/api/v1/messaging/conversations/{id}/messages", conversationId)
                        .header("Authorization", bearer(accounts.adminToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("clientMessageId", UUID.randomUUID(), "content", "实时推送"))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String messageId = objectMapper.readTree(sent).get("id").asText();
        JsonNode event = objectMapper.readTree(events.poll(10, TimeUnit.SECONDS));
        assertThat(event.get("type").asText()).isEqualTo("message.created");
        assertThat(event.get("payload").get("content").asText()).isEqualTo("实时推送");
        mockMvc.perform(patch("/api/v1/messaging/conversations/{id}/messages/{messageId}", conversationId, messageId)
                        .header("Authorization", bearer(accounts.adminToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"实时编辑\"}"))
                .andExpect(status().isOk());
        event = objectMapper.readTree(events.poll(10, TimeUnit.SECONDS));
        assertThat(event.get("type").asText()).isEqualTo("message.updated");
        assertThat(event.get("payload").get("content").asText()).isEqualTo("实时编辑");
        mockMvc.perform(post("/api/v1/messaging/conversations/{id}/messages/{messageId}/recall", conversationId,
                        messageId).header("Authorization", bearer(accounts.adminToken())))
                .andExpect(status().isOk());
        event = objectMapper.readTree(events.poll(10, TimeUnit.SECONDS));
        assertThat(event.get("type").asText()).isEqualTo("message.recalled");
        assertThat(event.get("payload").get("recalledAt")).isNotNull();
        session.close(CloseStatus.NORMAL);

        assertThatThrownByTicketReuse(client, ticket);
    }

    @Test
    void disablingUserClosesExistingRealtimeConnection() throws Exception {
        Accounts accounts = accounts("api-message-disable");
        String ticketResponse = mockMvc.perform(post("/api/v1/messaging/realtime-ticket")
                        .header("Authorization", bearer(accounts.memberToken())))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String ticket = objectMapper.readTree(ticketResponse).get("ticket").asText();
        ArrayBlockingQueue<CloseStatus> closes = new ArrayBlockingQueue<>(1);
        AtomicReference<WebSocketSession> opened = new AtomicReference<>();
        StandardWebSocketClient client = new StandardWebSocketClient();
        opened.set(client.execute(new TextWebSocketHandler() {
            @Override
            public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
                closes.offer(status);
            }
        }, new WebSocketHttpHeaders(), URI.create("ws://127.0.0.1:" + port + "/ws/chat?ticket=" + ticket))
                .get(10, TimeUnit.SECONDS));

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .delete("/api/v1/identity/users/{id}", accounts.memberId())
                        .header("Authorization", bearer(accounts.adminToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"安全停用账号并撤销实时连接\",\"confirmation\":\"DEACTIVATE_ACCOUNT\"}"))
                .andExpect(status().isNoContent());

        CloseStatus closeStatus = closes.poll(10, TimeUnit.SECONDS);
        assertThat(closeStatus).isNotNull();
        assertThat(closeStatus.getCode()).isEqualTo(CloseStatus.POLICY_VIOLATION.getCode());
        assertThat(opened.get().isOpen()).isFalse();
    }

    @Test
    void chatPageUsesLoginAndSafeTextRendering() throws Exception {
        mockMvc.perform(get("/chat")).andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .forwardedUrl("/chat/index.html"));
        String body = mockMvc.perform(get("/chat/index.html")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(body).contains("企业代码", "current-password", "bubble.textContent=message.content",
                        "sessionStorage", "while(true)", "device-challenges", "verifyDeviceButton",
                        "新设备验证码", "deviceVerificationCode').onkeydown", "message.messageType==='VOICE'",
                        "Web 不提供录音", "authorizedFileBlob({id:message.fileId},'PREVIEW')",
                        "function stopVoicePlayback()", "URL.revokeObjectURL", "stopVoicePlayback();state.active")
                .doesNotContain("localStorage", "Bearer eyJ", "accessToken value=");
    }

    @Test
    void messageContextIsTenantBoundAndDoesNotReadTheConversation() throws Exception {
        Accounts local = accounts("context-direct");
        Accounts foreign = accounts("context-foreign");
        String conversation = mockMvc.perform(post("/api/v1/messaging/conversations")
                        .header("Authorization", bearer(local.adminToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("peerUserId", local.memberId()))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String id = objectMapper.readTree(conversation).get("id").asText();
        String sent = mockMvc.perform(post("/api/v1/messaging/conversations/{id}/messages", id)
                        .header("Authorization", bearer(local.adminToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("clientMessageId", UUID.randomUUID(), "content", "定位测试"))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String message = objectMapper.readTree(sent).get("id").asText();
        String path = "/api/v1/messaging/conversations/{id}/messages/{messageId}/context";
        mockMvc.perform(get(path, id, message).header("Authorization", bearer(local.memberToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(message));
        mockMvc.perform(get(path, id, message).header("Authorization", bearer(foreign.memberToken())))
                .andExpect(status().isNotFound());
        mockMvc.perform(get(path, id, UUID.randomUUID()).header("Authorization", bearer(local.memberToken())))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/messaging/search").param("conversationId", id).param("query", "定位")
                        .header("Authorization", bearer(local.memberToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].messageId").value(message));
        mockMvc.perform(get("/api/v1/messaging/search").param("conversationId", id).param("query", "定位")
                        .header("Authorization", bearer(foreign.memberToken())))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/messaging/conversations/{id}/messages/{message}/favorite", id, message)
                        .header("Authorization", bearer(local.memberToken())))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/messaging/favorites").param("conversationId", id)
                        .header("Authorization", bearer(local.memberToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].messageId").value(message));
        mockMvc.perform(get("/api/v1/messaging/favorites").param("conversationId", id)
                        .header("Authorization", bearer(foreign.memberToken())))
                .andExpect(status().isNotFound());
        jdbc.update("""
                INSERT INTO direct_messages(id, tenant_id, conversation_id, sender_user_id, client_message_id,
                    sequence, message_type, content)
                SELECT gen_random_uuid(), tenant_id, conversation_id, sender_user_id, gen_random_uuid(),
                    n, 'TEXT', 'fixture'
                FROM direct_messages CROSS JOIN generate_series(2, 10101) AS n
                WHERE id=? AND n NOT BETWEEN 9900 AND 9999
                """, UUID.fromString(message));
        UUID anchor = jdbc.queryForObject("SELECT id FROM direct_messages WHERE conversation_id=? AND sequence=10000",
                UUID.class, UUID.fromString(id));
        mockMvc.perform(get(path, id, anchor).header("Authorization", bearer(local.memberToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(61))
                .andExpect(jsonPath("$[0].sequence").value(9870))
                .andExpect(jsonPath("$[30].id").value(anchor.toString()))
                .andExpect(jsonPath("$[60].sequence").value(10030));
        assertThat(jdbc.queryForObject("SELECT last_read_sequence FROM direct_conversation_members "
                + "WHERE conversation_id=? AND user_id=?", Long.class, UUID.fromString(id), local.memberId())).isZero();
    }

    private void assertThatThrownByTicketReuse(StandardWebSocketClient client, String ticket) {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> client.execute(new TextWebSocketHandler() { },
                        new WebSocketHttpHeaders(), URI.create("ws://127.0.0.1:" + port + "/ws/chat?ticket=" + ticket))
                .get(5, TimeUnit.SECONDS)).isInstanceOf(Exception.class);
    }

    private Accounts accounts(String tenantCode) throws Exception {
        mockMvc.perform(post("/api/v1/identity/bootstrap").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("tenantCode", tenantCode, "tenantName", tenantCode, "username", "admin",
                                "displayName", "管理员", "password", "strong-password-1"))))
                .andExpect(status().isCreated());
        String adminToken = login(tenantCode, "admin", "strong-password-1");
        String member = mockMvc.perform(post("/api/v1/identity/users")
                        .header("Authorization", bearer(adminToken)).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", "member", "displayName", "成员",
                                "password", "strong-password-2"))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return new Accounts(adminToken, login(tenantCode, "member", "strong-password-2"),
                UUID.fromString(objectMapper.readTree(member).get("id").asText()));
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

    private record Accounts(String adminToken, String memberToken, UUID memberId) { }
}
