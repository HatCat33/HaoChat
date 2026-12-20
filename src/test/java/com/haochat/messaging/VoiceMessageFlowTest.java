package com.haochat.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.haochat.file.SecureFileService;
import com.haochat.file.api.SecureFileAccess.FileDescriptor;
import com.haochat.file.api.SecureFileAccess.Permission;
import com.haochat.group.GroupService;
import com.haochat.identity.AuthPrincipal;
import com.haochat.identity.IdentityService;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {"management.health.redis.enabled=false",
        "haochat.files.storage-path=target/test-voice-files"})
@ActiveProfiles("test")
class VoiceMessageFlowTest {
    @Container @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.7-alpine");

    @Autowired IdentityService identityService;
    @Autowired DirectMessagingService messagingService;
    @Autowired GroupService groupService;
    @Autowired SecureFileService fileService;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void cleanDatabase() throws Exception {
        jdbc.execute("DELETE FROM voice_message_heard_receipts");
        jdbc.execute("DELETE FROM in_app_notifications");
        jdbc.execute("DELETE FROM group_messages");
        jdbc.execute("DELETE FROM group_members");
        jdbc.execute("DELETE FROM group_chats");
        jdbc.execute("DELETE FROM realtime_connection_tickets");
        jdbc.execute("DELETE FROM direct_messages");
        jdbc.execute("DELETE FROM direct_conversation_members");
        jdbc.execute("DELETE FROM direct_conversations");
        jdbc.execute("DELETE FROM file_access_tickets");
        jdbc.execute("DELETE FROM file_permissions");
        jdbc.execute("DELETE FROM file_versions");
        jdbc.execute("DELETE FROM stored_files");
        jdbc.execute("DELETE FROM tenant_file_policies");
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
        Path root = Path.of("target/test-voice-files");
        if (Files.exists(root)) try (var files = Files.walk(root)) {
            files.sorted((left, right) -> right.compareTo(left)).filter(path -> !path.equals(root)).forEach(path -> {
                try { Files.deleteIfExists(path); } catch (Exception ignored) { }
            });
        }
    }

