package com.haochat.governance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haochat.identity.AuthPrincipal;
import com.haochat.identity.IdentityService;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "management.health.redis.enabled=false")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GovernanceApiTest {
    @Container @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.7-alpine");

    @Autowired MockMvc mockMvc;
    @Autowired IdentityService identity;
    @Autowired JdbcTemplate jdbc;

    @Test
    void webEntrypointsExistButBusinessApisRemainRoleIsolated() throws Exception {
        Accounts accounts = accounts("governance-api-" + UUID.randomUUID());

        mockMvc.perform(get("/admin/enterprise"))
                .andExpect(status().isOk())
                .andExpect(forwardedUrl("/admin/governance.html"));
        mockMvc.perform(get("/admin/platform"))
                .andExpect(status().isOk())
                .andExpect(forwardedUrl("/admin/governance.html"));
        mockMvc.perform(get("/admin/operations"))
                .andExpect(status().isOk())
                .andExpect(forwardedUrl("/admin/governance.html"));
        mockMvc.perform(get("/admin/governance.html"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("id=\"operations\"")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("/assets/haochat-design.css")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "ownTenant=tenant.id===state.me.tenantId")));
        mockMvc.perform(get("/assets/enterprise-policy.js"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("setupEnterprisePolicies")));
        mockMvc.perform(get("/assets/admin-session.js"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("bindAdminPage")));
        for (String page : java.util.List.of("organization", "governance", "open-platform")) {
            mockMvc.perform(get("/admin/" + page + ".html"))
                    .andExpect(status().isOk())
                    .andExpect(content().string(org.hamcrest.Matchers.containsString("/assets/admin-session.js")));
        }
        mockMvc.perform(get("/assets/governance-workspace.js"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("createGovernanceWorkspace")));
        mockMvc.perform(get("/admin/governance.html"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("id=\"roleSearch\"")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("id=\"alertStatus\"")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("/assets/governance-workspace.js")));
        mockMvc.perform(get("/assets/haochat-design.css"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/css"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("--hc-primary")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("prefers-color-scheme")));

        mockMvc.perform(get("/api/v1/admin/access"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/admin/access").header("Authorization", bearer(accounts.memberToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enterpriseAdmin").value(false))
                .andExpect(jsonPath("$.platformOperator").value(false))
                .andExpect(jsonPath("$.operations").value(false))
                .andExpect(jsonPath("$.securityAuditor").value(false));
        mockMvc.perform(get("/api/v1/admin/enterprise/dashboard")
                        .header("Authorization", bearer(accounts.memberToken())))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/admin/platform/dashboard")
                        .header("Authorization", bearer(accounts.adminToken())))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/admin/operations/dashboard")
                        .header("Authorization", bearer(accounts.platformToken())))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/admin/enterprise/dashboard")
                        .header("Authorization", bearer(accounts.adminToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.domain").value("ENTERPRISE"));
        mockMvc.perform(get("/api/v1/admin/platform/dashboard")
                        .header("Authorization", bearer(accounts.platformToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.domain").value("PLATFORM"));
        mockMvc.perform(get("/api/v1/admin/operations/dashboard")
                        .header("Authorization", bearer(accounts.operationsToken())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.domain").value("OPERATIONS"));
    }

    @Test
    void attendanceWorkspaceExistsAndRequiresAuthenticatedApis() throws Exception {
        mockMvc.perform(get("/attendance"))
                .andExpect(status().isOk())
                .andExpect(forwardedUrl("/attendance/index.html"));
        mockMvc.perform(get("/attendance/index.html"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("id=\"workspace\"")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("/assets/haochat-design.css")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("EXPORT_ATTENDANCE_REPORT")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("CANCEL_APPROVED_LEAVE")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("request!==state.reportRequest")))
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.anyOf(
                                org.hamcrest.Matchers.containsString("CONFIRM_ATTENDANCE_EXPORT"),
                                org.hamcrest.Matchers.containsString("CONFIRM_LEAVE_CANCELLATION")))));
        mockMvc.perform(get("/api/v1/attendance/leave-types"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/attendance/reports")
                        .param("scopeType", "ENTERPRISE")
                        .param("from", "2026-12-01").param("to", "2026-12-02"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void governanceRoleHttpApiEnforcesOperatorAndSelfModificationRules() throws Exception {
        Accounts accounts = accounts("governance-role-api-" + UUID.randomUUID());
        String grantBody = """
                {"reason":"安全轮值授权","confirmation":"CONFIRM_GOVERNANCE_ROLE_CHANGE"}
                """;
        String revokeBody = """
                {"reason":"安全轮值结束","confirmation":"CONFIRM_GOVERNANCE_ROLE_CHANGE"}
                """;
        String memberRoleUrl = "/api/v1/admin/platform/governance-users/" + accounts.memberId()
                + "/roles/SECURITY_AUDITOR";

        mockMvc.perform(put(memberRoleUrl)
                        .header("Authorization", bearer(accounts.memberToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(grantBody))
                .andExpect(status().isForbidden());
        mockMvc.perform(put(memberRoleUrl)
                        .header("Authorization", bearer(accounts.platformToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(grantBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(accounts.memberId().toString()))
                .andExpect(jsonPath("$.roles[0]").value("SECURITY_AUDITOR"));

        String selfRoleUrl = "/api/v1/admin/platform/governance-users/" + accounts.platformId()
                + "/roles/OPERATIONS";
        mockMvc.perform(put(selfRoleUrl)
                        .header("Authorization", bearer(accounts.platformToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(grantBody))
                .andExpect(status().isBadRequest());

        mockMvc.perform(delete(memberRoleUrl)
                        .header("Authorization", bearer(accounts.platformToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(revokeBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles").isEmpty());
    }

    @Test
    void mobileGovernanceSummariesRequireExactRoleAndTrustedNormalDeviceAndRemainRedacted() throws Exception {
        Accounts accounts = accounts("governance-mobile-" + UUID.randomUUID());

        mockMvc.perform(get("/api/v1/admin/access").header("Authorization", bearer(accounts.memberToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trustedDevice").value(true));
        mockMvc.perform(get("/api/v1/admin/platform/mobile-summary")
                        .header("Authorization", bearer(accounts.memberToken())))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/admin/operations/mobile-summary")
                        .header("Authorization", bearer(accounts.memberToken())))
                .andExpect(status().isForbidden());
        grant(accounts.memberId(), accounts.adminId(), "SECURITY_AUDITOR");
        mockMvc.perform(get("/api/v1/admin/operations/mobile-summary")
                        .header("Authorization", bearer(accounts.memberToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dashboard.domain").value("OPERATIONS"));
        mockMvc.perform(get("/api/v1/admin/operations/mobile-summary")
                        .header("Authorization", bearer(accounts.platformToken())))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/admin/platform/mobile-summary")
                        .header("Authorization", bearer(accounts.operationsToken())))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/admin/platform/mobile-summary")
                        .queryParam("page", "0").queryParam("size", "50")
                        .header("Authorization", bearer(accounts.platformToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dashboard.domain").value("PLATFORM"))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(50))
                .andExpect(jsonPath("$.tenants.length()").value(org.hamcrest.Matchers.lessThanOrEqualTo(50)));
        mockMvc.perform(get("/api/v1/admin/operations/mobile-summary")
                        .queryParam("page", "0").queryParam("size", "50")
                        .header("Authorization", bearer(accounts.operationsToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dashboard.domain").value("OPERATIONS"))
                .andExpect(jsonPath("$.riskAlerts.length()").value(org.hamcrest.Matchers.lessThanOrEqualTo(50)))
                .andExpect(jsonPath("$.auditEvents.length()").value(org.hamcrest.Matchers.lessThanOrEqualTo(50)))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.anyOf(
                        org.hamcrest.Matchers.containsString("clientSecret"),
                        org.hamcrest.Matchers.containsString("accessToken"),
                        org.hamcrest.Matchers.containsString("signingSecret"),
                        org.hamcrest.Matchers.containsString("sdp"),
                        org.hamcrest.Matchers.containsString("iceCandidate")))));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE event_type IN "
                + "('MOBILE_PLATFORM_SUMMARY_VIEWED','MOBILE_OPERATIONS_SUMMARY_VIEWED')", Integer.class))
                .isGreaterThanOrEqualTo(3);
        mockMvc.perform(get("/api/v1/admin/platform/mobile-summary").queryParam("page", "50")
                        .header("Authorization", bearer(accounts.platformToken())))
                .andExpect(status().isBadRequest());

        jdbc.update("UPDATE account_devices SET risk_status='NEW_DEVICE' WHERE user_id=?", accounts.platformId());
        mockMvc.perform(get("/api/v1/admin/platform/mobile-summary")
                        .header("Authorization", bearer(accounts.platformToken())))
                .andExpect(status().isForbidden());
    }

    @Test
    void integrationInventoryRequiresOperationsAndReturnsOnlySafeFields() throws Exception {
        Accounts accounts = accounts("config-" + UUID.randomUUID());
        String path = "/api/v1/admin/operations/integrations";
        mockMvc.perform(get(path)).andExpect(status().isUnauthorized());
        grant(accounts.memberId(), accounts.adminId(), "SECURITY_AUDITOR");
        for (String token : List.of(accounts.memberToken(), accounts.adminToken(), accounts.platformToken())) {
            mockMvc.perform(get(path).header("Authorization", bearer(token))).andExpect(status().isForbidden());
        }
        mockMvc.perform(get(path).header("Authorization", bearer(accounts.operationsToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$[0].name").value("RTC_CALL"))
                .andExpect(jsonPath("$[0].status").value("BLOCKED"))
                .andExpect(jsonPath("$[0].url").doesNotExist())
                .andExpect(jsonPath("$[0].token").doesNotExist())
                .andExpect(jsonPath("$[0].auditEvents").doesNotExist());
    }

    private Accounts accounts(String tenantCode) {
        IdentityService.BootstrapResult bootstrap = identity.bootstrap(tenantCode, tenantCode, "admin", "企业管理员",
                "strong-password-1", "bootstrap");
        AuthPrincipal admin = new AuthPrincipal(bootstrap.tenantId(), bootstrap.userId(), "admin", "企业管理员",
                "TENANT_ADMIN");
        IdentityService.UserResult member = identity.createUser(admin, "member", "普通成员", "strong-password-2",
                "member");
        IdentityService.UserResult platform = identity.createUser(admin, "platform", "平台运营", "strong-password-3",
                "platform");
        IdentityService.UserResult operations = identity.createUser(admin, "operations", "运维人员",
                "strong-password-4", "operations");
        grant(platform.id(), admin.userId(), "PLATFORM_OPERATOR");
        grant(operations.id(), admin.userId(), "OPERATIONS");
        return new Accounts(login(tenantCode, "admin", "strong-password-1"),
                login(tenantCode, "member", "strong-password-2"),
                login(tenantCode, "platform", "strong-password-3"),
                login(tenantCode, "operations", "strong-password-4"), member.id(), platform.id(), admin.userId());
    }

    private void grant(UUID userId, UUID grantedBy, String role) {
        jdbc.update("INSERT INTO governance_role_assignments (id, user_id, role_code, granted_by, reason) "
                + "VALUES (?, ?, ?, ?, 'API 权限测试')", UUID.randomUUID(), userId, role, grantedBy);
    }

    private String login(String tenant, String username, String password) {
        return identity.login(tenant, username, password, "login-" + username).tokens().accessToken();
    }

    private String bearer(String token) { return "Bearer " + token; }

    private record Accounts(String adminToken, String memberToken, String platformToken, String operationsToken,
            UUID memberId, UUID platformId, UUID adminId) { }
}
