package com.haochat.file;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.haochat.file.DocumentCollaborationService.Kind;
import com.haochat.file.DocumentCollaborationService.SubjectType;
import com.haochat.file.api.SecureFileAccess.Permission;
import com.haochat.identity.AuthPrincipal;
import com.haochat.identity.IdentityService;
import java.nio.file.Path;
import java.sql.Connection;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "management.health.redis.enabled=false")
@ActiveProfiles("test")
class DocumentAuthorizationBoundaryTest {
    @Container @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.7-alpine");
    @TempDir static Path storage;
    @DynamicPropertySource
    static void storagePath(DynamicPropertyRegistry properties) {
        properties.add("haochat.files.storage-path", () -> storage.toString());
    }

    @Autowired DocumentCollaborationService documents;
    @Autowired SecureFileService files;
    @Autowired IdentityService identity;
    @Autowired JdbcTemplate jdbc;
    @Autowired DataSource dataSource;
    @Autowired PlatformTransactionManager transactions;

    @ParameterizedTest @ValueSource(strings = {"DRAFT", "SAVE", "RESTORE", "TRANSFER", "CLASSIFY", "TICKET", "OPEN_WITH"})
    void queuedMutationRechecksItsActionAfterRevocation(String action) throws Exception {
        Fixture f = fixture();
        documents.saveDraft(f.member(), f.id(), 2, body("draft-before"), "draft-before", "draft-before");
        String draftBefore = jdbc.queryForObject("SELECT content_json::text FROM document_drafts WHERE file_id=?",
                String.class, f.id());
        int auditBefore = successCount(f.id());
        Permission permission = switch (action) {
            case "DRAFT" -> Permission.EDIT_CONTENT;
            case "TRANSFER" -> Permission.OWNERSHIP_TRANSFER;
            case "CLASSIFY" -> Permission.MANAGE_PERMISSIONS;
            case "TICKET" -> Permission.DOWNLOAD;
            default -> Permission.CREATE_VERSION;
        };
        try (var executor = Executors.newSingleThreadExecutor(); Connection blocker = dataSource.getConnection()) {
            blocker.setAutoCommit(false);
            try (var statement = blocker.prepareStatement("SELECT id FROM stored_files WHERE id=? FOR UPDATE")) {
                statement.setObject(1, f.id());
                try (var row = statement.executeQuery()) { assertThat(row.next()).isTrue(); }
            }
            AtomicInteger pid = new AtomicInteger();
            CountDownLatch ready = new CountDownLatch(1);
            var result = executor.submit(() -> {
                try {
                    new TransactionTemplate(transactions).executeWithoutResult(status -> {
                        pid.set(jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class));
                        ready.countDown();
                        switch (action) {
                            case "DRAFT" -> documents.saveDraft(f.member(), f.id(), 2, body("late"), "late-draft", "late");
                            case "SAVE" -> documents.save(f.member(), f.id(), 2, body("late"), "MANUAL_SAVE", "late-save", "late");
                            case "RESTORE" -> documents.restoreVersion(f.member(), f.id(), 1, 2, "late-restore", "late");
                            case "TRANSFER" -> documents.transferOwnership(f.member(), f.id(), f.member().userId(),
                                    "TRANSFER_OWNERSHIP", "late");
                            case "CLASSIFY" -> documents.classify(f.member(), f.id(), "CONFIDENTIAL", true, true, true, "late");
                            case "TICKET" -> files.issueTicket(f.member(), f.id(), Permission.DOWNLOAD, "late");
                            case "OPEN_WITH" -> documents.openWith(f.member(), f.id(), "late");
                            default -> throw new AssertionError(action);
                        }
                    });
                    return 200;
                } catch (ResponseStatusException failure) { return failure.getStatusCode().value(); }
            });
            try {
                assertThat(ready.await(15, TimeUnit.SECONDS)).isTrue();
                awaitLock(pid.get());
                if (action.equals("OPEN_WITH")) {
                    try (var restrict = blocker.prepareStatement("UPDATE stored_files SET open_with_restricted=TRUE WHERE id=?")) {
                        restrict.setObject(1, f.id());
                        assertThat(restrict.executeUpdate()).isEqualTo(1);
                    }
                } else try (var revoke = blocker.prepareStatement("UPDATE file_permissions SET revoked_at=statement_timestamp() "
                        + "WHERE file_id=? AND user_id=? AND permission=?")) {
                    revoke.setObject(1, f.id());
                    revoke.setObject(2, f.member().userId());
                    revoke.setString(3, permission.name());
                    assertThat(revoke.executeUpdate()).isPositive();
                }
            } finally { blocker.commit(); }
            assertThat(result.get(20, TimeUnit.SECONDS)).as(action).isEqualTo(action.equals("OPEN_WITH") ? 403 : 404);
        }
        assertThat(files.metadata(f.owner(), f.id(), "unchanged").currentVersion()).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT owner_user_id FROM stored_files WHERE id=?", UUID.class, f.id()))
                .isEqualTo(f.owner().userId());
        assertThat(jdbc.queryForObject("SELECT content_json::text FROM document_drafts WHERE file_id=?", String.class, f.id()))
                .isEqualTo(draftBefore);
        assertThat(documents.content(f.owner(), f.id(), null, "unchanged").content()).isEqualTo(body("current"));
        assertThat(successCount(f.id())).isEqualTo(auditBefore);
    }

    @Test
    void historicalTicketRequiresStillEffectiveHistoryGrantAtReadTime() {
        Fixture f = fixture();
        var ticket = files.issueTicket(f.member(), f.id(), Permission.DOWNLOAD, 1, "old-version");
        jdbc.update("UPDATE file_permissions SET expires_at=statement_timestamp()-INTERVAL '1 second' "
                + "WHERE file_id=? AND user_id=? AND permission='VERSION_READ'", f.id(), f.member().userId());
        assertThat(assertThrows(ResponseStatusException.class,
                () -> files.content(f.member(), f.id(), Permission.DOWNLOAD, ticket.ticket(), "expired-history"))
                .getStatusCode().value()).isEqualTo(404);
    }

    @Test
    void revokeAndRegrantDoNotReviveOldTicketOrDisturbOtherUser() {
        Fixture f = fixture();
        var old = files.issueTicket(f.member(), f.id(), Permission.DOWNLOAD, "old");
        var ownerTicket = files.issueTicket(f.owner(), f.id(), Permission.DOWNLOAD, "owner");
        documents.revoke(f.owner(), f.id(), SubjectType.USER, f.member().userId(), Set.of(Permission.DOWNLOAD), "revoke");
        documents.grant(f.owner(), f.id(), SubjectType.USER, f.member().userId(), Set.of(Permission.DOWNLOAD), null, false, "regrant");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> files.content(f.member(), f.id(), Permission.DOWNLOAD, old.ticket(), "old"))
                .getStatusCode().value()).isEqualTo(403);
        assertThat(files.content(f.owner(), f.id(), Permission.DOWNLOAD, ownerTicket.ticket(), "owner").bytes()).isNotEmpty();
        var fresh = files.issueTicket(f.member(), f.id(), Permission.DOWNLOAD, "fresh");
        assertThat(files.content(f.member(), f.id(), Permission.DOWNLOAD, fresh.ticket(), "fresh").bytes()).isNotEmpty();
    }

    @ParameterizedTest @ValueSource(booleans = {false, true})
    void nativeVersionChangeInvalidatesEarlierTickets(boolean restore) {
        Fixture f = fixture();
        var old = files.issueTicket(f.member(), f.id(), Permission.DOWNLOAD, "old");
        if (restore) documents.restoreVersion(f.owner(), f.id(), 1, 2, "restore", "restore");
        else documents.save(f.owner(), f.id(), 2, body("next"), "MANUAL_SAVE", "next", "next");
        assertThat(assertThrows(ResponseStatusException.class,
                () -> files.content(f.member(), f.id(), Permission.DOWNLOAD, old.ticket(), "old"))
                .getStatusCode().value()).isEqualTo(403);
        var fresh = files.issueTicket(f.member(), f.id(), Permission.DOWNLOAD, "fresh");
        assertThat(fresh.versionNo()).isEqualTo(3);
    }

    private int successCount(UUID id) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE target_id=? AND event_type IN "
                + "('DOCUMENT_DRAFT_SAVED','DOCUMENT_VERSION_CREATED','DOCUMENT_VERSION_RESTORED','DOCUMENT_OWNERSHIP_TRANSFERRED',"
                + "'DOCUMENT_CLASSIFICATION_CHANGED','FILE_DOWNLOAD_TICKET_ISSUED')",
                Integer.class, id.toString());
    }

    private void awaitLock(int pid) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(15).toNanos();
        while (System.nanoTime() < deadline) {
            if (Boolean.TRUE.equals(jdbc.queryForObject("SELECT wait_event_type='Lock' FROM pg_stat_activity WHERE pid=?",
                    Boolean.class, pid))) return;
            Thread.sleep(25);
        }
        throw new AssertionError("Document mutation did not reach the controlled file lock");
    }

    private Fixture fixture() {
        String code = "doc-auth-" + UUID.randomUUID().toString().substring(0, 8);
        var boot = identity.bootstrap(code, "Document authority fixture", "owner", "Owner", UUID.randomUUID().toString(), "bootstrap");
        var owner = new AuthPrincipal(boot.tenantId(), boot.userId(), "owner", "Owner", "TENANT_ADMIN");
        var user = identity.createUser(owner, "member", "Member", UUID.randomUUID().toString(), "member");
        var member = new AuthPrincipal(owner.tenantId(), user.id(), "member", "Member", user.role());
        UUID id = documents.create(owner, "Native", Kind.HAOCHAT_RICH_TEXT, body("first"), null,
                "PERSONAL", null, null, "INTERNAL", "create", "create").id();
        documents.save(owner, id, 1, body("current"), "MANUAL_SAVE", "current", "current");
        documents.grant(owner, id, SubjectType.USER, member.userId(), Set.of(Permission.VIEW_METADATA, Permission.PREVIEW,
                Permission.DOWNLOAD, Permission.VERSION_READ, Permission.VERSION_RESTORE, Permission.CREATE_VERSION,
                Permission.EDIT_CONTENT, Permission.MANAGE_PERMISSIONS, Permission.OWNERSHIP_TRANSFER), null, false, "grant");
        return new Fixture(owner, member, id);
    }

    private static Map<String, Object> body(String value) { return Map.of("blocks", List.of(value)); }
    private record Fixture(AuthPrincipal owner, AuthPrincipal member, UUID id) { }
}
