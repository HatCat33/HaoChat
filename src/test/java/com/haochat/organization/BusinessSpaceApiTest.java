package com.haochat.organization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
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
class BusinessSpaceApiTest {
    @Container @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.7-alpine");
    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach void clean() {
        for (String table : new String[]{"business_space_join_requests", "business_space_members",
                "business_space_regions", "business_spaces", "audit_events", "auth_sessions", "invitations",
                "department_memberships", "positions", "departments", "users", "login_attempts", "tenants"}) {
            jdbc.execute("DELETE FROM " + table);
        }
    }

    @Test void approvalSpaceEnforcesManagerAndTenantBoundaries() throws Exception {
        Accounts first = accounts("space-a");
        Accounts second = accounts("space-b");
        String created = mockMvc.perform(post("/api/v1/organization/business-spaces")
                        .header("Authorization", bearer(first.adminToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", "华东业务空间", "description", "区域协作",
                                "visibility", "TENANT", "joinRule", "APPROVAL",
                                "administratorUserIds", java.util.List.of()))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.membershipStatus").value("MEMBER"))
                .andReturn().getResponse().getContentAsString();
        String spaceId = objectMapper.readTree(created).get("id").asText();
        mockMvc.perform(post("/api/v1/organization/business-spaces/{id}/join-requests", spaceId)
                        .header("Authorization", bearer(first.memberToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"参与华东项目\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.membershipStatus").value("PENDING"));
        mockMvc.perform(post("/api/v1/organization/business-spaces/{id}/join-requests", spaceId)
                        .header("Authorization", bearer(first.memberToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.membershipStatus").value("PENDING"));
        java.util.UUID requestId = jdbc.queryForObject(
                "SELECT id FROM business_space_join_requests WHERE space_id = ?::uuid",
                java.util.UUID.class, spaceId);
        mockMvc.perform(post("/api/v1/organization/business-spaces/{id}/join-requests/{requestId}/decision",
                        spaceId, requestId).header("Authorization", bearer(first.memberToken()))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"approve\":true}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/organization/business-spaces/{id}/join-requests/{requestId}/decision",
                        spaceId, requestId).header("Authorization", bearer(first.adminToken()))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"approve\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.pendingRequests").isEmpty());
        mockMvc.perform(get("/api/v1/organization/business-spaces")
                        .header("Authorization", bearer(first.memberToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].membershipStatus").value("MEMBER"));
        mockMvc.perform(get("/api/v1/organization/business-spaces")
                        .header("Authorization", bearer(second.adminToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        mockMvc.perform(post("/api/v1/organization/business-spaces/{id}/regions", spaceId)
                        .header("Authorization", bearer(second.adminToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"跨租户区域\",\"sortOrder\":1}"))
                .andExpect(status().isForbidden());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE event_type LIKE 'BUSINESS_SPACE_%'",
                Integer.class)).isGreaterThanOrEqualTo(3);
    }

    @Test void openInviteCancelLeaveAndDisabledRulesFormLifecycle() throws Exception {
        Accounts accounts = accounts("space-lifecycle");
        String openCreated = createSpace(accounts.adminToken(), "开放空间", "OPEN");
        String openId = objectMapper.readTree(openCreated).get("id").asText();
        mockMvc.perform(post("/api/v1/organization/business-spaces/{id}/join-requests", openId)
                        .header("Authorization", bearer(accounts.memberToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.membershipStatus").value("MEMBER"));
        mockMvc.perform(delete("/api/v1/organization/business-spaces/{id}/members/me", openId)
                        .header("Authorization", bearer(accounts.memberToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.membershipStatus").value("NONE"));

        String approvalCreated = createSpace(accounts.adminToken(), "审批空间", "APPROVAL");
        String approvalId = objectMapper.readTree(approvalCreated).get("id").asText();
        mockMvc.perform(post("/api/v1/organization/business-spaces/{id}/join-requests", approvalId)
                        .header("Authorization", bearer(accounts.memberToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.membershipStatus").value("PENDING"));
        mockMvc.perform(post("/api/v1/organization/business-spaces/{id}/join-requests/cancel", approvalId)
                        .header("Authorization", bearer(accounts.memberToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.membershipStatus").value("NONE"));

        String inviteCreated = createSpace(accounts.adminToken(), "邀请空间", "INVITE_ONLY");
        String inviteId = objectMapper.readTree(inviteCreated).get("id").asText();
        mockMvc.perform(post("/api/v1/organization/business-spaces/{id}/join-requests", inviteId)
                        .header("Authorization", bearer(accounts.memberToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/organization/business-spaces/{id}/members", inviteId)
                        .header("Authorization", bearer(accounts.adminToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("userIds", java.util.List.of(accounts.memberId())))))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/organization/business-spaces")
                        .header("Authorization", bearer(accounts.memberToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.id == '" + inviteId + "')].membershipStatus")
                        .value("MEMBER"));
        mockMvc.perform(post("/api/v1/organization/business-spaces/{id}/members", inviteId)
                        .header("Authorization", bearer(accounts.memberToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("userIds", java.util.List.of(accounts.memberId())))))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/v1/organization/business-spaces/{id}/members/me", inviteId)
                        .header("Authorization", bearer(accounts.adminToken())))
                .andExpect(status().isConflict());

        mockMvc.perform(put("/api/v1/organization/business-spaces/{id}", openId)
                        .header("Authorization", bearer(accounts.adminToken())).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", "开放空间", "description", "已停用", "visibility", "TENANT",
                                "joinRule", "OPEN", "status", "DISABLED", "administratorUserIds",
                                java.util.List.of()))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DISABLED"));
        mockMvc.perform(post("/api/v1/organization/business-spaces/{id}/join-requests", openId)
                        .header("Authorization", bearer(accounts.memberToken())).contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isConflict());
    }

    private String createSpace(String adminToken, String name, String joinRule) throws Exception {
        return mockMvc.perform(post("/api/v1/organization/business-spaces")
                        .header("Authorization", bearer(adminToken)).contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("name", name, "description", "", "visibility", "TENANT",
                                "joinRule", joinRule, "administratorUserIds", java.util.List.of()))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    }

    private Accounts accounts(String code) throws Exception {
        String admin = bootstrap(code, "admin", "管理员");
        var tenantId = jdbc.queryForObject("SELECT id FROM tenants WHERE tenant_code = ?", java.util.UUID.class, code);
        var memberId = java.util.UUID.randomUUID();
        jdbc.update("""
                INSERT INTO users (id, tenant_id, username, display_name, password_hash, status, role)
                SELECT ?, ?, 'member', '成员', password_hash, 'ACTIVE', 'MEMBER' FROM users
                WHERE tenant_id = ? AND username = 'admin'
                """, memberId, tenantId, tenantId);
        String member = login(code, "member");
        return new Accounts(admin, member, memberId);
    }

    private String bootstrap(String code, String username, String displayName) throws Exception {
        mockMvc.perform(post("/api/v1/identity/bootstrap").contentType(MediaType.APPLICATION_JSON).content(json(Map.of(
                "tenantCode", code, "tenantName", code, "username", username, "displayName", displayName,
                "password", "strong-password-1")))).andExpect(status().isCreated());
        return login(code, username);
    }
    private String login(String code, String username) throws Exception {
        String response = mockMvc.perform(post("/api/v1/identity/login").contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("tenantCode", code, "username", username, "password", "strong-password-1"))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("accessToken").asText();
    }
    private String json(Object value) throws Exception { return objectMapper.writeValueAsString(value); }
    private String bearer(String token) { return "Bearer " + token; }
    private record Accounts(String adminToken, String memberToken, java.util.UUID memberId) { }
}
