package com.haochat.governance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.haochat.identity.AuthPrincipal;
import com.haochat.identity.IdentityService;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "management.health.redis.enabled=false")
@ActiveProfiles("test")
class GovernanceFlowTest {
    @Container @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.7-alpine");
    @Autowired IdentityService identity;
    @Autowired GovernanceService service;
    @Autowired JdbcTemplate jdbc;

    @Test
    void threeAdministrationDomainsFailClosedAndNeverExposeBusinessContent() {
        Users users = users("governance-domains-" + UUID.randomUUID());
        assertThat(service.enterpriseDashboard(users.owner()).domain()).isEqualTo("ENTERPRISE");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> service.enterpriseDashboard(users.member())).getStatusCode().value()).isEqualTo(403);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> service.platformDashboard(users.owner())).getStatusCode().value()).isEqualTo(403);
        grant(users.platform(), "PLATFORM_OPERATOR");
        grant(users.operations(), "OPERATIONS");
        grant(users.security(), "SECURITY_AUDITOR");
        assertThat(service.platformDashboard(users.platform()).domain()).isEqualTo("PLATFORM");
        assertThat(service.operationsDashboard(users.operations()).domain()).isEqualTo("OPERATIONS");
        assertThat(service.operationsDashboard(users.security()).domain()).isEqualTo("OPERATIONS");
        assertThat(service.tenants(users.platform())).allSatisfy(tenant -> {
            assertThat(tenant.code()).isNotBlank();
            assertThat(tenant.userCount()).isPositive();
        });
        assertThat(GovernanceService.TenantSummary.class.getRecordComponents())
                .extracting(java.lang.reflect.RecordComponent::getName)
                .doesNotContain("message", "content", "file", "password", "token");
    }

    @Test
    void featureFlagResolutionIsRestrictiveExpiresAndAuditsEveryChange() {
        Users users = users("governance-flags-" + UUID.randomUUID());
        grant(users.platform(), "PLATFORM_OPERATOR");
        service.upsertFeatureFlag(users.platform(), "files.external-share", "PLATFORM", null, null, true,
                "平台安全负责人", "平台默认开启", null, null, "flag-platform");
        service.upsertFeatureFlag(users.platform(), "files.external-share", "TENANT", users.owner().tenantId(), null,
                false, "企业安全负责人", "企业禁止外发", null, Instant.now().plusSeconds(3600), "flag-tenant");
        GovernanceService.FlagResolution resolution = service.resolveFlag(users.member(), "files.external-share");
        assertThat(resolution.enabled()).isFalse();
        assertThat(resolution.sources()).contains("PLATFORM:true", "TENANT:false");
        assertThat(resolution.reason()).isEqualTo("企业禁止外发");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM feature_flag_changes WHERE request_id IN "
                + "('flag-platform','flag-tenant')", Integer.class)).isEqualTo(2);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> service.upsertFeatureFlag(users.member(), "bad.flag", "PLATFORM", null, null, true,
                        "越权", "越权", null, null, "bad")).getStatusCode().value()).isEqualTo(403);
    }

    @Test
    void highRiskActionsRequireConfirmationAndAlertsAreDeduplicated() {
        Users users = users("governance-risk-" + UUID.randomUUID());
        Users target = users("governance-risk-target-" + UUID.randomUUID());
        grant(users.platform(), "PLATFORM_OPERATOR");
        grant(users.operations(), "OPERATIONS");
        grant(users.security(), "SECURITY_AUDITOR");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> service.updateTenantStatus(users.platform(), target.owner().tenantId(), "SUSPENDED", "风险处置",
                        "WRONG", "tenant-bad")).getStatusCode().value()).isEqualTo(400);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> service.updateTenantStatus(users.platform(), users.owner().tenantId(), "SUSPENDED", "误停自己",
                        "CONFIRM_TENANT_STATUS_CHANGE", "tenant-self")).getReason())
                .contains("不能停用当前平台运营所属企业");
        service.updateTenantStatus(users.platform(), target.owner().tenantId(), "SUSPENDED", "检测到账号泄露",
                "CONFIRM_TENANT_STATUS_CHANGE", "tenant-suspend");
        GovernanceService.TemporaryAccess access = service.createTemporaryAccess(users.operations(),
                target.owner().tenantId(), "INC-2026-001", "调查异常登录", 30, "CONFIRM_METADATA_ACCESS",
                "temporary-access");
        assertThat(access.metadataOnly()).isTrue();
        assertThat(access.expiresAt()).isAfter(Instant.now());
        var firstScan = service.scanAlerts(users.security(), "scan-one");
        assertThat(firstScan).extracting(GovernanceService.RiskAlert::type)
                .contains("PLATFORM_TENANT_STATUS_CHANGED", "TEMPORARY_TENANT_METADATA_ACCESS_GRANTED");
        int firstCount = service.alerts(users.security(), null).getFirst().occurrenceCount();
        service.scanAlerts(users.security(), "scan-two");
        GovernanceService.RiskAlert alert = service.alerts(users.security(), null).getFirst();
        assertThat(alert.occurrenceCount()).isEqualTo(firstCount);
        assertThat(alert.summary()).doesNotContain("password", "token", "正文");
        String alertKey = "mobile-alert-command-1";
        assertThat(service.handleAlert(users.security(), alert.id(), "RESOLVED", "已完成账号隔离",
                "CONFIRM_ALERT_HANDLING", alertKey, "alert-resolved").status()).isEqualTo("RESOLVED");
        assertThat(service.handleAlert(users.security(), alert.id(), "RESOLVED", "已完成账号隔离",
                "CONFIRM_ALERT_HANDLING", alertKey, "alert-resolved-retry").status()).isEqualTo("RESOLVED");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE event_type='RISK_ALERT_HANDLED' "
                + "AND target_id=?", Integer.class, alert.id().toString())).isEqualTo(1);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> service.handleAlert(users.operations(), alert.id(), "RESOLVED", "越权关闭",
                        "CONFIRM_ALERT_HANDLING", "wrong-role")).getStatusCode().value()).isEqualTo(403);
    }

    @Test
    void thresholdAlertsUseAuditMetadataAndCountEachEvidenceOnce() {
        Users users = users("governance-thresholds-" + UUID.randomUUID());
        grant(users.security(), "SECURITY_AUDITOR");
        for (int index = 0; index < 5; index++) insertAudit(users.owner().tenantId(), null, "LOGIN_FAILED",
                "USER", "target-user", "{}");
        for (int index = 0; index < 10; index++) insertAudit(users.owner().tenantId(), users.member().userId(),
                "FILE_DOWNLOAD", "FILE", UUID.randomUUID().toString(), "{}");
        for (int index = 0; index < 4; index++) insertAudit(users.owner().tenantId(), users.member().userId(),
                "MESSAGE_FORWARDED", "DIRECT", UUID.randomUUID().toString(), "{\"sourceCount\":5}");

        var alerts = service.scanAlerts(users.security(), "threshold-one");
        assertThat(alerts).extracting(GovernanceService.RiskAlert::type)
                .contains("ABNORMAL_LOGIN_ATTEMPTS", "BULK_FILE_DOWNLOAD", "HIGH_VOLUME_MESSAGE_FORWARD");
        int evidence = jdbc.queryForObject("SELECT COUNT(*) FROM risk_alert_evidence", Integer.class);
        service.scanAlerts(users.security(), "threshold-two");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM risk_alert_evidence", Integer.class)).isEqualTo(evidence);
        assertThat(service.alerts(users.security(), null)).allSatisfy(alert ->
                assertThat(alert.summary()).doesNotContain("target-user", "password", "token", "正文"));
    }

    @Test
    void governanceRolesRequireOperatorCannotSelfElevateAndPreserveLastOperator() {
        Users users = users("governance-roles-" + UUID.randomUUID());
        assertThat(service.bootstrapPlatformOperator(users.owner(), "首个平台运营初始化", "bootstrap-role")
                .platformOperator()).isTrue();
        assertThat(assertThrows(ResponseStatusException.class,
                () -> service.bootstrapPlatformOperator(users.member(), "越权初始化", "bad-bootstrap"))
                .getStatusCode().value()).isEqualTo(403);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> service.grantRole(users.owner(), users.owner().userId(), "SECURITY_AUDITOR", "自授权",
                        null, "CONFIRM_GOVERNANCE_ROLE_CHANGE", "self-grant")).getStatusCode().value())
                .isEqualTo(400);
        GovernanceService.GovernanceUser granted = service.grantRole(users.owner(), users.security().userId(),
                "SECURITY_AUDITOR", "轮值\"安全审计\"", Instant.now().plusSeconds(3600),
                "CONFIRM_GOVERNANCE_ROLE_CHANGE", "grant-security");
        assertThat(granted.roles()).containsExactly("SECURITY_AUDITOR");
        assertThat(service.access(users.security()).securityAuditor()).isTrue();
        assertThat(assertThrows(ResponseStatusException.class,
                () -> service.revokeRole(users.owner(), users.owner().userId(), "PLATFORM_OPERATOR", "最后角色",
                        "CONFIRM_GOVERNANCE_ROLE_CHANGE", "last-operator")).getStatusCode().value()).isEqualTo(400);
        assertThat(service.revokeRole(users.owner(), users.security().userId(), "SECURITY_AUDITOR", "轮值结束",
                "CONFIRM_GOVERNANCE_ROLE_CHANGE", "revoke-security").roles()).isEmpty();
        assertThat(jdbc.queryForObject("SELECT metadata->>'reason' FROM audit_events "
                + "WHERE request_id = 'grant-security'", String.class)).isEqualTo("轮值\"安全审计\"");
    }

    private Users users(String tenantCode) {
        IdentityService.BootstrapResult bootstrap = identity.bootstrap(tenantCode, tenantCode, "owner", "企业管理员",
                "strong-password-1", "bootstrap");
        AuthPrincipal owner = principal(bootstrap.tenantId(), bootstrap.userId(), "owner", "企业管理员", "TENANT_ADMIN");
        return new Users(owner, create(owner, "member", "普通成员"), create(owner, "platform", "平台运营"),
                create(owner, "operations", "运维人员"), create(owner, "security", "安全审计"));
    }
    private AuthPrincipal create(AuthPrincipal owner, String username, String name) {
        IdentityService.UserResult user = identity.createUser(owner, username, name, "strong-password-2", "create");
        return principal(owner.tenantId(), user.id(), username, name, user.role());
    }
    private AuthPrincipal principal(UUID tenantId, UUID userId, String username, String name, String role) {
        return new AuthPrincipal(tenantId, userId, username, name, role);
    }
    private void grant(AuthPrincipal user, String role) {
        jdbc.update("INSERT INTO governance_role_assignments (id, user_id, role_code, granted_by, reason) "
                + "VALUES (?, ?, ?, ?, '测试授权')", UUID.randomUUID(), user.userId(), role, user.userId());
    }
    private void insertAudit(UUID tenantId, UUID actorId, String event, String targetType, String targetId,
            String metadata) {
        jdbc.update("INSERT INTO audit_events (id, tenant_id, actor_user_id, event_type, target_type, target_id, "
                + "metadata) VALUES (?, ?, ?, ?, ?, ?, ?::jsonb)", UUID.randomUUID(), tenantId, actorId, event,
                targetType, targetId, metadata);
    }
    private record Users(AuthPrincipal owner, AuthPrincipal member, AuthPrincipal platform,
            AuthPrincipal operations, AuthPrincipal security) { }
}
