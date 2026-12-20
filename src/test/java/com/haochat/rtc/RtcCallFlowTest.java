package com.haochat.rtc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.haochat.identity.AuthPrincipal;
import com.haochat.identity.IdentityService;
import com.haochat.messaging.DirectMessagingService;
import com.haochat.rtc.api.RtcContracts.CallState;
import com.haochat.rtc.api.RtcContracts.SignalType;
import com.haochat.rtc.api.RtcContracts.MediaKind;
import com.haochat.rtc.api.RtcContracts.NetworkType;
import com.haochat.rtc.api.RtcContracts.QualityLevel;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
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
@SpringBootTest(properties = {"management.health.redis.enabled=false", "haochat.rtc.enabled=true"})
@ActiveProfiles("test")
class RtcCallFlowTest {
    @Container @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.7-alpine");

    @Autowired IdentityService identity;
    @Autowired DirectMessagingService messaging;
    @Autowired RtcCallService rtc;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void clean() {
        jdbc.execute("DELETE FROM rtc_tenant_policy_commands");
        jdbc.execute("DELETE FROM rtc_signaling_messages");
        jdbc.execute("DELETE FROM rtc_call_events");
        jdbc.execute("DELETE FROM rtc_call_commands");
        jdbc.execute("DELETE FROM rtc_call_participants");
        jdbc.execute("DELETE FROM rtc_calls");
        jdbc.execute("DELETE FROM rtc_tenant_policies");
        jdbc.execute("DELETE FROM realtime_connection_tickets");
        jdbc.execute("DELETE FROM direct_messages");
        jdbc.execute("DELETE FROM direct_conversation_members");
        jdbc.execute("DELETE FROM direct_conversations");
        jdbc.execute("DELETE FROM audit_events");
        jdbc.execute("DELETE FROM auth_sessions");
        jdbc.execute("DELETE FROM identity_verification_challenges");
        jdbc.execute("DELETE FROM invitations");
        jdbc.execute("DELETE FROM account_devices");
        jdbc.execute("DELETE FROM users");
        jdbc.execute("DELETE FROM login_attempts");
        jdbc.execute("DELETE FROM tenants");
    }