    @Test
    void directVoiceIsIdempotentPermissionBoundAndHeardPerRecipient() {
        Users users = users("voice-direct");
        UUID conversationId = messagingService.open(users.owner(), users.member().userId(), "open").id();
        var audio = uploadAudio(users.owner(), "voice.m4a");
        UUID clientMessageId = UUID.randomUUID();

        var first = messagingService.sendVoice(users.owner(), conversationId, clientMessageId, audio.id(), 7,
                "send-voice");
        var duplicate = messagingService.sendVoice(users.owner(), conversationId, clientMessageId, audio.id(), 9,
                "retry-voice");
        assertThat(duplicate.id()).isEqualTo(first.id());
        assertThat(duplicate.voiceDurationSeconds()).isEqualTo(7);
        assertThat(first.heardByMe()).isTrue();
        var received = messagingService.messages(users.member(), conversationId, 0, 100).getFirst();
        assertThat(received.messageType()).isEqualTo("VOICE");
        assertThat(received.fileId()).isEqualTo(audio.id());
        assertThat(received.heardByMe()).isFalse();
        assertThat(fileService.require(users.member(), audio.id(), Permission.PREVIEW).mediaType())
                .isEqualTo("audio/mp4");
        assertThat(messagingService.snapshots(users.member(), conversationId, List.of(first.id())).getFirst()
                .safeContent()).isEqualTo("[语音消息，需在原会话按权限播放]");
        messagingService.favorite(users.member(), conversationId, first.id(), "favorite");
        assertThat(messagingService.favorites(users.member(), 10).getFirst().messageType()).isEqualTo("VOICE");

        messagingService.markVoiceHeard(users.member(), conversationId, first.id(), "heard");
        messagingService.markVoiceHeard(users.member(), conversationId, first.id(), "heard-retry");
        assertThat(messagingService.messages(users.member(), conversationId, 0, 100).getFirst().heardByMe()).isTrue();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM voice_message_heard_receipts WHERE message_id = ?",
                Integer.class, first.id())).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE event_type = ? AND target_id = ?",
                Integer.class, "DIRECT_VOICE_MESSAGE_HEARD", first.id().toString())).isEqualTo(1);
        assertThat(messagingService.redactExpired(users.owner().tenantId(), Instant.now().plusSeconds(1)))
                .isEqualTo(1);
        assertThat(messagingService.messages(users.member(), conversationId, 0, 100).getFirst().recalledAt())
                .isNotNull();
    }

    @Test
    void groupVoiceRespectsMuteAndHeardStateIsIndependent() {
        Users users = users("voice-group");
        UUID groupId = groupService.create(users.owner(), "语音群",
                List.of(users.member().userId(), users.other().userId()), "create").id();
        var audio = uploadAudio(users.owner(), "group-voice.m4a");
        var sent = groupService.sendVoice(users.owner(), groupId, UUID.randomUUID(), audio.id(), 12, "send");
        assertThat(groupService.snapshots(users.member(), groupId, List.of(sent.id())).getFirst().safeContent())
                .isEqualTo("[语音消息，需在原会话按权限播放]");
        assertThat(groupService.messages(users.member(), groupId, 0, 100).getFirst().heardByMe()).isFalse();
        assertThat(groupService.messages(users.other(), groupId, 0, 100).getFirst().heardByMe()).isFalse();
        groupService.markVoiceHeard(users.member(), groupId, sent.id(), "heard");
        assertThat(groupService.messages(users.member(), groupId, 0, 100).getFirst().heardByMe()).isTrue();
        assertThat(groupService.messages(users.other(), groupId, 0, 100).getFirst().heardByMe()).isFalse();
        assertThat(groupService.redactExpired(users.owner().tenantId(), Instant.now().plusSeconds(1))).isEqualTo(1);
        assertThat(groupService.messages(users.member(), groupId, 0, 100).getFirst().recalledAt()).isNotNull();

        groupService.updatePolicy(users.owner(), groupId, true, GroupService.MemberListVisibility.ALL_MEMBERS,
                "CONFIRM_GOVERNANCE_CHANGE", "mute");
        var memberAudio = uploadAudio(users.member(), "muted.m4a");
        assertThat(assertThrows(ResponseStatusException.class, () -> groupService.sendVoice(users.member(), groupId,
                UUID.randomUUID(), memberAudio.id(), 4, "denied")).getStatusCode().value()).isEqualTo(403);
    }

    @Test
    void voiceRejectsWrongMediaDurationAndCrossTenantAccess() {
        Users first = users("voice-a");
        Users second = users("voice-b");
        UUID conversationId = messagingService.open(first.owner(), first.member().userId(), "open").id();
        var text = fileService.upload(first.owner(), new MockMultipartFile("file", "not-audio.txt", "text/plain",
                "hello".getBytes()), "upload-text");
        assertThat(assertThrows(ResponseStatusException.class, () -> messagingService.sendVoice(first.owner(),
                conversationId, UUID.randomUUID(), text.id(), 5, "wrong-media")).getStatusCode().value())
                .isEqualTo(415);
        var audio = uploadAudio(first.owner(), "valid.m4a");
        assertThat(assertThrows(ResponseStatusException.class, () -> messagingService.sendVoice(first.owner(),
                conversationId, UUID.randomUUID(), audio.id(), 0, "short")).getStatusCode().value()).isEqualTo(400);
        assertThat(assertThrows(ResponseStatusException.class, () -> messagingService.sendVoice(first.owner(),
                conversationId, UUID.randomUUID(), audio.id(), 61, "long")).getStatusCode().value()).isEqualTo(400);
        assertThat(assertThrows(ResponseStatusException.class, () -> messagingService.sendVoice(second.owner(),
                conversationId, UUID.randomUUID(), audio.id(), 5, "cross")).getStatusCode().value()).isEqualTo(404);
    }

    private FileDescriptor uploadAudio(AuthPrincipal actor, String name) {
        byte[] m4a = new byte[] {0, 0, 0, 24, 'f', 't', 'y', 'p', 'M', '4', 'A', ' ', 0, 0, 0, 0, 1, 2, 3};
        return fileService.upload(actor, new MockMultipartFile("file", name, "audio/mp4", m4a), "upload-audio");
    }

    private Users users(String tenantCode) {
        var bootstrap = identityService.bootstrap(tenantCode, tenantCode, "owner", "群主",
                "strong-password-1", "bootstrap");
        AuthPrincipal owner = principal(bootstrap.tenantId(), bootstrap.userId(), "owner", "群主", "TENANT_ADMIN");
        return new Users(owner, create(owner, "member", "成员", "strong-password-2"),
                create(owner, "other", "其他成员", "strong-password-3"));
    }

    private AuthPrincipal create(AuthPrincipal actor, String username, String displayName, String password) {
        var user = identityService.createUser(actor, username, displayName, password, "create");
        return principal(actor.tenantId(), user.id(), user.username(), user.displayName(), user.role());
    }

    private AuthPrincipal principal(UUID tenantId, UUID userId, String username, String displayName, String role) {
        return new AuthPrincipal(tenantId, userId, username, displayName, role);
    }

    private record Users(AuthPrincipal owner, AuthPrincipal member, AuthPrincipal other) { }
}
