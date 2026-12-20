package com.haochat.file;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.haochat.file.api.SecureFileAccess.FileDescriptor;
import com.haochat.file.api.SecureFileAccess.Permission;
import com.haochat.identity.AuthPrincipal;
import com.haochat.identity.IdentityService;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Exercises real PostgreSQL contention and effective grants through the application port. */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "management.health.redis.enabled=false")
@ActiveProfiles("test")
class SecureFileConsistencyTest {
    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.7-alpine");

    @TempDir static Path storage;

    @DynamicPropertySource
    static void storagePath(DynamicPropertyRegistry properties) {
        properties.add("haochat.files.storage-path", () -> storage.toString());
    }

    @Autowired SecureFileService files;
    @Autowired DocumentCollaborationService documents;
    @Autowired IdentityService identity;
    @Autowired JdbcTemplate jdbc;
    @Autowired DataSource dataSource;
    @Autowired PlatformTransactionManager transactions;

    @Test
    void concurrentUploadsKeepBothImmutableVersions() throws Exception {
        verifyConcurrentVersions(false, false);
    }

    @Test
    void concurrentRestoresKeepBothImmutableVersions() throws Exception {
        verifyConcurrentVersions(true, true);
    }

    @Test
    void concurrentUploadAndRestoreShareOneVersionSequence() throws Exception {
        verifyConcurrentVersions(false, true);
    }

    @Test
    void versionUploadWaitingBehindDeletionRechecksFileState() throws Exception {
        Users users = users();
        FileDescriptor file = upload(users.owner());
        WriteResult result = writeAfterLockedChange(users.owner(), file.id(), () -> {
            files.softDelete(users.owner(), file.id(), "DELETE", "delete-before-upload");
            return null;
        });
        assertNotFound(result.failure());
        assertThat(versionCount(file.id())).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT status FROM stored_files WHERE id=?", String.class, file.id()))
                .isEqualTo("DELETED");
    }

    @Test
    void versionUploadWaitingBehindRevocationRechecksWritePermission() throws Exception {
        Users users = users();
        FileDescriptor file = upload(users.owner());
        files.grantManual(users.owner(), file.id(), users.member().userId(),
                List.of(Permission.EDIT_CONTENT, Permission.CREATE_VERSION), "grant-write");
        WriteResult result = writeAfterLockedChange(users.member(), file.id(), () -> {
            files.revokeManual(users.owner(), file.id(), users.member().userId(),
                    List.of(Permission.CREATE_VERSION), "revoke-write");
            return null;
        });
        assertNotFound(result.failure());
        assertThat(versionCount(file.id())).isEqualTo(1);
    }

    @Test
    void searchExcludesExpiredAndRevokedMetadataGrantsButKeepsAnotherValidSource() {
        Users users = users();
        FileDescriptor file = upload(users.owner());
        files.grantManual(users.owner(), file.id(), users.member().userId(),
                List.of(Permission.VIEW_METADATA), "grant-read");
        assertThat(files.search(users.member(), "fixture", "search-active"))
                .extracting(SecureFileService.FileLibraryItem::id).containsExactly(file.id());
        jdbc.update("UPDATE file_permissions SET expires_at=CURRENT_TIMESTAMP - INTERVAL '1 second' "
                        + "WHERE file_id=? AND user_id=?", file.id(), users.member().userId());
        assertThat(files.search(users.member(), "fixture", "search-expired")).isEmpty();
        jdbc.update("UPDATE file_permissions SET expires_at=NULL, revoked_at=CURRENT_TIMESTAMP "
                        + "WHERE file_id=? AND user_id=?", file.id(), users.member().userId());
        assertThat(files.search(users.member(), "fixture", "search-revoked")).isEmpty();
        UUID source = UUID.randomUUID();
        files.grantFromConversation(users.owner(), file.id(), "DIRECT", source,
                List.of(users.member().userId()), "another-grant");
        assertThat(files.search(users.member(), "fixture", "search-union"))
                .extracting(SecureFileService.FileLibraryItem::id).containsExactly(file.id());
        files.revokeFromConversation(users.owner(), "DIRECT", source,
                List.of(users.member().userId()), "remove-valid-source");
        assertThat(files.search(users.member(), "fixture", "search-union-revoked")).isEmpty();
    }

