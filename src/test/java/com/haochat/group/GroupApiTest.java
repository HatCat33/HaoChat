package com.haochat.group;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;
import java.nio.charset.StandardCharsets;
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
        jdbc.execute("DELETE FROM invitations");
        jdbc.execute("DELETE FROM users");
        jdbc.execute("DELETE FROM login_attempts");
        jdbc.execute("DELETE FROM tenants");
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
    void importantMessageRejectsSenderConfirmationAndHidesPendingMemberDetailsFromOrdinarySender() throws Exception {
        Accounts accounts = accounts("group-important-boundary");
        String groupId = createGroup(accounts);
        String sent = mockMvc.perform(post("/api/v1/groups/{id}/messages", groupId)
                        .header("Authorization", bearer(accounts.memberToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("clientMessageId", UUID.randomUUID(), "content", "成员发送的重要消息",
                                "important", true))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String messageId = objectMapper.readTree(sent).get("id").asText();

        mockMvc.perform(post("/api/v1/groups/{groupId}/messages/{messageId}/confirm", groupId, messageId)
                        .header("Authorization", bearer(accounts.memberToken())))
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

    private String createGroup(Accounts accounts) throws Exception {
        String response = mockMvc.perform(post("/api/v1/groups")
                        .header("Authorization", bearer(accounts.ownerToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", "实时群", "memberIds", List.of(accounts.memberId())))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("id").asText();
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
