package com.haochat.rtc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.haochat.group.GroupService;
import com.haochat.identity.AuthPrincipal;
import com.haochat.identity.IdentityService;
import java.util.List;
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
@SpringBootTest(properties = "management.health.redis.enabled=false")
@ActiveProfiles("test")
class RtcMeetingFlowTest {
    @Container @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.7-alpine");

    @Autowired IdentityService identity;
    @Autowired GroupService groups;
    @Autowired RtcMeetingService meetings;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void clean() {
        jdbc.execute("TRUNCATE TABLE tenants CASCADE");
        jdbc.execute("DELETE FROM audit_events");
    }

    @Test
    void meetingCommandsAreVersionedTenantIsolatedAndGoverned() {
        Users users = users("meeting-flow");
        Users other = users("meeting-other");
        UUID groupId = groups.create(users.owner(), "项目会议群",
                List.of(users.member().userId(), users.extra().userId()), "group").id();
        meetings.updatePolicy(users.owner(), true, 3, true, true, false,
                "CONFIRM_MEETING_POLICY_CHANGE", "policy");

        var created = meetings.create(users.owner(), groupId, "周会",
                List.of(users.member().userId(), users.extra().userId()), "create", "request");
        String eventPayload = jdbc.queryForObject("""
                SELECT payload_json::text FROM realtime_outbox_events
                WHERE tenant_id=? AND target_user_id=? AND event_type='rtc.meeting.created'
                ORDER BY created_at DESC LIMIT 1
                """, String.class, users.owner().tenantId(), users.owner().userId());
        assertThat(eventPayload).contains("\"contractVersion\"").contains("rtc.meeting.v1")
                .contains("\"eventId\"").contains("\"tenantId\"").contains("\"meetingId\"")
                .contains("\"version\"").contains("\"sequence\"").contains("\"occurredAt\"")
                .contains("\"expiresAt\"").contains("\"traceId\"").contains("\"payload\"");
        assertThat(meetings.create(users.owner(), groupId, "忽略的重复标题", List.of(), "create", "retry").id())
                .isEqualTo(created.id());
        assertThat(assertThrows(ResponseStatusException.class,
                () -> meetings.get(other.owner(), created.id())).getStatusCode().value()).isEqualTo(404);

        var ownerJoined = meetings.join(users.owner(), created.id(), created.version(), "join-owner", "request");
        var memberJoined = meetings.join(users.member(), created.id(), ownerJoined.version(), "join-member", "request");
        var locked = meetings.lock(users.owner(), created.id(), true, memberJoined.version(), "lock", "request");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> meetings.join(users.extra(), created.id(), locked.version(), "join-extra", "request"))
                .getReason()).contains("RTC_MEETING_LOCKED");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> meetings.lock(users.owner(), created.id(), false, memberJoined.version(), "stale", "request"))
                .getReason()).contains("RTC_MEETING_VERSION_CONFLICT");

        var muted = meetings.govern(users.owner(), created.id(), users.member().userId(), "MUTE",
                locked.version(), "mute", "request");
        assertThat(muted.participants().stream().filter(p -> p.userId().equals(users.member().userId()))
                .findFirst().orElseThrow().microphoneMuted()).isTrue();
        assertThat(assertThrows(ResponseStatusException.class,
                () -> meetings.govern(users.member(), created.id(), users.owner().userId(), "MUTE",
                        muted.version(), "member-govern", "request")).getStatusCode().value()).isEqualTo(403);

        int commandsBefore = count("rtc_meeting_commands", created.id());
        int eventsBefore = count("rtc_meeting_events", created.id());
        assertThat(assertThrows(ResponseStatusException.class,
                () -> meetings.screenShare(users.owner(), created.id(), true, muted.version(), "share", true,
                        "request")).getStatusCode().value()).isEqualTo(503);
        assertThat(meetings.get(users.owner(), created.id()).version()).isEqualTo(muted.version());
        assertThat(count("rtc_meeting_commands", created.id())).isEqualTo(commandsBefore);
        assertThat(count("rtc_meeting_events", created.id())).isEqualTo(eventsBefore);
        assertThat(jdbc.queryForObject("SELECT screen_sharing FROM rtc_meeting_participants WHERE meeting_id=? "
                + "AND user_id=?", Boolean.class, created.id(), users.owner().userId())).isFalse();
        assertThat(assertThrows(ResponseStatusException.class,
                () -> meetings.mediaSession(users.owner(), created.id(), "AUDIO", "media", "request"))
                .getStatusCode().value()).isEqualTo(503);
        assertThat(count("rtc_meeting_media_sessions", created.id())).isZero();

        var removed = meetings.govern(users.owner(), created.id(), users.member().userId(), "REMOVE",
                muted.version(), "remove", "request");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> meetings.join(users.member(), created.id(), removed.version(), "rejoin", "request"))
                .getReason()).contains("RTC_MEETING_REMOVED");
        var ended = meetings.end(users.owner(), created.id(), removed.version(), "end", "END_MEETING", "request");
        assertThat(ended.state()).isEqualTo(RtcMeetingService.State.ENDED);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE target_id=?", Integer.class,
                created.id().toString())).isGreaterThanOrEqualTo(6);
    }

    @Test
    void capacityAndMultiDeviceRejoinDoNotDuplicateParticipants() {
        Users users = users("meeting-device");
        UUID groupId = groups.create(users.owner(), "设备切换群",
                List.of(users.member().userId(), users.extra().userId()), "group").id();
        meetings.updatePolicy(users.owner(), true, 2, false, false, false,
                "CONFIRM_MEETING_POLICY_CHANGE", "policy");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> meetings.create(users.owner(), groupId, "超员会议",
                        List.of(users.member().userId(), users.extra().userId()), "too-many", "request"))
                .getReason()).contains("RTC_MEETING_CAPACITY_EXCEEDED");

        var meeting = meetings.create(users.owner(), groupId, "双设备会议",
                List.of(users.member().userId()), "create", "request");
        meeting = meetings.join(users.owner(), meeting.id(), meeting.version(), "join-owner", "request");
        meeting = meetings.join(users.member(), meeting.id(), meeting.version(), "join-member", "request");
        AuthPrincipal secondDevice = trustedDevice(users.member(), "member-device-two");
        meeting = meetings.join(secondDevice, meeting.id(), meeting.version(), "switch-device", "request");

        assertThat(meeting.participants()).hasSize(2);
        assertThat(meeting.participants().stream().filter(p -> p.userId().equals(users.member().userId()))
                .findFirst().orElseThrow().activeDeviceId()).isEqualTo(secondDevice.deviceId());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM rtc_meeting_participants WHERE meeting_id=?",
                Integer.class, meeting.id())).isEqualTo(2);
        UUID meetingId = meeting.id();
        assertThat(assertThrows(ResponseStatusException.class,
                () -> meetings.mediaSession(secondDevice, meetingId, "VIDEO", "video", "request"))
                .getStatusCode().value()).isEqualTo(403);
    }

    private int count(String table, UUID meetingId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE meeting_id=?", Integer.class, meetingId);
    }

    private Users users(String code) {
        var bootstrap = identity.bootstrap(code, code, "owner", "管理员", "strong-password-1", "boot");
        AuthPrincipal owner = login(bootstrap.tenantId(), bootstrap.userId(), code, "owner", "管理员",
                "TENANT_ADMIN", "strong-password-1", "owner-device");
        var member = identity.createUser(owner, "member", "成员", "strong-password-2", "member");
        var extra = identity.createUser(owner, "extra", "候选成员", "strong-password-3", "extra");
        return new Users(code, owner,
                login(bootstrap.tenantId(), member.id(), code, "member", "成员", "MEMBER",
                        "strong-password-2", "member-device"),
                login(bootstrap.tenantId(), extra.id(), code, "extra", "候选成员", "MEMBER",
                        "strong-password-3", "extra-device"));
    }

    private AuthPrincipal login(Users users, String username, String password, String device) {
        UUID userId = username.equals("member") ? users.member().userId() : users.extra().userId();
        String display = username.equals("member") ? "成员" : "候选成员";
        return login(users.owner().tenantId(), userId, users.tenantCode(), username, display, "MEMBER", password,
                device);
    }

    private AuthPrincipal trustedDevice(AuthPrincipal actor, String displayName) {
        UUID deviceId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO account_devices
                    (id, tenant_id, user_id, device_identifier_hash, display_name, platform, trust_status, risk_status)
                VALUES (?, ?, ?, ?, ?, 'ANDROID', 'TRUSTED', 'NORMAL')
                """, deviceId, actor.tenantId(), actor.userId(), randomHash(), displayName);
        return new AuthPrincipal(actor.tenantId(), actor.userId(), actor.username(), actor.displayName(), actor.role(),
                deviceId);
    }

    private String randomHash() {
        return UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", "");
    }

    private AuthPrincipal login(UUID tenantId, UUID userId, String tenantCode, String username, String display,
            String role, String password, String device) {
        var result = identity.login(tenantCode, username, password,
                new IdentityService.DeviceDescriptor(device + "-" + tenantCode, device, "ANDROID"), "login");
        UUID deviceId = jdbc.queryForObject("SELECT device_id FROM auth_sessions WHERE id=?", UUID.class,
                result.tokens().sessionId());
        return new AuthPrincipal(tenantId, userId, username, display, role, deviceId, result.tokens().sessionId());
    }

    private record Users(String tenantCode, AuthPrincipal owner, AuthPrincipal member, AuthPrincipal extra) { }
}
