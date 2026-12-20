package com.haochat.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "management.health.redis.enabled=false")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class IdentityLifecycleApiTest {
    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.7-alpine");

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired IdentityService identityService;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void clean() {
        for (String table : new String[] {"identity_lifecycle_commands", "account_handoffs", "device_verification_challenges",
                "identity_verification_challenges",
                "file_access_tickets", "file_permissions", "file_versions", "stored_files", "tenant_file_policies",
                "in_app_notifications", "group_announcement_confirmations", "group_announcements",
                "group_message_mentions", "group_messages", "group_members", "group_chats", "conversation_preferences",
                "realtime_connection_tickets", "direct_messages", "direct_conversation_members", "direct_conversations",
                "organization_role_assignments", "organization_role_permissions", "organization_roles",
                "department_memberships", "positions", "departments", "audit_events", "auth_sessions",
                "account_devices", "invitations", "users", "login_attempts", "tenants"}) {
            jdbc.execute("DELETE FROM " + table);
        }
    }

    @Test
    void publicPolicyInvitationAndVerificationEndpointsRemainScoped() throws Exception {
        Accounts a = accounts("api-auth-a");
        Accounts b = accounts("api-auth-b");
        identityService.updateLoginPolicy(a.admin(), true, true, false, true, false, "policy");

        mockMvc.perform(get("/api/v1/identity/login-policy/{tenant}", "api-auth-a"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.emailCodeEnabled").value(true))
                .andExpect(jsonPath("$.phoneCodeEnabled").value(false));
        String invitation = mockMvc.perform(post("/api/v1/identity/admin/invitations")
                        .header("Authorization", bearer(a.adminToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"joined\",\"displayName\":\"受邀成员\",\"email\":\"joined@example.com\",\"phone\":null,\"expiresInHours\":24,\"maxUses\":1}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.token").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        String token = objectMapper.readTree(invitation).get("token").asText();
        mockMvc.perform(get("/api/v1/identity/invitations/{token}", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.tenantCode").value("api-auth-a"));
        mockMvc.perform(post("/api/v1/identity/invitations/{token}/accept", token)
                        .header("X-HaoChat-Device-Id", "device_identifier_9911")
                        .header("X-HaoChat-Device-Name", "测试手机")
                        .header("X-HaoChat-Device-Platform", "ANDROID")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":null,\"displayName\":null,\"password\":\"strong-password-3\",\"email\":null,\"phone\":null}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.displayName").value("受邀成员"));
        mockMvc.perform(get("/api/v1/identity/admin/invitations")
                        .header("Authorization", bearer(b.adminToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void securityDefaultsToAuthenticationWhilePublicIdentityAndProbeEndpointsRemainAvailable() throws Exception {
        mockMvc.perform(get("/api/v1/identity/me").header("X-Request-Id", "security-negative-001"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"))
                .andExpect(jsonPath("$.requestId").value("security-negative-001"));
        mockMvc.perform(get("/api/v1/groups"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));
        mockMvc.perform(post("/api/v1/system/echo").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"public-probe\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("public-probe"));
        mockMvc.perform(post("/api/v1/identity/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantCode\":\"missing\",\"username\":\"nobody\",\"password\":\"bad\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void deviceEndpointsHideOtherUsersAndDisableInvalidatesAccessAndRefresh() throws Exception {
        Accounts a = accounts("api-life-a");
        Accounts b = accounts("api-life-b");
        UUID ownDevice = deviceForToken(a.adminToken());
        UUID otherTenantDevice = deviceForToken(b.adminToken());

        mockMvc.perform(get("/api/v1/identity/devices").header("Authorization", bearer(a.adminToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].activeSessionCount").value(1));
        mockMvc.perform(get("/api/v1/identity/me").header("Authorization", bearer(a.adminToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.tenantCode").value("api-life-a"))
                .andExpect(jsonPath("$.tenantName").value("api-life-a"))
                .andExpect(jsonPath("$.username").value("admin"))
                .andExpect(jsonPath("$.deviceName").isNotEmpty())
                .andExpect(jsonPath("$.devicePlatform").value("COMPATIBLE"));
        mockMvc.perform(post("/api/v1/identity/devices/{id}/remote-logout", otherTenantDevice)
                        .header("Authorization", bearer(a.adminToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmation\":\"REMOTE_LOGOUT\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(patch("/api/v1/identity/devices/{id}", ownDevice)
                        .header("Authorization", bearer(a.adminToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"disabled\":true,\"confirmation\":\"WRONG\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(patch("/api/v1/identity/devices/{id}", ownDevice)
                        .header("Authorization", bearer(a.adminToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"disabled\":true,\"confirmation\":\"DISABLE_DEVICE\"}"))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/identity/me").header("Authorization", bearer(a.adminToken())))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/identity/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + a.adminRefresh() + "\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void lifecycleRequiresAdminAndHidesCrossTenantTargets() throws Exception {
        Accounts a = accounts("api-scope-a");
        Accounts b = accounts("api-scope-b");
        IdentityService.UserResult member = identityService.createUser(a.admin(), "member", "普通成员",
                "strong-password-2", "create");
        String memberToken = login("api-scope-a", "member", "strong-password-2").get("accessToken").asText();

        mockMvc.perform(get("/api/v1/identity/lifecycle/users").header("Authorization", bearer(memberToken)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/identity/lifecycle/users/{id}/role", member.id())
                        .header("Authorization", bearer(memberToken)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"TENANT_ADMIN\",\"confirmation\":\"GRANT_TENANT_ADMIN\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/identity/lifecycle/users/{id}/role", member.id())
                        .header("Authorization", bearer(a.adminToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"TENANT_ADMIN\",\"confirmation\":\"GRANT_TENANT_ADMIN\"}"))
                .andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT role FROM users WHERE id = ?", String.class, member.id()))
                .isEqualTo("TENANT_ADMIN");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM auth_sessions WHERE access_token_hash = ? AND revoked_at IS NULL",
                Integer.class, TokenHasher.sha256(memberToken))).isZero();
        mockMvc.perform(post("/api/v1/identity/lifecycle/users/{id}/transitions", b.admin().userId())
                        .header("Authorization", bearer(a.adminToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"FREEZE\",\"reason\":\"安全调查\",\"confirmation\":\"FREEZE_ACCOUNT\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/identity/lifecycle/users/{id}/transitions", member.id())
                        .header("Authorization", bearer(a.adminToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"FREEZE\",\"reason\":\"安全调查\",\"confirmation\":\"FREEZE_ACCOUNT\","
                                + "\"idempotencyKey\":\"mobile-freeze-1\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/identity/lifecycle/users/{id}/transitions", member.id())
                        .header("Authorization", bearer(a.adminToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"FREEZE\",\"reason\":\"安全调查\",\"confirmation\":\"FREEZE_ACCOUNT\","
                                + "\"idempotencyKey\":\"mobile-freeze-1\"}"))
                .andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE event_type='USER_FROZEN' "
                + "AND target_id=?", Integer.class, member.id().toString())).isEqualTo(1);
        mockMvc.perform(post("/api/v1/identity/lifecycle/users/{id}/transitions", member.id())
                        .header("Authorization", bearer(a.adminToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"TERMINATE\",\"reason\":\"不同请求\","
                                + "\"confirmation\":\"TERMINATE_ACCOUNT\",\"idempotencyKey\":\"mobile-freeze-1\"}"))
                .andExpect(status().isConflict());
        mockMvc.perform(get("/api/v1/identity/me").header("Authorization", bearer(memberToken)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void repeatedLoginOnSameDeviceInvalidatesBothOldTokensAndKeepsOneVisibleSession() throws Exception {
        IdentityService.BootstrapResult bootstrap = identityService.bootstrap("api-session-one", "会话企业", "admin",
                "管理员", "strong-password-1", "bootstrap-session");
        JsonNode first = login("api-session-one", "admin", "strong-password-1");
        JsonNode latest = login("api-session-one", "admin", "strong-password-1");

        mockMvc.perform(get("/api/v1/identity/me").header("Authorization", bearer(first.get("accessToken").asText())))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/identity/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + first.get("refreshToken").asText() + "\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/identity/me").header("Authorization", bearer(latest.get("accessToken").asText())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.tenantCode").value("api-session-one"))
                .andExpect(jsonPath("$.username").value("admin"));
        mockMvc.perform(get("/api/v1/identity/devices")
                        .header("Authorization", bearer(latest.get("accessToken").asText())))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].current").value(true))
                .andExpect(jsonPath("$[0].activeSessionCount").value(1));

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM auth_sessions WHERE tenant_id = ? AND user_id = ? "
                + "AND revoked_at IS NULL", Integer.class, bootstrap.tenantId(), bootstrap.userId())).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE tenant_id = ? "
                + "AND event_type = 'LOGIN_SUCCEEDED' AND device_id IS NOT NULL AND session_id IS NOT NULL",
                Integer.class, bootstrap.tenantId())).isEqualTo(2);
    }

    private Accounts accounts(String tenantCode) throws Exception {
        IdentityService.BootstrapResult bootstrap = identityService.bootstrap(tenantCode, tenantCode, "admin",
                "管理员", "strong-password-1", "bootstrap");
        JsonNode login = login(tenantCode, "admin", "strong-password-1");
        return new Accounts(new AuthPrincipal(bootstrap.tenantId(), bootstrap.userId(), "admin", "管理员",
                "TENANT_ADMIN"), login.get("accessToken").asText(), login.get("refreshToken").asText());
    }

    private JsonNode login(String tenantCode, String username, String password) throws Exception {
        String response = mockMvc.perform(post("/api/v1/identity/login").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(java.util.Map.of("tenantCode", tenantCode,
                                "username", username, "password", password))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response);
    }

    private UUID deviceForToken(String accessToken) {
        return jdbc.queryForObject("SELECT device_id FROM auth_sessions WHERE access_token_hash = ?", UUID.class,
                TokenHasher.sha256(accessToken));
    }

    private String bearer(String token) { return "Bearer " + token; }

    private record Accounts(AuthPrincipal admin, String adminToken, String adminRefresh) { }
}
