package com.haochat.file;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haochat.file.api.SecureFileAccess.Permission;
import com.haochat.identity.AuthPrincipal;
import com.haochat.identity.IdentityService;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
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
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Actual HTTP entry points must enforce the same document protection as the center. */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "management.health.redis.enabled=false")
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ActiveProfiles("test")
class SecureFilePolicyTest {
    @Container @ServiceConnection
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
    @Autowired MockMvc http;

    @ParameterizedTest @ValueSource(booleans = {false, true})
    void restrictedDownloadCannotIssueTicketThroughFileHttp(boolean nativeDocument) throws Exception {
        Fixture f = fixture(nativeDocument);
        restrict(f, true);
        http.perform(post("/api/v1/files/{id}/access-ticket", f.id()).header("Authorization", f.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"action\":\"DOWNLOAD\"}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM file_access_tickets WHERE file_id=?",
                Integer.class, f.id())).isZero();
    }

    @ParameterizedTest @ValueSource(booleans = {false, true})
    void previouslyIssuedTicketCannotReadAfterRestriction(boolean nativeDocument) throws Exception {
        Fixture f = fixture(nativeDocument);
        var ticket = files.issueTicket(f.owner(), f.id(), Permission.DOWNLOAD, "before");
        restrict(f, true);
        http.perform(get("/api/v1/files/{id}/content", f.id()).header("Authorization", f.bearer())
                        .param("action", "DOWNLOAD").param("ticket", ticket.ticket()))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @ParameterizedTest @ValueSource(booleans = {false, true})
    void permissionProjectionsExplainPolicyDenial(boolean nativeDocument) {
        Fixture f = fixture(nativeDocument);
        restrict(f, true);
        assertThat(files.metadata(f.owner(), f.id(), "metadata").permissions()).doesNotContain(Permission.DOWNLOAD)
                .contains(Permission.PREVIEW, Permission.EDIT_CONTENT);
        var item = documents.center(f.owner(), DocumentCollaborationService.CenterView.RECENT,
                null, null, null, 100, "center").stream().filter(d -> d.id().equals(f.id())).findFirst().orElseThrow();
        assertThat(item.permissions()).doesNotContain(Permission.DOWNLOAD);
        var explanation = documents.explain(f.owner(), f.id()).stream()
                .filter(e -> e.permission() == Permission.DOWNLOAD).findFirst().orElseThrow();
        assertThat(explanation.allowed()).isFalse();
        assertThat(explanation.source()).isEqualTo("FILE_POLICY");
    }

    @Test
    void restrictionRoundTripCannotReviveOldTicketButNewTicketWorks() {
        Fixture f = fixture(false);
        var old = files.issueTicket(f.owner(), f.id(), Permission.DOWNLOAD, "old");
        restrict(f, true);
        restrict(f, false);
        assertThat(assertThrows(ResponseStatusException.class,
                () -> files.content(f.owner(), f.id(), Permission.DOWNLOAD, old.ticket(), "old-after-unrestrict"))
                .getStatusCode().value()).isEqualTo(403);
        var fresh = files.issueTicket(f.owner(), f.id(), Permission.DOWNLOAD, "new");
        assertThat(files.content(f.owner(), f.id(), Permission.DOWNLOAD, fresh.ticket(), "read").bytes())
                .isEqualTo("fixture".getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void binaryCopyRetainsProtectiveClassificationAndRetention() {
        Fixture f = fixture(false);
        Instant retention = Instant.parse("2031-01-01T00:00:00Z");
        files.protect(f.owner(), f.id(), retention, true, true, "protect");
        documents.classify(f.owner(), f.id(), "CONFIDENTIAL", true, true, true, "classify");
        var copied = files.copy(f.owner(), f.id(), "copy.txt", "PERSONAL", "copy");
        var protection = jdbc.queryForMap("SELECT sensitivity,download_restricted,open_with_restricted "
                + "FROM stored_files WHERE id=?", copied.id());
        assertThat(protection).containsEntry("sensitivity", "CONFIDENTIAL")
                .containsEntry("download_restricted", true).containsEntry("open_with_restricted", true);
        assertThat(copied.retentionUntil()).isEqualTo(retention);
        assertThat(copied.legalHold()).isTrue();
        assertThat(copied.watermarkEnabled()).isTrue();
        assertThat(copied.permissions()).doesNotContain(Permission.DOWNLOAD);
        assertThat(copied.sha256()).isEqualTo(files.metadata(f.owner(), f.id(), "source").sha256());
        assertThat(assertThrows(ResponseStatusException.class,
                () -> files.issueTicket(f.owner(), copied.id(), Permission.DOWNLOAD, "copy-ticket"))
                .getStatusCode().value()).isEqualTo(403);
    }

    @Test
    void missingGrantAndForeignTenantRemainHiddenBeforePolicyCheck() {
        Fixture f = fixture(false);
        Fixture foreign = fixture(false);
        var member = identity.createUser(f.owner(), "reader", "Reader", UUID.randomUUID().toString(), "reader");
        AuthPrincipal reader = new AuthPrincipal(f.owner().tenantId(), member.id(), "reader", "Reader", member.role());
        files.grantManual(f.owner(), f.id(), reader.userId(), List.of(Permission.VIEW_METADATA), "metadata-only");
        restrict(f, true);
        for (AuthPrincipal actor : List.of(reader, foreign.owner())) {
            assertThat(assertThrows(ResponseStatusException.class,
                    () -> files.issueTicket(actor, f.id(), Permission.DOWNLOAD, "hidden"))
                    .getStatusCode().value()).isEqualTo(404);
        }
    }

    @Test
    void downloadRestrictionDoesNotRemoveInternalPreview() {
        Fixture f = fixture(true);
        restrict(f, true);
        assertThat(documents.content(f.owner(), f.id(), null, "preview").content())
                .containsEntry("blocks", List.of("fixture"));
    }

    private void restrict(Fixture f, boolean restricted) {
        documents.classify(f.owner(), f.id(), "INTERNAL", restricted, false, true, "restriction");
    }

    private Fixture fixture(boolean nativeDocument) {
        String code = "policy-" + UUID.randomUUID().toString().substring(0, 8);
        String password = UUID.randomUUID().toString();
        var boot = identity.bootstrap(code, "Policy fixture", "owner", "Owner", password, "bootstrap");
        var owner = new AuthPrincipal(boot.tenantId(), boot.userId(), "owner", "Owner", "TENANT_ADMIN");
        String bearer = "Bearer " + identity.login(code, "owner", password, "login").tokens().accessToken();
        UUID id = nativeDocument
                ? documents.create(owner, "native.txt", DocumentCollaborationService.Kind.HAOCHAT_RICH_TEXT,
                        Map.of("blocks", List.of("fixture")), null, "PERSONAL", null, null, "INTERNAL", "create", "create").id()
                : files.upload(owner, new MockMultipartFile("file", "fixture.txt", "text/plain",
                        "fixture".getBytes(StandardCharsets.UTF_8)), "upload").id();
        return new Fixture(owner, bearer, id);
    }

    private record Fixture(AuthPrincipal owner, String bearer, UUID id) { }
}