    @Test
    void restoreProjectionMatchesEffectiveRestorePermission() {
        Users users = users();
        FileDescriptor file = upload(users.owner());
        files.softDelete(users.owner(), file.id(), "DELETE", "delete");
        assertThat(files.library(users.owner(), "DELETED", "active").getFirst().canRestore()).isTrue();
        jdbc.update("UPDATE file_permissions SET revoked_at=CURRENT_TIMESTAMP "
                + "WHERE file_id=? AND permission='RESTORE'", file.id());
        assertThat(files.library(users.owner(), "DELETED", "revoked").getFirst().canRestore()).isFalse();
        assertNotFound(assertThrows(ResponseStatusException.class,
                () -> files.restore(users.owner(), file.id(), "reject-revoked")));
        jdbc.update("UPDATE file_permissions SET revoked_at=NULL, expires_at=CURRENT_TIMESTAMP - INTERVAL '1 second' "
                + "WHERE file_id=? AND permission='RESTORE'", file.id());
        assertThat(files.library(users.owner(), "DELETED", "expired").getFirst().canRestore()).isFalse();
        assertNotFound(assertThrows(ResponseStatusException.class,
                () -> files.restore(users.owner(), file.id(), "reject-expired")));
    }

    @Test
    void versionCommandsKeepTenantAndActionBoundaries() {
        Users users = users();
        Users other = users();
        FileDescriptor file = upload(users.owner());
        assertNotFound(assertThrows(ResponseStatusException.class,
                () -> files.uploadVersion(other.owner(), file.id(), content("other"), "cross-tenant")));
        assertNotFound(assertThrows(ResponseStatusException.class,
                () -> files.restoreVersion(other.owner(), file.id(), 1, "cross-tenant-restore")));
        files.grantManual(users.owner(), file.id(), users.member().userId(),
                List.of(Permission.VIEW_METADATA, Permission.CREATE_VERSION), "partial-write");
        assertNotFound(assertThrows(ResponseStatusException.class,
                () -> files.uploadVersion(users.member(), file.id(), content("no-edit"), "missing-edit")));
        assertNotFound(assertThrows(ResponseStatusException.class,
                () -> files.restoreVersion(users.member(), file.id(), 1, "missing-restore")));
        assertThat(versionCount(file.id())).isEqualTo(1);
        assertThat(files.search(other.owner(), "fixture", "other-search")).isEmpty();
    }

    @Test
    void anotherFileCanCommitWhileOneFileIsLocked() throws Exception {
        Users users = users();
        FileDescriptor firstFile = upload(users.owner());
        FileDescriptor secondFile = upload(users.owner());
        try (var executor = Executors.newFixedThreadPool(2); Connection blocker = lock(firstFile.id())) {
            AtomicInteger blockedPid = new AtomicInteger();
            CountDownLatch ready = new CountDownLatch(1);
            Future<WriteResult> blocked = executor.submit(write(users.owner(), firstFile.id(), false,
                    "blocked-file", blockedPid, ready));
            try {
                assertThat(ready.await(15, TimeUnit.SECONDS)).isTrue();
                awaitLock(blockedPid.get());
                Future<WriteResult> independent = executor.submit(write(users.owner(), secondFile.id(), false,
                        "independent-file", new AtomicInteger(), new CountDownLatch(1)));
                WriteResult result = independent.get(10, TimeUnit.SECONDS);
                assertThat(result.failure()).isNull();
                assertThat(result.file().currentVersion()).isEqualTo(2);
                assertThat(blocked.isDone()).isFalse();
            } finally {
                blocker.commit();
            }
            assertThat(blocked.get(20, TimeUnit.SECONDS).failure()).isNull();
        }
    }

