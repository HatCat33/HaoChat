package com.haochat.file;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.haochat.file.DocumentCollaborationService.CenterView;
import com.haochat.file.DocumentCollaborationService.Kind;
import com.haochat.file.api.SecureFileAccess.Permission;
import com.haochat.identity.AuthPrincipal;
import com.haochat.identity.IdentityService;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "management.health.redis.enabled=false")
@ActiveProfiles("test")
class DocumentContentContractTest {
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

    @Test
    void initialReadAndDirectoryDescribeTheSameVersionWithNoContentInTag() {
        var actor = owner();
        var created = nativeDocument(actor, body("initial"));
        var read = documents.content(actor, created.id(), null, "read");
        assertThat(read.etag()).isEqualTo(created.etag()).isEqualTo(directoryTag(actor, created.id()));
        assertThat(read.etag()).matches("\"[0-9a-f-]+:1:[0-9a-f]{12}\"");
    }

    @Test
    void saveResponseRereadAndHistoricalTagRemainConsistent() {
        var actor = owner();
        var created = nativeDocument(actor, body("first"));
        var saved = documents.save(actor, created.id(), 1, body("second"), "MANUAL_SAVE", "save", "save");
        assertThat(saved.etag()).isEqualTo(directoryTag(actor, created.id()))
                .isEqualTo(documents.content(actor, created.id(), null, "read").etag());
        assertThat(documents.content(actor, created.id(), 1, "history").etag()).isEqualTo(created.etag());
        assertThat(saved.etag()).isNotEqualTo(created.etag());
    }

    @Test
    void restoreCreatesANewConsistentTagWithoutChangingSource() {
        var actor = owner();
        var created = nativeDocument(actor, body("first"));
        documents.save(actor, created.id(), 1, body("second"), "MANUAL_SAVE", "save", "save");
        var restored = documents.restoreVersion(actor, created.id(), 1, 2, "restore", "restore");
        assertThat(restored.version()).isEqualTo(3);
        assertThat(restored.etag()).isEqualTo(directoryTag(actor, created.id()))
                .isEqualTo(documents.content(actor, created.id(), null, "read").etag());
        assertThat(documents.content(actor, created.id(), 1, "history").etag()).isEqualTo(created.etag());
        assertThat(restored.content()).isEqualTo(body("first"));
    }

    @ParameterizedTest @ValueSource(booleans = {false, true})
    void binaryContentAndRestoreCannotUseNativeJsonEntry(boolean restore) {
        var actor = owner();
        var file = files.upload(actor, new MockMultipartFile("file", "fixture.txt", "text/plain",
                "binary-body".getBytes(StandardCharsets.UTF_8)), "upload");
        var rejection = assertThrows(ResponseStatusException.class, () -> {
            if (restore) documents.restoreVersion(actor, file.id(), 1, 1, "restore", "restore");
            else documents.content(actor, file.id(), null, "read");
        });
        assertThat(rejection.getStatusCode().value()).isEqualTo(409);
        assertThat(files.metadata(actor, file.id(), "metadata").currentVersion()).isEqualTo(1);
        var ticket = files.issueTicket(actor, file.id(), Permission.DOWNLOAD, "binary");
        assertThat(new String(files.content(actor, file.id(), Permission.DOWNLOAD, ticket.ticket(), "binary").bytes(),
                StandardCharsets.UTF_8)).isEqualTo("binary-body");
    }

    @ParameterizedTest @ValueSource(strings = {"missing-body", "invalid-hash", "json-null", "invalid-shape"})
    void damagedNativeVersionHasControlledFailureWithoutContentOrNewVersion(String fault) {
        var actor = owner();
        var created = nativeDocument(actor, body("first"));
        if (fault.equals("missing-body")) jdbc.update("UPDATE file_versions SET document_content=NULL WHERE file_id=?", created.id());
        else if (fault.equals("json-null")) jdbc.update("UPDATE file_versions SET document_content='null'::jsonb WHERE file_id=?", created.id());
        else if (fault.equals("invalid-shape")) jdbc.update("UPDATE file_versions SET document_content='{\"blocks\":42}'::jsonb WHERE file_id=?", created.id());
        else jdbc.update("UPDATE file_versions SET sha256='invalid' WHERE file_id=?", created.id());
        for (boolean restore : List.of(false, true)) {
            var rejection = assertThrows(ResponseStatusException.class, () -> {
                if (restore) documents.restoreVersion(actor, created.id(), 1, 1, "restore", "restore");
                else documents.content(actor, created.id(), null, "read");
            });
            assertThat(rejection.getStatusCode().value()).isEqualTo(500);
            assertThat(rejection.getReason()).startsWith("DOCUMENT_INTEGRITY_FAILED").doesNotContain("first", "invalid");
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM file_versions WHERE file_id=?", Integer.class, created.id()))
                .isEqualTo(1);
    }

    @Test
    void validEmptyNativeDocumentIsNotMistakenForCorruptContent() {
        var actor = owner();
        var empty = Map.<String, Object>of("blocks", List.of());
        var created = nativeDocument(actor, empty);
        assertThat(documents.content(actor, created.id(), null, "empty").content()).isEqualTo(empty);
    }

    private DocumentCollaborationService.Document nativeDocument(AuthPrincipal actor, Map<String, Object> body) {
        return documents.create(actor, "Native", Kind.HAOCHAT_RICH_TEXT, body, null,
                "PERSONAL", null, null, "INTERNAL", "create", "create");
    }

    private String directoryTag(AuthPrincipal actor, UUID id) {
        return documents.center(actor, CenterView.RECENT, null, null, null, 100, "directory")
                .stream().filter(document -> document.id().equals(id)).findFirst().orElseThrow().etag();
    }

    private AuthPrincipal owner() {
        String code = "doc-content-" + UUID.randomUUID().toString().substring(0, 8);
        var boot = identity.bootstrap(code, "Content fixture", "owner", "Owner", UUID.randomUUID().toString(), "bootstrap");
        return new AuthPrincipal(boot.tenantId(), boot.userId(), "owner", "Owner", "TENANT_ADMIN");
    }

    private static Map<String, Object> body(String value) { return Map.of("blocks", List.of(value)); }
}
