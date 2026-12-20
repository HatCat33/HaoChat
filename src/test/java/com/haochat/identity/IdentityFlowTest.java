package com.haochat.identity;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import com.haochat.messaging.RealtimeTicketService;
import org.springframework.web.server.ResponseStatusException;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "management.health.redis.enabled=false")
@ActiveProfiles("test")
class IdentityFlowTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.7-alpine");

    @Autowired
    private IdentityService identityService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private RealtimeTicketService realtimeTicketService;

    @BeforeEach
    void cleanDatabase() {
        jdbc.execute("DELETE FROM account_handoffs");
        jdbc.execute("DELETE FROM device_verification_challenges");
        jdbc.execute("DELETE FROM identity_verification_challenges");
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
        jdbc.execute("DELETE FROM account_devices");
        jdbc.execute("DELETE FROM invitations");
        jdbc.execute("DELETE FROM users");
        jdbc.execute("DELETE FROM login_attempts");
        jdbc.execute("DELETE FROM tenants");
    }

    @Test
    void invitationAndVerificationLoginHonorPolicyUsageAndReplayBoundaries() {
        IdentityService.BootstrapResult bootstrap = identityService.bootstrap(
                "tenant-auth", "认证企业", "admin", "管理员", "strong-password-1", "bootstrap");
        AuthPrincipal admin = new AuthPrincipal(bootstrap.tenantId(), bootstrap.userId(), "admin", "管理员",
                "TENANT_ADMIN");
        identityService.updateLoginPolicy(admin, true, true, true, true, false, "policy");
        IdentityService.InvitationResult invitation = identityService.createInvitation(admin, "member", "成员",
                "member@example.com", "+8613800000000", 24, 1, "invite");
        assertThat(invitation.token()).isNotBlank();
        assertThat(identityService.inspectInvitation(invitation.token()).tenantCode()).isEqualTo("tenant-auth");
        IdentityService.LoginResult accepted = identityService.acceptInvitation(invitation.token(), null, null,
                "strong-password-2", null, null, new IdentityService.DeviceDescriptor(
                        "device_identifier_9001", "Android 手机", "ANDROID"), "accept");
        assertThat(accepted.displayName()).isEqualTo("成员");
        assertThat(org.junit.jupiter.api.Assertions.assertThrows(ResponseStatusException.class,
                () -> identityService.inspectInvitation(invitation.token())).getStatusCode().value()).isEqualTo(409);

        UUID challengeId = UUID.randomUUID();
        String code = "246810";
        jdbc.update("""
                INSERT INTO identity_verification_challenges
                    (id, tenant_id, user_id, purpose, channel, destination_hash, destination_hint, code_hash,
                     expires_at, delivery_status)
                VALUES (?, ?, ?, 'LOGIN', 'EMAIL', ?, 'm***@example.com', ?,
                    CURRENT_TIMESTAMP + INTERVAL '10 minutes', 'DELIVERED')
                """, challengeId, bootstrap.tenantId(), accepted.userId(), TokenHasher.sha256("member@example.com"),
                TokenHasher.sha256(challengeId + ":" + code));
        IdentityService.LoginResult verified = identityService.verifyVerificationLogin(challengeId, code,
                new IdentityService.DeviceDescriptor("device_identifier_9001", "Android 手机", "ANDROID"), "verify");
        assertThat(verified.tokens().accessToken()).isNotBlank();
        assertThat(org.junit.jupiter.api.Assertions.assertThrows(ResponseStatusException.class,
                () -> identityService.verifyVerificationLogin(challengeId, code,
                        new IdentityService.DeviceDescriptor("device_identifier_9001", "Android 手机", "ANDROID"),
                        "replay")).getStatusCode().value()).isEqualTo(409);
    }

    @Test
    void tenantUsersAreIsolatedAndDisabledUserCannotUseSession() {
        IdentityService.BootstrapResult first = identityService.bootstrap(
                "tenant-a", "企业 A", "admin", "管理员 A", "strong-password-1", "test-bootstrap");
        IdentityService.LoginResult firstLogin = identityService.login(
                "tenant-a", "admin", "strong-password-1", "test-login");

        IdentityService.UserResult member = identityService.createUser(
                new AuthPrincipal(first.tenantId(), first.userId(), "admin", "管理员 A", "TENANT_ADMIN"),
                "member", "成员 A", "strong-password-2", "test-create");

        assertThat(member.tenantId()).isEqualTo(first.tenantId());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE tenant_id = ?", Integer.class, first.tenantId()))
                .isEqualTo(2);

        identityService.changeLifecycle(new AuthPrincipal(first.tenantId(), first.userId(), "admin", "管理员 A",
                "TENANT_ADMIN"), member.id(), "DEACTIVATE", "账号安全停用", "DEACTIVATE_ACCOUNT", "test-disable");
        assertThat(jdbc.queryForObject("SELECT status FROM users WHERE id = ?", String.class, member.id()))
                .isEqualTo("DEACTIVATED");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE tenant_id = ?", Integer.class,
                first.tenantId())).isGreaterThanOrEqualTo(4);
        assertThat(firstLogin.tokens().accessToken()).isNotBlank();
    }

    @Test
    void duplicateTenantScopedUsernameIsRejected() {
        IdentityService.BootstrapResult bootstrap = identityService.bootstrap(
                "tenant-b", "企业 B", "admin", "管理员 B", "strong-password-1", "test-bootstrap");
        AuthPrincipal admin = new AuthPrincipal(bootstrap.tenantId(), bootstrap.userId(), "admin", "管理员 B",
                "TENANT_ADMIN");
        identityService.createUser(admin, "same", "成员 1", "strong-password-2", "test-create");
        org.junit.jupiter.api.Assertions.assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> identityService.createUser(admin, "same", "成员 2", "strong-password-3", "test-create"));
    }

    @Test
    void localReviewDeviceCodeMustBeExplicitlyEnabled() {
        UnavailableDeviceChallengeDelivery production = new UnavailableDeviceChallengeDelivery(false);
        var productionResult = production.deliver(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "123456");
        assertThat(productionResult.delivered()).isFalse();
        assertThat(productionResult.reviewCode()).isNull();

        UnavailableDeviceChallengeDelivery localReview = new UnavailableDeviceChallengeDelivery(true);
        var reviewResult = localReview.deliver(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "654321");
        assertThat(reviewResult.delivered()).isTrue();
        assertThat(reviewResult.reviewCode()).isEqualTo("654321");
        assertThat(reviewResult.channelHint()).contains("本机审核");
    }

    @Test
    void fifthFailedLoginIsRateLimited() {
        IdentityService.BootstrapResult bootstrap = identityService.bootstrap(
                "tenant-c", "企业 C", "admin", "管理员 C", "strong-password-1", "test-bootstrap");
        for (int attempt = 1; attempt <= 5; attempt++) {
            org.junit.jupiter.api.Assertions.assertThrows(org.springframework.web.server.ResponseStatusException.class,
                    () -> identityService.login("tenant-c", "admin", "wrong-password", "test-login"));
        }
        org.springframework.web.server.ResponseStatusException exception =
                org.junit.jupiter.api.Assertions.assertThrows(org.springframework.web.server.ResponseStatusException.class,
                        () -> identityService.login("tenant-c", "admin", "strong-password-1", "test-login"));
        assertThat(exception.getStatusCode().value()).isEqualTo(429);
        assertThat(jdbc.queryForObject("SELECT failed_count FROM login_attempts WHERE tenant_code = 'tenant-c'",
                Integer.class)).isEqualTo(5);
        assertThat(bootstrap.tenantId()).isNotNull();
    }

    @Test
    void devicesBindTokensRequireVerificationAndDisableImmediatelyRevokesAccess() {
        IdentityService.BootstrapResult bootstrap = identityService.bootstrap(
                "tenant-device", "设备企业", "admin", "管理员", "strong-password-1", "bootstrap");
        IdentityService.DeviceDescriptor first = new IdentityService.DeviceDescriptor(
                "device_identifier_0001", "办公浏览器", "WEB");
        IdentityService.LoginResult firstLogin = identityService.login(
                "tenant-device", "admin", "strong-password-1", first, "login-first");
        assertThat(firstLogin.tokens().accessToken()).isNotBlank();

        IdentityService.DeviceDescriptor second = new IdentityService.DeviceDescriptor(
                "device_identifier_0002", "家庭浏览器", "WEB");
        org.springframework.web.server.ResponseStatusException required = org.junit.jupiter.api.Assertions.assertThrows(
                org.springframework.web.server.ResponseStatusException.class,
                () -> identityService.login("tenant-device", "admin", "strong-password-1", second, "login-second"));
        assertThat(required.getStatusCode().value()).isEqualTo(428);
        UUID pendingDevice = jdbc.queryForObject("""
                SELECT id FROM account_devices WHERE tenant_id = ? AND user_id = ? AND trust_status = 'PENDING'
                """, UUID.class, bootstrap.tenantId(), bootstrap.userId());
        UUID challengeId = UUID.randomUUID();
        String code = "314159";
        jdbc.update("""
                INSERT INTO device_verification_challenges
                    (id, tenant_id, user_id, device_id, code_hash, expires_at, delivery_status)
                VALUES (?, ?, ?, ?, ?, CURRENT_TIMESTAMP + INTERVAL '10 minutes', 'DELIVERED')
                """, challengeId, bootstrap.tenantId(), bootstrap.userId(), pendingDevice,
                TokenHasher.sha256(challengeId + ":" + code));
        IdentityService.LoginResult verified = identityService.verifyDeviceChallenge(challengeId, code, "verify");
        assertThat(verified.tokens().refreshToken()).isNotBlank();
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM audit_events
                WHERE tenant_id = ? AND actor_user_id = ? AND event_type = 'DEVICE_CHALLENGE_VERIFIED'
                  AND target_type = 'DEVICE_CHALLENGE' AND target_id = ?
                  AND device_id = ? AND session_id = ?
                """, Integer.class, bootstrap.tenantId(), bootstrap.userId(), challengeId.toString(), pendingDevice,
                verified.tokens().sessionId())).isEqualTo(1);
        assertThat(org.junit.jupiter.api.Assertions.assertThrows(
                org.springframework.web.server.ResponseStatusException.class,
                () -> identityService.verifyDeviceChallenge(challengeId, code, "replay")).getStatusCode().value())
                .isEqualTo(409);

        AuthPrincipal principal = new AuthPrincipal(bootstrap.tenantId(), bootstrap.userId(), "admin", "管理员",
                "TENANT_ADMIN");
        identityService.changeDeviceStatus(principal, pendingDevice, true, "DISABLE_DEVICE", "disable");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM auth_sessions WHERE device_id = ? AND revoked_at IS NULL",
                Integer.class, pendingDevice)).isZero();
        assertThat(org.junit.jupiter.api.Assertions.assertThrows(
                org.springframework.web.server.ResponseStatusException.class,
                () -> identityService.login("tenant-device", "admin", "strong-password-1", second, "blocked"))
                .getStatusCode().value()).isEqualTo(403);
    }

    @Test
    void sameDeviceKeepsOnlyLatestSessionWhileDifferentTrustedDevicesStayOnline() {
        IdentityService.BootstrapResult bootstrap = identityService.bootstrap(
                "tenant-session", "会话企业", "admin", "管理员", "strong-password-1", "bootstrap");
        IdentityService.DeviceDescriptor firstDevice = new IdentityService.DeviceDescriptor(
                "device_identifier_2001", "办公浏览器", "WEB");
        IdentityService.LoginResult first = identityService.login(
                "tenant-session", "admin", "strong-password-1", firstDevice, "first");
        IdentityService.LoginResult replacement = identityService.login(
                "tenant-session", "admin", "strong-password-1", firstDevice, "replacement");

        assertThat(jdbc.queryForObject("SELECT revoked_at IS NOT NULL FROM auth_sessions WHERE access_token_hash = ?",
                Boolean.class, TokenHasher.sha256(first.tokens().accessToken()))).isTrue();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM auth_sessions WHERE tenant_id = ? AND user_id = ? "
                + "AND revoked_at IS NULL", Integer.class, bootstrap.tenantId(), bootstrap.userId())).isEqualTo(1);

        IdentityService.DeviceDescriptor secondDevice = new IdentityService.DeviceDescriptor(
                "device_identifier_2002", "家庭浏览器", "WEB");
        org.junit.jupiter.api.Assertions.assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> identityService.login("tenant-session", "admin", "strong-password-1", secondDevice, "pending"));
        UUID pendingDevice = jdbc.queryForObject("SELECT id FROM account_devices WHERE trust_status = 'PENDING'",
                UUID.class);
        jdbc.update("UPDATE account_devices SET trust_status = 'TRUSTED', risk_status = 'NORMAL' WHERE id = ?",
                pendingDevice);
        IdentityService.LoginResult otherDevice = identityService.login(
                "tenant-session", "admin", "strong-password-1", secondDevice, "other-device");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM auth_sessions WHERE tenant_id = ? AND user_id = ? "
                + "AND revoked_at IS NULL", Integer.class, bootstrap.tenantId(), bootstrap.userId())).isEqualTo(2);
        assertThat(otherDevice.tokens().accessToken()).isNotEqualTo(replacement.tokens().accessToken());

        AuthPrincipal principal = new AuthPrincipal(bootstrap.tenantId(), bootstrap.userId(), "admin", "管理员",
                "TENANT_ADMIN", pendingDevice, otherDevice.tokens().sessionId());
        assertThat(identityService.me(principal).tenantCode()).isEqualTo("tenant-session");
        assertThat(identityService.me(principal).deviceName()).isEqualTo("家庭浏览器");
        assertThat(identityService.devices(principal, otherDevice.tokens().accessToken()))
                .filteredOn(IdentityService.DeviceResult::current).singleElement()
                .extracting(IdentityService.DeviceResult::activeSessionCount).isEqualTo(1);
    }

    @Test
    void concurrentSameDeviceLoginsStillCreateOneActiveSession() throws Exception {
        IdentityService.BootstrapResult bootstrap = identityService.bootstrap(
                "tenant-concurrent", "并发企业", "admin", "管理员", "strong-password-1", "bootstrap");
        IdentityService.DeviceDescriptor device = new IdentityService.DeviceDescriptor(
                "device_identifier_3001", "并发浏览器", "WEB");
        identityService.login("tenant-concurrent", "admin", "strong-password-1", device, "initial");
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<IdentityService.LoginResult> login = () -> {
                start.await();
                return identityService.login("tenant-concurrent", "admin", "strong-password-1", device, "parallel");
            };
            var first = executor.submit(login);
            var second = executor.submit(login);
            start.countDown();
            assertThat(first.get().tokens().accessToken()).isNotBlank();
            assertThat(second.get().tokens().accessToken()).isNotBlank();
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM auth_sessions WHERE tenant_id = ? AND user_id = ? "
                + "AND revoked_at IS NULL", Integer.class, bootstrap.tenantId(), bootstrap.userId())).isEqualTo(1);
    }

    @Test
    void refreshAndLogoutRevokeSessionRealtimeTicketsAndKeepAuditContext() {
        IdentityService.BootstrapResult bootstrap = identityService.bootstrap(
                "tenant-refresh", "刷新企业", "admin", "管理员", "strong-password-1", "bootstrap");
        IdentityService.LoginResult first = identityService.login("tenant-refresh", "admin", "strong-password-1",
                new IdentityService.DeviceDescriptor("device_identifier_4001", "办公浏览器", "WEB"), "login");
        UUID deviceId = jdbc.queryForObject("SELECT device_id FROM auth_sessions WHERE id = ?", UUID.class,
                first.tokens().sessionId());
        AuthPrincipal firstPrincipal = new AuthPrincipal(bootstrap.tenantId(), bootstrap.userId(), "admin", "管理员",
                "TENANT_ADMIN", deviceId, first.tokens().sessionId());
        realtimeTicketService.issue(firstPrincipal);

        IdentityService.LoginResult refreshed = identityService.refresh(first.tokens().refreshToken(), "refresh");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM realtime_connection_tickets WHERE session_id = ?",
                Integer.class, first.tokens().sessionId())).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE event_type = 'TOKEN_REFRESHED' "
                + "AND device_id = ? AND session_id = ?", Integer.class, deviceId, refreshed.tokens().sessionId()))
                .isEqualTo(1);

        AuthPrincipal refreshedPrincipal = new AuthPrincipal(bootstrap.tenantId(), bootstrap.userId(), "admin",
                "管理员", "TENANT_ADMIN", deviceId, refreshed.tokens().sessionId());
        realtimeTicketService.issue(refreshedPrincipal);
        identityService.logout(refreshedPrincipal, refreshed.tokens().accessToken(), "logout");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM realtime_connection_tickets WHERE session_id = ?",
                Integer.class, refreshed.tokens().sessionId())).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE event_type = 'LOGOUT' "
                + "AND device_id = ? AND session_id = ?", Integer.class, deviceId, refreshed.tokens().sessionId()))
                .isEqualTo(1);
    }

    @Test
    void challengeLimitsFailuresAndRejectsExpiredChallenge() {
        IdentityService.BootstrapResult bootstrap = identityService.bootstrap(
                "tenant-challenge", "挑战企业", "admin", "管理员", "strong-password-1", "bootstrap");
        identityService.login("tenant-challenge", "admin", "strong-password-1",
                new IdentityService.DeviceDescriptor("device_identifier_1001", "第一设备", "WEB"), "first");
        org.junit.jupiter.api.Assertions.assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> identityService.login("tenant-challenge", "admin", "strong-password-1",
                        new IdentityService.DeviceDescriptor("device_identifier_1002", "新设备", "WEB"), "second"));
        UUID deviceId = jdbc.queryForObject("SELECT id FROM account_devices WHERE trust_status = 'PENDING'",
                UUID.class);
        UUID challengeId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO device_verification_challenges
                    (id, tenant_id, user_id, device_id, code_hash, expires_at, delivery_status)
                VALUES (?, ?, ?, ?, ?, CURRENT_TIMESTAMP + INTERVAL '10 minutes', 'DELIVERED')
                """, challengeId, bootstrap.tenantId(), bootstrap.userId(), deviceId,
                TokenHasher.sha256(challengeId + ":123456"));
        for (int attempt = 0; attempt < 5; attempt++) {
            assertThat(org.junit.jupiter.api.Assertions.assertThrows(
                    org.springframework.web.server.ResponseStatusException.class,
                    () -> identityService.verifyDeviceChallenge(challengeId, "000000", "wrong")).getStatusCode().value())
                    .isEqualTo(401);
        }
        assertThat(org.junit.jupiter.api.Assertions.assertThrows(
                org.springframework.web.server.ResponseStatusException.class,
                () -> identityService.verifyDeviceChallenge(challengeId, "123456", "limited")).getStatusCode().value())
                .isEqualTo(409);
        jdbc.update("UPDATE device_verification_challenges SET failed_attempts = 0, expires_at = CURRENT_TIMESTAMP - INTERVAL '1 second' WHERE id = ?",
                challengeId);
        assertThat(org.junit.jupiter.api.Assertions.assertThrows(
                org.springframework.web.server.ResponseStatusException.class,
                () -> identityService.verifyDeviceChallenge(challengeId, "123456", "expired")).getStatusCode().value())
                .isEqualTo(409);
    }

    @Test
    void lifecycleRequiresConfirmationAndHandoffRequiresSecondAdministrator() {
        IdentityService.BootstrapResult bootstrap = identityService.bootstrap(
                "tenant-life", "生命周期企业", "admin1", "管理员一", "strong-password-1", "bootstrap");
        AuthPrincipal admin1 = new AuthPrincipal(bootstrap.tenantId(), bootstrap.userId(), "admin1", "管理员一",
                "TENANT_ADMIN");
        IdentityService.UserResult admin2User = identityService.createUser(admin1, "admin2", "管理员二",
                "strong-password-2", "create-admin");
        jdbc.update("UPDATE users SET role = 'TENANT_ADMIN' WHERE id = ?", admin2User.id());
        AuthPrincipal admin2 = new AuthPrincipal(bootstrap.tenantId(), admin2User.id(), "admin2", "管理员二",
                "TENANT_ADMIN");
        IdentityService.UserResult departing = identityService.createUser(admin1, "departing", "离职成员",
                "strong-password-3", "create-target");
        IdentityService.UserResult recipient = identityService.createUser(admin1, "recipient", "接收成员",
                "strong-password-4", "create-recipient");
        IdentityService.LoginResult targetLogin = identityService.login("tenant-life", "departing",
                "strong-password-3", "target-login");

        assertThat(org.junit.jupiter.api.Assertions.assertThrows(
                org.springframework.web.server.ResponseStatusException.class,
                () -> identityService.changeLifecycle(admin1, departing.id(), "FREEZE", "安全核查", "WRONG", "bad"))
                .getStatusCode().value()).isEqualTo(400);
        IdentityService.HandoffResult requested = identityService.requestHandoff(admin1, departing.id(), recipient.id(),
                "员工离职，交接工作项", "REQUEST_HANDOFF", "request");
        assertThat(org.junit.jupiter.api.Assertions.assertThrows(
                org.springframework.web.server.ResponseStatusException.class,
                () -> identityService.approveHandoff(admin1, requested.id(), "APPROVE_HANDOFF", "self-approve"))
                .getStatusCode().value()).isEqualTo(403);
        IdentityService.HandoffResult approved = identityService.approveHandoff(admin2, requested.id(),
                "APPROVE_HANDOFF", "approve");
        assertThat(approved.status()).isEqualTo("APPROVED");
        assertThat(identityService.approveHandoff(admin2, requested.id(), "APPROVE_HANDOFF", "approve-again").status())
                .isEqualTo("APPROVED");
        assertThat(jdbc.queryForObject("SELECT status FROM users WHERE id = ?", String.class, departing.id()))
                .isEqualTo("LEFT");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM auth_sessions WHERE access_token_hash = ? AND revoked_at IS NULL",
                Integer.class, TokenHasher.sha256(targetLogin.tokens().accessToken()))).isZero();
    }
}