    @Test
    void permissionExpiryUsesEvaluationTimeInsideALongTransaction() {
        Users users = users();
        FileDescriptor file = upload(users.owner());
        files.grantManual(users.owner(), file.id(), users.member().userId(),
                List.of(Permission.VIEW_METADATA), "expiring-grant");
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            jdbc.update("UPDATE file_permissions SET expires_at=statement_timestamp() + INTERVAL '200 milliseconds' "
                    + "WHERE file_id=? AND user_id=?", file.id(), users.member().userId());
            try {
                Thread.sleep(300);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(exception);
            }
            assertNotFound(assertThrows(ResponseStatusException.class,
                    () -> files.require(users.member(), file.id(), Permission.VIEW_METADATA)));
            assertThat(files.search(users.member(), "fixture", "expired-during-transaction")).isEmpty();
        });
    }

    @Test
    void documentRevocationWaitsForTheSameFileWriteLock() throws Exception {
        Users users = users();
        FileDescriptor file = upload(users.owner());
        files.grantManual(users.owner(), file.id(), users.member().userId(),
                List.of(Permission.CREATE_VERSION), "grant-for-cross-entry-revoke");
        try (var executor = Executors.newSingleThreadExecutor(); Connection blocker = lock(file.id())) {
            AtomicInteger pid = new AtomicInteger();
            CountDownLatch ready = new CountDownLatch(1);
            Future<?> revocation = executor.submit(() -> new TransactionTemplate(transactions).execute(status -> {
                pid.set(jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class));
                ready.countDown();
                return documents.revoke(users.owner(), file.id(), DocumentCollaborationService.SubjectType.USER,
                        users.member().userId(), java.util.Set.of(Permission.CREATE_VERSION), "document-revoke");
            }));
            try {
                assertThat(ready.await(15, TimeUnit.SECONDS)).isTrue();
                long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
                boolean blocked = false;
                while (System.nanoTime() < deadline && !revocation.isDone()) {
                    if (Boolean.TRUE.equals(jdbc.queryForObject("SELECT wait_event_type='Lock' FROM pg_stat_activity WHERE pid=?",
                            Boolean.class, pid.get()))) {
                        blocked = true;
                        break;
                    }
                    Thread.sleep(25);
                }
                assertThat(blocked).as("document grant mutation must serialize with the active file writer").isTrue();
            } finally {
                blocker.commit();
            }
            revocation.get(15, TimeUnit.SECONDS);
            assertNotFound(assertThrows(ResponseStatusException.class,
                    () -> files.require(users.member(), file.id(), Permission.CREATE_VERSION)));
        }
    }

    private void verifyConcurrentVersions(boolean firstRestore, boolean secondRestore) throws Exception {
        Users users = users();
        FileDescriptor file = upload(users.owner());
        try (var executor = Executors.newFixedThreadPool(2); Connection blocker = lock(file.id())) {
            CountDownLatch ready = new CountDownLatch(2);
            AtomicInteger firstPid = new AtomicInteger();
            AtomicInteger secondPid = new AtomicInteger();
            Future<WriteResult> first = executor.submit(write(users.owner(), file.id(), firstRestore,
                    "first", firstPid, ready));
            Future<WriteResult> second = executor.submit(write(users.owner(), file.id(), secondRestore,
                    "second", secondPid, ready));
            try {
                assertThat(ready.await(15, TimeUnit.SECONDS)).isTrue();
                awaitLock(firstPid.get());
                awaitLock(secondPid.get());
            } finally {
                blocker.commit();
            }
            WriteResult one = first.get(20, TimeUnit.SECONDS);
            WriteResult two = second.get(20, TimeUnit.SECONDS);
            assertThat(one.failure()).as("first concurrent write").isNull();
            assertThat(two.failure()).as("second concurrent write").isNull();
            assertThat(List.of(one.file().currentVersion(), two.file().currentVersion()))
                    .containsExactlyInAnyOrder(2, 3);
            assertThat(files.versions(users.owner(), file.id(), "versions"))
                    .extracting(SecureFileService.FileVersion::versionNo).containsExactly(3, 2, 1);
            assertThat(files.metadata(users.owner(), file.id(), "current").currentVersion()).isEqualTo(3);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE target_id=? "
                    + "AND event_type IN ('FILE_VERSION_CREATED','FILE_VERSION_RESTORED')", Integer.class,
                    file.id().toString())).isEqualTo(2);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM file_versions v JOIN stored_files f "
                    + "ON v.file_id=f.id AND v.version_no=f.current_version "
                    + "WHERE f.id=? AND v.sha256=f.sha256 AND v.storage_name=f.storage_name", Integer.class,
                    file.id())).isEqualTo(1);
        }
    }

    @Test
    void rolledBackInitialUploadLeavesNoUnownedBlob() throws Exception {
        Users users = users();
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            upload(users.owner());
            status.setRollbackOnly();
        });
        assertThat(storedNames(users.owner())).isEmpty();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM stored_files WHERE tenant_id=?", Integer.class,
                users.owner().tenantId())).isZero();
    }

    @Test
    void rolledBackVersionRestoreAndCopyPreserveOnlyCommittedBlobs() throws Exception {
        for (String action : List.of("upload-version", "restore-version", "copy")) {
            Users users = users();
            FileDescriptor file = upload(users.owner());
            List<String> before = storedNames(users.owner());
            new TransactionTemplate(transactions).executeWithoutResult(status -> {
                switch (action) {
                    case "upload-version" -> files.uploadVersion(users.owner(), file.id(), content("rollback"), action);
                    case "restore-version" -> files.restoreVersion(users.owner(), file.id(), 1, action);
                    case "copy" -> files.copy(users.owner(), file.id(), "copy.txt", "PERSONAL", action);
                    default -> throw new AssertionError(action);
                }
                status.setRollbackOnly();
            });
            assertThat(storedNames(users.owner())).as(action).containsExactlyElementsOf(before);
            assertThat(versionCount(file.id())).isEqualTo(1);
            assertThat(files.metadata(users.owner(), file.id(), "preserved").sha256()).isEqualTo(file.sha256());
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM stored_files WHERE tenant_id=?", Integer.class,
                    users.owner().tenantId())).isEqualTo(1);
        }
    }

    @Test
    void initialReadFailureCleansItsTemporaryFile() throws Exception {
        Users users = users();
        assertThat(assertThrows(ResponseStatusException.class,
                () -> files.upload(users.owner(), failedContent(), "read-failed")).getStatusCode().value())
                .isEqualTo(500);
        assertThat(storedNames(users.owner())).isEmpty();
    }

    @Test
    void versionReadFailureCleansOnlyItsTemporaryFile() throws Exception {
        Users users = users();
        FileDescriptor file = upload(users.owner());
        List<String> before = storedNames(users.owner());
        assertThat(assertThrows(ResponseStatusException.class,
                () -> files.uploadVersion(users.owner(), file.id(), failedContent(), "read-failed"))
                .getStatusCode().value()).isEqualTo(500);
        assertThat(storedNames(users.owner())).containsExactlyElementsOf(before);
        assertThat(versionCount(file.id())).isEqualTo(1);
    }

    @Test
    void corruptSourceCannotBePropagatedByCopyOrRestore() throws Exception {
        for (boolean restore : List.of(false, true)) {
            Users users = users();
            FileDescriptor file = upload(users.owner());
            String originalName = jdbc.queryForObject("SELECT storage_name FROM stored_files WHERE id=?",
                    String.class, file.id());
            Path original = storage.resolve(users.owner().tenantId().toString()).resolve(originalName);
            Files.writeString(original, "changed", StandardCharsets.UTF_8); // Same length as initial; hash must be checked.
            List<String> before = storedNames(users.owner());
            ResponseStatusException rejected = assertThrows(ResponseStatusException.class, () -> {
                if (restore) files.restoreVersion(users.owner(), file.id(), 1, "corrupt-restore");
                else files.copy(users.owner(), file.id(), "copy.txt", "PERSONAL", "corrupt-copy");
            });
            assertThat(rejected.getStatusCode().value()).isEqualTo(500);
            assertThat(storedNames(users.owner())).containsExactlyElementsOf(before);
            assertThat(Files.readString(original)).isEqualTo("changed");
            assertThat(versionCount(file.id())).isEqualTo(1);
            assertThat(files.metadata(users.owner(), file.id(), "unchanged").sha256()).isEqualTo(file.sha256());
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM stored_files WHERE tenant_id=?", Integer.class,
                    users.owner().tenantId())).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE tenant_id=? "
                    + "AND event_type IN ('FILE_COPIED','FILE_VERSION_RESTORED')", Integer.class,
                    users.owner().tenantId())).isZero();
        }
    }

    @Test
    void sourceLengthMetadataMustMatchBeforeCreatingACopy() throws Exception {
        Users users = users();
        FileDescriptor file = upload(users.owner());
        List<String> before = storedNames(users.owner());
        jdbc.update("UPDATE file_versions SET size_bytes=size_bytes+1 WHERE file_id=?", file.id());
        ResponseStatusException rejected = assertThrows(ResponseStatusException.class,
                () -> files.copy(users.owner(), file.id(), "copy.txt", "PERSONAL", "length-mismatch"));
        assertThat(rejected.getStatusCode().value()).isEqualTo(500);
        assertThat(storedNames(users.owner())).containsExactlyElementsOf(before);
        assertThat(versionCount(file.id())).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM stored_files WHERE tenant_id=?", Integer.class,
                users.owner().tenantId())).isEqualTo(1);
    }

    private List<String> storedNames(AuthPrincipal actor) throws IOException {
        Path directory = storage.resolve(actor.tenantId().toString());
        if (!Files.exists(directory)) return List.of();
        try (var paths = Files.list(directory)) {
            return paths.map(path -> path.getFileName().toString()).sorted().toList();
        }
    }

    private static MockMultipartFile failedContent() {
        return new MockMultipartFile("file", "fixture.txt", "text/plain", "fixture".getBytes(StandardCharsets.UTF_8)) {
            private int reads;
            @Override public InputStream getInputStream() throws IOException {
                if (++reads == 1) return super.getInputStream(); // Signature inspection succeeds.
                return new InputStream() {
                    @Override public int read() throws IOException { throw new IOException("synthetic read failure"); }
                };
            }
        };
    }

    private WriteResult writeAfterLockedChange(AuthPrincipal writer, UUID fileId, Callable<Void> change)
            throws Exception {
        try (var executor = Executors.newSingleThreadExecutor()) {
            var template = new TransactionTemplate(transactions);
            AtomicInteger pid = new AtomicInteger();
            CountDownLatch ready = new CountDownLatch(1);
            Future<WriteResult> waiting = template.execute(status -> {
                jdbc.queryForObject("SELECT id FROM stored_files WHERE id=? FOR UPDATE", UUID.class, fileId);
                try {
                    change.call();
                    Future<WriteResult> future = executor.submit(write(writer, fileId, false, "waiting", pid, ready));
                    assertThat(ready.await(15, TimeUnit.SECONDS)).isTrue();
                    awaitLock(pid.get());
                    return future;
                } catch (Exception exception) {
                    throw new IllegalStateException(exception);
                }
            });
            return waiting.get(20, TimeUnit.SECONDS);
        }
    }

    private Callable<WriteResult> write(AuthPrincipal actor, UUID fileId, boolean restore, String label,
            AtomicInteger pid, CountDownLatch ready) {
        return () -> {
            try {
                FileDescriptor result = new TransactionTemplate(transactions).execute(status -> {
                    pid.set(jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class));
                    ready.countDown();
                    return restore ? files.restoreVersion(actor, fileId, 1, label)
                            : files.uploadVersion(actor, fileId, content(label), label);
                });
                return new WriteResult(result, null);
            } catch (RuntimeException exception) {
                return new WriteResult(null, exception);
            }
        };
    }

    private Connection lock(UUID fileId) throws Exception {
        Connection connection = dataSource.getConnection();
        connection.setAutoCommit(false);
        try (var statement = connection.prepareStatement("SELECT id FROM stored_files WHERE id=? FOR UPDATE")) {
            statement.setObject(1, fileId);
            try (var result = statement.executeQuery()) { assertThat(result.next()).isTrue(); }
        }
        return connection;
    }

    private void awaitLock(int pid) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(15).toNanos();
        while (System.nanoTime() < deadline) {
            Boolean waiting = jdbc.queryForObject("SELECT wait_event_type='Lock' FROM pg_stat_activity WHERE pid=?",
                    Boolean.class, pid);
            if (Boolean.TRUE.equals(waiting)) return;
            Thread.sleep(25);
        }
        throw new AssertionError("Concurrent request did not reach the controlled database lock");
    }

    @ParameterizedTest
    @CsvSource({"HAOCHAT_RICH_TEXT,upload", "HAOCHAT_RICH_TEXT,copy", "HAOCHAT_RICH_TEXT,restore",
            "HAOCHAT_TABLE,upload", "HAOCHAT_TABLE,copy", "HAOCHAT_TABLE,restore"})
    void binaryMutationsCannotReplaceNativeDocumentContent(DocumentCollaborationService.Kind kind,
            String action) throws Exception {
        Users users = users();
        Map<String, Object> original = nativeContent(kind);
        var document = documents.create(users.owner(), "native.txt", kind, original, null,
                "PERSONAL", null, null, "INTERNAL", "native-create", "create");
        documents.saveDraft(users.owner(), document.id(), 1, original, "native-draft", "draft");
        List<String> before = storedNames(users.owner());
        ResponseStatusException rejected = assertThrows(ResponseStatusException.class,
                () -> binaryMutation(users.owner(), document.id(), action));
        assertThat(rejected.getStatusCode().value()).as(action).isEqualTo(409);
        assertThat(rejected.getReason()).contains("文档中心");
        assertThat(documents.content(users.owner(), document.id(), null, "unchanged").content()).isEqualTo(original);
        assertThat(documents.draft(users.owner(), document.id()).idempotencyKey()).isEqualTo("native-draft");
        assertThat(files.metadata(users.owner(), document.id(), "metadata").currentVersion()).isEqualTo(1);
        assertThat(versionCount(document.id())).isEqualTo(1);
        assertThat(storedNames(users.owner())).containsExactlyElementsOf(before);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM stored_files WHERE tenant_id=?", Integer.class,
                users.owner().tenantId())).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE tenant_id=? "
                + "AND event_type IN ('FILE_VERSION_CREATED','FILE_VERSION_RESTORED','FILE_COPIED')",
                Integer.class, users.owner().tenantId())).isZero();
        // Native save/restore must still work after rejected cross-entry requests.
        assertThat(documents.save(users.owner(), document.id(), 1, original, "MANUAL_SAVE",
                "native-save", "save").version()).isEqualTo(2);
        assertThat(documents.restoreVersion(users.owner(), document.id(), 1, 2, "native-restore", "restore")
                .version()).isEqualTo(3);
        assertThat(documents.content(users.owner(), document.id(), null, "restored").content()).isEqualTo(original);
        assertThat(files.versions(users.owner(), document.id(), "file-history"))
                .extracting(SecureFileService.FileVersion::sourceVersion).containsExactly(1, null, null);
    }

    @Test
    void nativeTypeCannotBeProbedWithoutAllActionPermissions() {
        Users users = users();
        Users foreign = users();
        var document = documents.create(users.owner(), "native.txt", DocumentCollaborationService.Kind.HAOCHAT_RICH_TEXT,
                nativeContent(DocumentCollaborationService.Kind.HAOCHAT_RICH_TEXT), null,
                "PERSONAL", null, null, "INTERNAL", "native-create", "create");
        for (String action : List.of("upload", "copy", "restore")) {
            assertNotFound(assertThrows(ResponseStatusException.class,
                    () -> binaryMutation(users.member(), document.id(), action)));
            assertNotFound(assertThrows(ResponseStatusException.class,
                    () -> binaryMutation(foreign.owner(), document.id(), action)));
        }
        files.grantManual(users.owner(), document.id(), users.member().userId(),
                List.of(Permission.EDIT_CONTENT, Permission.VERSION_RESTORE), "partial");
        for (String action : List.of("upload", "restore")) {
            assertNotFound(assertThrows(ResponseStatusException.class,
                    () -> binaryMutation(users.member(), document.id(), action)));
        }
        files.softDelete(users.owner(), document.id(), "DELETE", "delete");
        for (String action : List.of("upload", "copy", "restore")) {
            assertNotFound(assertThrows(ResponseStatusException.class,
                    () -> binaryMutation(users.owner(), document.id(), action)));
        }
        assertThat(versionCount(document.id())).isEqualTo(1);
    }

    private void binaryMutation(AuthPrincipal actor, UUID fileId, String action) {
        switch (action) {
            case "upload" -> files.uploadVersion(actor, fileId, content("replacement"), "binary-upload");
            case "copy" -> files.copy(actor, fileId, "copy.txt", "PERSONAL", "binary-copy");
            case "restore" -> files.restoreVersion(actor, fileId, 1, "binary-restore");
            default -> throw new AssertionError(action);
        }
    }

    private static Map<String, Object> nativeContent(DocumentCollaborationService.Kind kind) {
        return kind == DocumentCollaborationService.Kind.HAOCHAT_TABLE
                ? Map.of("columns", List.of("标题"), "rows", List.of(List.of("内容")))
                : Map.of("blocks", List.of("原始正文"));
    }

    private int versionCount(UUID fileId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM file_versions WHERE file_id=?", Integer.class, fileId);
    }

    private static void assertNotFound(Throwable exception) {
        assertThat(exception).isInstanceOf(ResponseStatusException.class);
        assertThat(((ResponseStatusException) exception).getStatusCode().value()).isEqualTo(404);
    }

    private FileDescriptor upload(AuthPrincipal owner) {
        return files.upload(owner, content("initial"), "fixture-upload");
    }

    private static MockMultipartFile content(String value) {
        return new MockMultipartFile("file", "fixture.txt", "text/plain", value.getBytes(StandardCharsets.UTF_8));
    }

    private Users users() {
        String code = "file-race-" + UUID.randomUUID().toString().substring(0, 8);
        var boot = identity.bootstrap(code, "File consistency fixture", "owner", "Owner",
                UUID.randomUUID().toString(), "bootstrap");
        var owner = new AuthPrincipal(boot.tenantId(), boot.userId(), "owner", "Owner", "TENANT_ADMIN");
        var member = identity.createUser(owner, "member", "Member", UUID.randomUUID().toString(), "member");
        return new Users(owner, new AuthPrincipal(owner.tenantId(), member.id(), member.username(),
                member.displayName(), member.role()));
    }

    private record Users(AuthPrincipal owner, AuthPrincipal member) { }
    private record WriteResult(FileDescriptor file, RuntimeException failure) { }
}
