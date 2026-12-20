package com.haochat.file;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.haochat.file.api.SecureFileAccess.Permission;
import com.haochat.identity.AuthPrincipal;
import com.haochat.identity.IdentityService;
import com.haochat.group.GroupService;
import com.haochat.messaging.DirectMessagingService;
import java.sql.Timestamp;
import java.time.Instant;
import java.nio.file.Files;
import java.nio.file.Path;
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
        "haochat.files.storage-path=target/test-files-flow"})
@ActiveProfiles("test")
class SecureFileFlowTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.7-alpine");

    @Autowired IdentityService identityService;
    @Autowired SecureFileService fileService;
    @Autowired DirectMessagingService messagingService;
    @Autowired GroupService groupService;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void cleanDatabase() throws Exception {
        jdbc.execute("DELETE FROM in_app_notifications");
        jdbc.execute("DELETE FROM group_messages");
        jdbc.execute("DELETE FROM group_members");
        jdbc.execute("DELETE FROM group_chats");
        jdbc.execute("DELETE FROM direct_messages");
        jdbc.execute("DELETE FROM direct_conversation_members");
        jdbc.execute("DELETE FROM direct_conversations");
        jdbc.execute("DELETE FROM file_access_tickets");
        jdbc.execute("DELETE FROM file_permissions");
        jdbc.execute("DELETE FROM stored_files");
        jdbc.execute("DELETE FROM tenant_file_policies");
        jdbc.execute("DELETE FROM audit_events");
        jdbc.execute("DELETE FROM auth_sessions");
        jdbc.execute("DELETE FROM identity_verification_challenges");
        jdbc.execute("DELETE FROM invitations");
        jdbc.execute("DELETE FROM users");
        jdbc.execute("DELETE FROM login_attempts");
        jdbc.execute("DELETE FROM tenants");
        Path root = Path.of("target/test-files-flow");
        if (Files.exists(root)) try (var files = Files.walk(root)) {
            files.sorted((a, b) -> b.compareTo(a)).filter(path -> !path.equals(root)).forEach(path -> {
                try { Files.deleteIfExists(path); } catch (Exception ignored) { }
            });
        }
    }

    @Test
    void secureUploadFileMessagePermissionsAndBoundTicketsWork() {
        Users users = users("file-flow");
        DirectMessagingService.Conversation conversation = messagingService.open(users.owner(),
                users.member().userId(), "open");
        byte[] png = new byte[] {(byte) 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a, 1, 2, 3};
        var file = fileService.upload(users.owner(), new MockMultipartFile("file", "图片.png", "image/png", png),
                "upload");
        assertThat(file.previewSupported()).isTrue();
        assertThat(file.sha256()).hasSize(64);

        UUID clientMessageId = UUID.randomUUID();
        DirectMessagingService.Message message = messagingService.sendFile(users.owner(), conversation.id(),
                clientMessageId, file.id(), "send-file");
        assertThat(message.messageType()).isEqualTo("FILE");
        assertThat(message.fileId()).isEqualTo(file.id());
        assertThat(fileService.require(users.member(), file.id(), Permission.VIEW_METADATA).displayName())
                .isEqualTo("图片.png");

        SecureFileService.AccessTicket ticket = fileService.issueTicket(users.member(), file.id(),
                Permission.PREVIEW, "preview-ticket");
        assertThat(fileService.content(users.member(), file.id(), Permission.PREVIEW, ticket.ticket(), "preview")
                .bytes()).isEqualTo(png);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> fileService.content(users.owner(), file.id(), Permission.PREVIEW, ticket.ticket(), "steal"))
                .getStatusCode().value()).isEqualTo(403);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> fileService.content(users.member(), file.id(), Permission.DOWNLOAD, ticket.ticket(), "wrong"))
                .getStatusCode().value()).isEqualTo(403);

        var unrelated = fileService.upload(users.owner(),
                new MockMultipartFile("file", "另一文件.txt", "text/plain", "private".getBytes()), "other");
        DirectMessagingService.Message duplicate = messagingService.sendFile(users.owner(), conversation.id(),
                clientMessageId, unrelated.id(), "duplicate");
        assertThat(duplicate.id()).isEqualTo(message.id());
        assertThat(duplicate.fileId()).isEqualTo(file.id());
        assertThat(assertThrows(ResponseStatusException.class,
                () -> fileService.require(users.member(), unrelated.id(), Permission.VIEW_METADATA))
                .getStatusCode().value()).isEqualTo(404);
    }

    @Test
    void rejectsDisguisedDangerousAndCrossTenantFiles() {
        Users first = users("file-a");
        Users second = users("file-b");
        MockMultipartFile disguised = new MockMultipartFile("file", "伪装.png", "image/png",
                "MZ executable".getBytes());
        assertThat(assertThrows(ResponseStatusException.class,
                () -> fileService.upload(first.owner(), disguised, "bad")).getStatusCode().value()).isEqualTo(415);
        MockMultipartFile script = new MockMultipartFile("file", "danger.exe", "application/octet-stream",
                new byte[] {0x4d, 0x5a, 1});
        assertThat(assertThrows(ResponseStatusException.class,
                () -> fileService.upload(first.owner(), script, "script")).getStatusCode().value()).isEqualTo(415);
        var text = fileService.upload(first.owner(), new MockMultipartFile("file", "说明.txt", "text/plain",
                "hello".getBytes()), "text");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> fileService.require(second.owner(), text.id(), Permission.VIEW_METADATA)).getStatusCode().value())
                .isEqualTo(404);
    }

    @Test
    void groupRemovalDissolutionAndPermissionRevocationInvalidateExistingTickets() {
        Users users = users("file-group-revoke");
        byte[] pdf = "%PDF-1.4\nrestricted".getBytes();

        UUID removalGroupId = groupService.create(users.owner(), "移除撤权群",
                List.of(users.member().userId()), "create-removal").id();
        var ownerFile = fileService.upload(users.owner(),
                new MockMultipartFile("file", "移除后不可见.pdf", "application/pdf", pdf), "upload-owner");
        groupService.sendFile(users.owner(), removalGroupId, UUID.randomUUID(), ownerFile.id(), "send-owner-file");
        SecureFileService.AccessTicket removedMemberTicket = fileService.issueTicket(users.member(), ownerFile.id(),
                Permission.PREVIEW, "member-ticket");
        groupService.remove(users.owner(), removalGroupId, users.member().userId(), "remove-member");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> fileService.content(users.member(), ownerFile.id(), Permission.PREVIEW,
                        removedMemberTicket.ticket(), "after-removal")).getStatusCode().value()).isEqualTo(404);

        UUID groupId = groupService.create(users.owner(), "解散撤权群", List.of(users.member().userId()),
                "create-dissolve").id();
        var file = fileService.upload(users.member(),
                new MockMultipartFile("file", "解散后不可见.pdf", "application/pdf", pdf), "upload-member");
        groupService.sendFile(users.member(), groupId, UUID.randomUUID(), file.id(), "send-member-file");

        SecureFileService.AccessTicket ownerTicket = fileService.issueTicket(users.owner(), file.id(),
                Permission.DOWNLOAD, "ticket");
        assertThat(fileService.content(users.owner(), file.id(), Permission.DOWNLOAD, ownerTicket.ticket(), "read")
                .bytes()).isEqualTo(pdf);
        groupService.dissolve(users.owner(), groupId, "DISSOLVE", "dissolve");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> fileService.content(users.owner(), file.id(), Permission.DOWNLOAD, ownerTicket.ticket(),
                        "after-dissolve")).getStatusCode().value()).isEqualTo(404);

        DirectMessagingService.Conversation conversation = messagingService.open(users.owner(),
                users.member().userId(), "open");
        var directFile = fileService.upload(users.owner(),
                new MockMultipartFile("file", "direct.pdf", "application/pdf", pdf), "upload-direct");
        messagingService.sendFile(users.owner(), conversation.id(), UUID.randomUUID(), directFile.id(), "send");
        SecureFileService.AccessTicket expired = fileService.issueTicket(users.member(), directFile.id(),
                Permission.PREVIEW, "expire");
        jdbc.update("UPDATE file_access_tickets SET expires_at = ? WHERE ticket_hash = ?",
                Timestamp.from(Instant.now().minusSeconds(1)), com.haochat.identity.TokenHasher.sha256(expired.ticket()));
        assertThat(assertThrows(ResponseStatusException.class,
                () -> fileService.content(users.member(), directFile.id(), Permission.PREVIEW, expired.ticket(),
                        "expired")).getStatusCode().value()).isEqualTo(403);

        jdbc.update("DELETE FROM file_permissions WHERE tenant_id = ? AND file_id = ? AND user_id = ? "
                        + "AND permission = 'PREVIEW'", users.member().tenantId(), directFile.id(),
                users.member().userId());
        assertThat(fileService.require(users.member(), directFile.id(), Permission.VIEW_METADATA).id())
                .isEqualTo(directFile.id());
        assertThat(fileService.require(users.member(), directFile.id(), Permission.DOWNLOAD).id())
                .isEqualTo(directFile.id());
        assertThat(assertThrows(ResponseStatusException.class,
                () -> fileService.issueTicket(users.member(), directFile.id(), Permission.PREVIEW, "revoked"))
                .getStatusCode().value()).isEqualTo(404);

        var conversationFile = fileService.upload(users.owner(),
                new MockMultipartFile("file", "会话权限.pdf", "application/pdf", pdf), "conversation-file");
        var directConversation = messagingService.open(users.owner(), users.member().userId(), "open-direct");
        messagingService.sendFile(users.owner(), directConversation.id(), UUID.randomUUID(), conversationFile.id(),
                "send-direct-file");
        fileService.grantManual(users.owner(), conversationFile.id(), users.member().userId(),
                List.of(Permission.PREVIEW), "duplicate-manual-grant");
        fileService.revokeManual(users.owner(), conversationFile.id(), users.member().userId(),
                List.of(Permission.PREVIEW), "revoke-only-manual-source");
        assertThat(fileService.require(users.member(), conversationFile.id(), Permission.PREVIEW).id())
                .isEqualTo(conversationFile.id());
    }

    @Test
    void versionsLifecycleManualPermissionsAndRetentionAreEnforced() {
        Users users = users("file-lifecycle");
        Users otherTenant = users("file-lifecycle-other");
        byte[] first = "%PDF-1.4\nversion-one".getBytes();
        byte[] second = "%PDF-1.4\nversion-two".getBytes();
        var file = fileService.upload(users.owner(),
                new MockMultipartFile("file", "方案.pdf", "application/pdf", first), "upload");

        assertThat(file.permissions()).contains(Permission.MANAGE_PERMISSIONS, Permission.CREATE_VERSION,
                Permission.DELETE, Permission.PURGE);
        fileService.grantManual(users.owner(), file.id(), users.member().userId(),
                List.of(Permission.VIEW_METADATA, Permission.PREVIEW), "grant");
        SecureFileService.AccessTicket firstTicket = fileService.issueTicket(users.member(), file.id(),
                Permission.PREVIEW, "ticket-v1");
        assertThat(fileService.content(users.member(), file.id(), Permission.PREVIEW, firstTicket.ticket(), "v1")
                .bytes()).isEqualTo(first);

        var versionTwo = fileService.uploadVersion(users.owner(), file.id(),
                new MockMultipartFile("file", "方案.pdf", "application/pdf", second), "version-2");
        assertThat(versionTwo.currentVersion()).isEqualTo(2);
        assertThat(fileService.versions(users.owner(), file.id(), "versions"))
                .extracting(SecureFileService.FileVersion::versionNo).containsExactly(2, 1);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> fileService.content(users.member(), file.id(), Permission.PREVIEW, firstTicket.ticket(),
                        "stale-ticket")).getStatusCode().value()).isEqualTo(403);

        var restoredVersion = fileService.restoreVersion(users.owner(), file.id(), 1, "restore-v1");
        assertThat(restoredVersion.currentVersion()).isEqualTo(3);
        SecureFileService.AccessTicket restoredTicket = fileService.issueTicket(users.member(), file.id(),
                Permission.PREVIEW, "ticket-v3");
        assertThat(fileService.content(users.member(), file.id(), Permission.PREVIEW, restoredTicket.ticket(), "v3")
                .bytes()).isEqualTo(first);

        assertThat(fileService.rename(users.owner(), file.id(), "最终方案.pdf", "rename").displayName())
                .isEqualTo("最终方案.pdf");
        assertThat(fileService.move(users.owner(), file.id(), "TEAM", "move").locationCode()).isEqualTo("TEAM");
        var copied = fileService.copy(users.owner(), file.id(), "最终方案副本.pdf", "PERSONAL", "copy");
        assertThat(copied.id()).isNotEqualTo(file.id());
        assertThat(copied.currentVersion()).isEqualTo(1);
        assertThat(copied.locationCode()).isEqualTo("PERSONAL");

        assertThat(assertThrows(ResponseStatusException.class,
                () -> fileService.grantManual(users.member(), file.id(), users.owner().userId(),
                        List.of(Permission.DOWNLOAD), "escalate")).getStatusCode().value()).isEqualTo(404);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> fileService.grantManual(users.owner(), file.id(), otherTenant.member().userId(),
                        List.of(Permission.DOWNLOAD), "cross-tenant")).getStatusCode().value()).isEqualTo(404);

        fileService.revokeManual(users.owner(), file.id(), users.member().userId(),
                List.of(Permission.PREVIEW), "revoke");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> fileService.content(users.member(), file.id(), Permission.PREVIEW, restoredTicket.ticket(),
                        "revoked-ticket")).getStatusCode().value()).isEqualTo(404);
        assertThat(fileService.require(users.member(), file.id(), Permission.VIEW_METADATA).id()).isEqualTo(file.id());

        fileService.protect(users.owner(), file.id(), Instant.now().plusSeconds(3600), true, true, "protect");
        fileService.softDelete(users.owner(), file.id(), "DELETE", "soft-delete");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> fileService.metadata(users.owner(), file.id(), "deleted-read")).getStatusCode().value())
                .isEqualTo(404);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> fileService.purge(users.owner(), file.id(), "PURGE", "blocked-purge"))
                .getStatusCode().value()).isEqualTo(409);
        assertThat(fileService.restore(users.owner(), file.id(), "restore-file").status()).isEqualTo("AVAILABLE");

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE target_id = ? AND event_type IN "
                + "('FILE_VERSION_CREATED','FILE_VERSION_RESTORED','FILE_RENAMED','FILE_MOVED','FILE_COPIED',"
                + "'FILE_PERMISSION_GRANTED','FILE_PERMISSION_REVOKED','FILE_SOFT_DELETED','FILE_RESTORED')",
                Integer.class, file.id().toString())).isGreaterThanOrEqualTo(8);
    }

    private Users users(String tenantCode) {
        IdentityService.BootstrapResult bootstrap = identityService.bootstrap(tenantCode, tenantCode, "owner", "群主",
                "strong-password-1", "bootstrap");
        AuthPrincipal owner = new AuthPrincipal(bootstrap.tenantId(), bootstrap.userId(), "owner", "群主",
                "TENANT_ADMIN");
        IdentityService.UserResult member = identityService.createUser(owner, "member", "成员",
                "strong-password-2", "create");
        return new Users(owner, new AuthPrincipal(owner.tenantId(), member.id(), member.username(),
                member.displayName(), member.role()));
    }

    private record Users(AuthPrincipal owner, AuthPrincipal member) { }
}