    @Test
    void callIsVersionedIdempotentAndMediaFailsClosed() {
        Users users = users("rtc-flow");
        UUID conversation = messaging.open(users.owner(), users.member().userId(), "open").id();
        enable(users.owner());

        var created = rtc.create(users.owner(), conversation, "create-1", "request");
        assertThat(rtc.create(users.owner(), conversation, "create-1", "retry").id()).isEqualTo(created.id());
        var ringing = rtc.ring(users.owner(), created.id(), created.version(), "ring-1", "request");
        var accepted = rtc.accept(users.member(), created.id(), ringing.version(), "accept-1", "request");
        assertThat(accepted.state()).isEqualTo(CallState.CONNECTING);
        assertThat(accepted.acceptedDeviceId()).isEqualTo(users.member().deviceId());
        assertThat(assertThrows(ResponseStatusException.class,
                () -> rtc.connected(users.member(), created.id(), accepted.version(), "connected-1", "request"))
                .getStatusCode().value()).isEqualTo(503);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> rtc.cancel(users.owner(), created.id(), created.version(), "stale", "request"))
                .getReason()).contains("RTC_VERSION_CONFLICT");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM rtc_call_events WHERE call_id=?", Integer.class,
                created.id())).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE target_id=?", Integer.class,
                created.id().toString())).isGreaterThanOrEqualTo(3);
    }

    @Test
    void busyCrossTenantBlockedAndExpiredSignalsAreRejected() {
        Users first = users("rtc-a");
        Users second = users("rtc-b");
        UUID conversation = messaging.open(first.owner(), first.member().userId(), "open").id();
        enable(first.owner());
        var call = rtc.create(first.owner(), conversation, "create", "request");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> rtc.create(first.owner(), conversation, "create-2", "request")).getReason())
                .contains("RTC_USER_BUSY");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> rtc.get(second.owner(), call.id())).getStatusCode().value()).isEqualTo(404);
        var accepted = rtc.accept(first.member(), call.id(), call.version(), "accept", "request");
        assertThat(assertThrows(ResponseStatusException.class, () -> rtc.signal(first.member(), call.id(),
                accepted.version(), 1, "signal-expired", SignalType.OFFER, Instant.now().minusSeconds(1),
                Map.of("sdp", "v=0"), "request")).getStatusCode().value()).isEqualTo(410);
    }

    @Test
    void featureDisabledOfflineAndAnsweredElsewhereAreExplicit() {
        Users users = users("rtc-boundaries");
        UUID conversation = messaging.open(users.owner(), users.member().userId(), "open").id();
        assertThat(assertThrows(ResponseStatusException.class,
                () -> rtc.create(users.owner(), conversation, "disabled", "request")).getReason())
                .contains("RTC_FEATURE_DISABLED");
        enable(users.owner());
        jdbc.update("UPDATE auth_sessions SET revoked_at=CURRENT_TIMESTAMP WHERE user_id=?", users.member().userId());
        assertThat(assertThrows(ResponseStatusException.class,
                () -> rtc.create(users.owner(), conversation, "offline", "request")).getReason())
                .contains("RTC_PEER_OFFLINE");
    }

    @Test
    void videoPolicyAndContentFreeQualityTelemetryAreEnforced() {
        Users users = users("rtc-media");
        UUID conversation = messaging.open(users.owner(), users.member().userId(), "open").id();
        enable(users.owner());
        assertThat(assertThrows(ResponseStatusException.class,
                () -> rtc.create(users.owner(), conversation, MediaKind.VIDEO, "video-disabled", "request"))
                .getReason()).contains("RTC_VIDEO_DISABLED");
        rtc.updatePolicy(users.owner(), true, true, true, true, true, true, "INTERNAL_ONLY", 10, 2, 45, 20,
                "CONFIRM_RTC_POLICY_CHANGE", "policy-video");
        var call = rtc.create(users.owner(), conversation, MediaKind.VIDEO, "video-enabled", "request");
        assertThat(call.mediaKind()).isEqualTo(MediaKind.VIDEO);
        var sample = rtc.quality(users.owner(), call.id(), "quality-1", "CONNECTING", NetworkType.WIFI,
                QualityLevel.POOR, 240, 30, new java.math.BigDecimal("4.50"), 320, 12,
                "AUDIO_FIRST", null, Instant.now(), "quality");
        assertThat(sample.qualityLevel()).isEqualTo(QualityLevel.POOR);
        assertThat(rtc.quality(users.owner(), call.id(), "quality-1", "CONNECTING", NetworkType.WIFI,
                QualityLevel.POOR, 240, 30, new java.math.BigDecimal("4.50"), 320, 12,
                "AUDIO_FIRST", null, Instant.now(), "retry").id()).isEqualTo(sample.id());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM rtc_quality_samples WHERE call_id=?", Integer.class,
                call.id())).isEqualTo(1);
    }

    @Test
    void mobilePolicyChangeRequiresReasonAndAuditsIt() {
        Users users = users("rtc-mobile-policy");
        assertThat(assertThrows(ResponseStatusException.class, () -> rtc.updatePolicyWithReason(users.owner(),
                true, false, true, false, true, true, "INTERNAL_ONLY", 10, 2, 45, 20,
                " ", "CONFIRM_RTC_POLICY_CHANGE", "policy-no-reason")).getReason())
                .contains("RTC_POLICY_REASON_REQUIRED");

        rtc.updatePolicyWithReason(users.owner(), true, false, true, false, true, true,
                "INTERNAL_ONLY", 10, 2, 45, 20, "移动端启用控制面，媒体保持关闭",
                "CONFIRM_RTC_POLICY_CHANGE", "policy-mobile");

        assertThat(jdbc.queryForObject("SELECT metadata->>'reason' FROM audit_events "
                + "WHERE event_type='RTC_POLICY_CHANGED' AND request_id='policy-mobile'", String.class))
                .isEqualTo("移动端启用控制面，媒体保持关闭");
    }

    @Test
    void mobilePolicyChangeIsIdempotentAndRejectsKeyReuse() {
        Users users = users("rtc-mobile-policy-idempotent");
        String key = "mobile-policy-command-1";
        rtc.updatePolicyWithReason(users.owner(), true, false, true, false, true, true,
                "INTERNAL_ONLY", 10, 2, 45, 20, "移动端安全策略变更",
                "CONFIRM_RTC_POLICY_CHANGE", key, "policy-mobile-idempotent-1");
        rtc.updatePolicyWithReason(users.owner(), true, false, true, false, true, true,
                "INTERNAL_ONLY", 10, 2, 45, 20, "移动端安全策略变更",
                "CONFIRM_RTC_POLICY_CHANGE", key, "policy-mobile-idempotent-2");

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE event_type='RTC_POLICY_CHANGED' "
                + "AND tenant_id=?", Integer.class, users.owner().tenantId())).isEqualTo(1);
        assertThat(assertThrows(ResponseStatusException.class, () -> rtc.updatePolicyWithReason(users.owner(),
                false, false, true, false, true, true, "INTERNAL_ONLY", 10, 2, 45, 20,
                "不同策略请求", "CONFIRM_RTC_POLICY_CHANGE", key, "policy-mobile-idempotent-3")).getReason())
                .contains("RTC_POLICY_IDEMPOTENCY_KEY_REUSED");
    }

    private void enable(AuthPrincipal admin) {
        rtc.updatePolicy(admin, true, true, "INTERNAL_ONLY", 10, 45, 20,
                "CONFIRM_RTC_POLICY_CHANGE", "policy");
    }

    private Users users(String tenantCode) {
        var bootstrap = identity.bootstrap(tenantCode, tenantCode, "owner", "管理员", "strong-password-1", "boot");
        var ownerLogin = identity.login(tenantCode, "owner", "strong-password-1",
                new IdentityService.DeviceDescriptor("device_owner_0001_" + tenantCode, "Owner", "ANDROID"), "login");
        AuthPrincipal owner = new AuthPrincipal(bootstrap.tenantId(), bootstrap.userId(), "owner", "管理员",
                "TENANT_ADMIN", device(ownerLogin), ownerLogin.tokens().sessionId());
        var memberUser = identity.createUser(owner, "member", "成员", "strong-password-2", "create");
        var memberLogin = identity.login(tenantCode, "member", "strong-password-2",
                new IdentityService.DeviceDescriptor("device_member_001_" + tenantCode, "Member", "ANDROID"), "login");
        AuthPrincipal member = new AuthPrincipal(bootstrap.tenantId(), memberUser.id(), "member", "成员", "MEMBER",
                device(memberLogin), memberLogin.tokens().sessionId());
        return new Users(owner, member);
    }

    private UUID device(IdentityService.LoginResult login) {
        return jdbc.queryForObject("SELECT device_id FROM auth_sessions WHERE id=?", UUID.class,
                login.tokens().sessionId());
    }

    private record Users(AuthPrincipal owner, AuthPrincipal member) { }
}
